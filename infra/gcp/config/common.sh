# Shared by every script in infra/gcp. Sourced, never run. Bash 4+ (Git Bash on Windows, Cloud Shell, Linux, macOS
# with a current bash).
# shellcheck shell=bash
# The names below are used by the scripts that source this file.
# shellcheck disable=SC2034

set -euo pipefail
# Git Bash on Windows rewrites an argument that starts with a path into a Windows path. Paths on the VM or in Google
# Cloud are excluded; local paths given to gcloud, docker or git also go through local_path.
export MSYS2_ARG_CONV_EXCL='/actuator;/api;/srv;/usr/local;/projects'

GCP_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO_DIR="$(cd "$GCP_DIR/../.." && pwd)"
CONFIG_FILE="${KRONOS_CONFIG:-$GCP_DIR/config/kronos.env}"

if [[ -t 2 ]]; then
  log() { printf '\033[1m==> %s\033[0m\n' "$*" >&2; }
else
  log() { printf '==> %s\n' "$*" >&2; }
fi
warn() { printf 'WARNING: %s\n' "$*" >&2; }
die() { printf 'ERROR: %s\n' "$*" >&2; exit 1; }

load_config() {
  [[ -f "$CONFIG_FILE" ]] || die "Missing configuration: $(local_path "$CONFIG_FILE"). Copy infra/gcp/config/kronos.env.example to infra/gcp/config/kronos.env and fill it in (see infra/gcp/README.md)"
  set -a
  # shellcheck source=/dev/null
  source "$CONFIG_FILE"
  set +a
  : "${KRONOS_PROJECT:?Set KRONOS_PROJECT in $CONFIG_FILE}"
  : "${KRONOS_REGION:?}" "${KRONOS_ZONE:?}"
  KRONOS_PREFIX="${KRONOS_PREFIX:-kronos}"
  local p="$KRONOS_PREFIX"

  # Resources Kronos creates, unless an existing one is named.
  NETWORK="${KRONOS_EXISTING_NETWORK:-$p-vpc}"
  SUBNET="${KRONOS_EXISTING_SUBNET:-$p-subnet}"
  NETWORK_PROJECT="${KRONOS_NETWORK_PROJECT:-$KRONOS_PROJECT}"
  ROUTER="${KRONOS_EXISTING_ROUTER:-$p-router}"
  NAT="$p-nat"
  NAT_IP="$p-nat-ip"
  SA_EMAIL="${KRONOS_EXISTING_SERVICE_ACCOUNT:-$p-platform@$KRONOS_PROJECT.iam.gserviceaccount.com}"
  if [[ -n "${KRONOS_EXISTING_REPOSITORY:-}" ]]; then
    IFS=/ read -r REPO_PROJECT REPO_LOCATION REPO_NAME <<<"$KRONOS_EXISTING_REPOSITORY"
  else
    REPO_PROJECT="$KRONOS_PROJECT" REPO_LOCATION="$KRONOS_REGION" REPO_NAME="$p"
  fi
  REGISTRY="$REPO_LOCATION-docker.pkg.dev/$REPO_PROJECT/$REPO_NAME"
  DATA_DISK="${KRONOS_EXISTING_DATA_DISK:-$p-data}"
  SNAPSHOT_POLICY="$p-daily"
  VM="$p-vm"
  # Network tags: the firewall rules apply to these.
  TAG_VM="$p-vm"
  LB_IP="$p-lb-ip"
  HEALTH_CHECK="$p-portal-hc"
  INSTANCE_GROUP="$p-ig"
  BACKEND="$p-portal"
  URL_MAP="$p-urlmap"
  CERT="$p-cert"
  SSL_POLICY="$p-ssl"
  HTTPS_PROXY="$p-https-proxy"
  FORWARDING_RULE="$p-https"
  FW_HEALTH="$p-allow-lb-health"
  FW_SSH="$p-allow-iap-ssh"
  FW_EGRESS="$p-deny-private-egress"
  # The page with Wake Up (decision 113): its Cloud Run service, its account and that account's two roles.
  LAUNCHER="$p-launcher"
  LAUNCHER_SA="$p-launcher@$KRONOS_PROJECT.iam.gserviceaccount.com"
  LAUNCHER_ROLE=kronosLauncher
  LAUNCHER_GROUP_ROLE=kronosLauncherGroup
  # Raw evidence in Cloud Storage (decision 120): the bucket, and the one role that the VM's account has on it.
  EVIDENCE="${KRONOS_EVIDENCE:-disk}"
  [[ "$EVIDENCE" == disk || "$EVIDENCE" == copy || "$EVIDENCE" == move ]] \
    || die "KRONOS_EVIDENCE in $CONFIG_FILE must be disk, copy or move"
  EVIDENCE_BUCKET="${KRONOS_EXISTING_EVIDENCE_BUCKET:-$KRONOS_PROJECT-$p-evidence}"
  EVIDENCE_ROLE=kronosEvidence
  EVIDENCE_RIGHTS=storage.objects.create,storage.objects.delete,storage.objects.get,storage.objects.list
  SNAPSHOT_DAYS="${KRONOS_SNAPSHOT_DAYS:-14}"
  # On the VM while backup.sh restore exchanges its disks. The launcher does not start a VM that has it.
  MAINTENANCE_LABEL=kronos-maintenance
  # The portal port on the VM, reachable only from the load balancer and its health checks.
  PORTAL_PORT=8090
  # Google's ranges, from the load balancing and IAP documentation.
  LB_RANGES="35.191.0.0/16,130.211.0.0/22"
  IAP_RANGE="35.235.240.0/20"
  PRIVATE_RANGES="10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,100.64.0.0/10"

  GC=(gcloud --project "$KRONOS_PROJECT" --quiet)
  GC_NET=(gcloud --project "$NETWORK_PROJECT" --quiet)
}

# True when the describe command finds the resource. Other errors (no permission, API off) stop the script.
exists() {
  local out
  if out=$("$@" --format="value(name)" 2>&1); then
    return 0
  fi
  if grep -qiE "not found|was not found|does not exist|NOT_FOUND|cannot find" <<<"$out"; then
    return 1
  fi
  die "Cannot check: $* -> $out"
}

# ensure_or_reuse <what> <existing-name-or-empty> <describe command...> -- <create command...>
# A named existing resource is verified and never created or changed. Otherwise it is created when missing.
ensure_or_reuse() {
  local what="$1" existing="$2"
  shift 2
  local describe=() create=()
  while [[ $# -gt 0 && "$1" != "--" ]]; do describe+=("$1"); shift; done
  shift
  create=("$@")
  if [[ -n "$existing" ]]; then
    exists "${describe[@]}" || die "$what '$existing' is named as existing but was not found"
    log "$what: reusing existing $existing"
    return
  fi
  if exists "${describe[@]}"; then
    log "$what: already there"
  else
    log "$what: creating"
    "${create[@]}"
  fi
}

# Runs a command on the VM through IAP TCP forwarding. The VM has no public address.
on_vm() {
  "${GC[@]}" compute ssh "$VM" --zone "$KRONOS_ZONE" --tunnel-through-iap --command "$*"
}

# Runs kronosctl on the VM as root.
kronosctl() {
  on_vm "sudo /usr/local/sbin/kronosctl $*"
}

# A local path as gcloud, docker and git see it: unchanged, except under Git Bash on Windows (D:/...).
local_path() {
  if command -v cygpath >/dev/null; then cygpath -m "$1"; else printf '%s' "$1"; fi
}

# Copies local files to a new private folder on the VM and prints the folder.
to_vm() {
  local folder file files=()
  folder="/tmp/kronos-$(date +%s)-$RANDOM"
  for file in "$@"; do files+=("$(local_path "$file")"); done
  on_vm "install -d -m 0700 $folder" >&2
  "${GC[@]}" compute scp --zone "$KRONOS_ZONE" --tunnel-through-iap "${files[@]}" "$VM:$folder/" >&2
  printf '%s' "$folder"
}

# Asks for a typed word before anything destructive. KRONOS_YES=1 is not accepted here on purpose.
confirm_typed() {
  local word="$1" message="$2" answer
  printf '%s\nType %s to continue: ' "$message" "$word" >&2
  read -r answer
  [[ "$answer" == "$word" ]] || die "Not confirmed; nothing was changed"
}

require_tools() {
  local tool
  for tool in "$@"; do
    command -v "$tool" >/dev/null || die "$tool is needed and was not found on the PATH$(
      [[ "$tool" == gcloud ]] && printf '. Install the Google Cloud CLI (https://cloud.google.com/sdk/docs/install), then open a new terminal')"
  done
}

# Stops early with the fix when gcloud has no account or its sign-in has expired. Input from a pipe, because on Windows
# gcloud treats /dev/null as a console and waits, unseen, for a re-authentication password.
require_login() {
  : | gcloud auth print-access-token >/dev/null 2>&1 \
    || die "Google Cloud sign-in is missing or has expired. Run: gcloud auth login   Then run this command again"
}

# Normalizes a list of Google accounts: lower case, sorted, "a@x,b@y". The result also becomes part of a command on the VM,
# so anything that is no email address stops the script.
accounts() {
  local email list=()
  for email in $(tr ',' ' ' <<<"$1" | tr '[:upper:]' '[:lower:]'); do
    [[ "$email" =~ ^[a-z0-9._%+-]+@[a-z0-9-]+(\.[a-z0-9-]+)+$ ]] || die "Not an email address in $CONFIG_FILE: $email"
    list+=("$email")
  done
  ((${#list[@]} == 0)) || printf '%s\n' "${list[@]}" | sort -u | paste -sd, -
}

# Who administers Kronos: ADMINS, and for kronosctl admins ACCESS_ARGS. Participants are no longer configured here: they
# hold the entry role in the IAP policy and are managed in the Admin UI (decision 107). Also PARTICIPANT_DOMAINS and
# ACCESS_CHANGES for the monitor.
load_access() {
  ADMINS="$(accounts "${KRONOS_ADMINS:-}")"
  [[ -n "$ADMINS" ]] || die "Set KRONOS_ADMINS in $CONFIG_FILE"
  # Ignored, never refused: until the switch (kronosctl participants-from-iam) the VM's access.json keeps the list it
  # had, and an older checkout of these scripts must still find it here instead of revoking everybody.
  [[ -z "${KRONOS_PARTICIPANTS:-}" ]] || warn "KRONOS_PARTICIPANTS in $CONFIG_FILE is ignored since decision 107:" \
    "participants are managed in Admin → Access. Remove it once kronosctl access-state says participants come from" \
    "the IAP policy (infra/gcp/README.md)"
  PARTICIPANT_DOMAINS="$(tr ', ' '\n\n' <<<"${KRONOS_PARTICIPANT_DOMAINS:-}" | tr '[:upper:]' '[:lower:]' | sed '/^$/d' \
    | sort -u | paste -sd, -)"
  [[ "$PARTICIPANT_DOMAINS" =~ ^[a-z0-9-]+(\.[a-z0-9-]+)+(,[a-z0-9-]+(\.[a-z0-9-]+)+)*$ ]] \
    || die "Set KRONOS_PARTICIPANT_DOMAINS in $CONFIG_FILE: the domains whose accounts may be participants, for example example.com"
  ACCESS_CHANGES="${KRONOS_ACCESS_CHANGES:-disabled}"
  [[ "$ACCESS_CHANGES" == enabled || "$ACCESS_CHANGES" == disabled ]] \
    || die "KRONOS_ACCESS_CHANGES in $CONFIG_FILE must be enabled or disabled"
  [[ "${KRONOS_MAX_RUNS_PER_DAY:-1}" =~ ^[1-9][0-9]*$ ]] \
    || die "KRONOS_MAX_RUNS_PER_DAY in $CONFIG_FILE must be empty or a number of at least 1"
  ACCESS_ARGS=(--admins "$ADMINS")
  [[ -z "${KRONOS_MAX_RUNS_PER_DAY:-}" ]] || ACCESS_ARGS+=(--max-runs-per-day "$KRONOS_MAX_RUNS_PER_DAY")
}

lb_address() {
  "${GC[@]}" compute addresses describe "$LB_IP" --global --format="value(address)"
}

domain() {
  if [[ -n "${KRONOS_DOMAIN:-}" ]]; then
    printf '%s' "$KRONOS_DOMAIN"
  else
    printf 'kronos.%s.sslip.io' "$(lb_address | tr . -)"
  fi
}

project_number() {
  gcloud projects describe "$KRONOS_PROJECT" --format="value(projectNumber)"
}
