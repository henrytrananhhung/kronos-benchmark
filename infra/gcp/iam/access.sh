#!/usr/bin/env bash
# Who may use Kronos. KRONOS_ADMINS and KRONOS_PARTICIPANTS in config/kronos.env say it; this script brings the two places
# that enforce it into agreement: the IAP role on the portal, and access.json on the VM, which the portal reads.
#   access.sh list    what is configured, and where Google Cloud differs. Changes nothing
#   access.sh apply   shows the difference, asks, then grants and revokes access. No restart, no interrupted benchmark
# Applications and reports of somebody who loses access stay, and administrators can manage them.
source "$(dirname "$0")/../config/common.sh"

IAP_ROLE=roles/iap.httpsResourceAccessor

# People with the role on the portal. Groups and other members were granted by somebody else and are never touched.
granted() {
  "${GC[@]}" iap web get-iam-policy --resource-type backend-services --service "$BACKEND" \
    --flatten='bindings[].members' --filter="bindings.role=$IAP_ROLE" --format='value(bindings.members)' \
    | tr -d '\r' | sed -n 's/^user://p' | tr '[:upper:]' '[:lower:]' | sort -u
}

show() {
  local email
  printf 'Administrators:  %s\n' "$ADMINS"
  printf 'Participants:    %s\n' "${PARTICIPANTS:-none}"
  printf 'Limit:           %s\n' "${KRONOS_MAX_RUNS_PER_DAY:-none}${KRONOS_MAX_RUNS_PER_DAY:+ benchmarks in 24 hours per participant}"
  for email in "${missing[@]}"; do printf '  + %s: gets access\n' "$email"; done
  for email in "${extra[@]}"; do printf '  - %s: loses access\n' "$email"; done
  ((${#missing[@]} + ${#extra[@]})) || echo "The IAP role on the portal agrees."
}

iap() {
  "${GC[@]}" iap web "$1-iam-policy-binding" --resource-type backend-services --service "$BACKEND" \
    --member "user:$2" --role "$IAP_ROLE" --condition=None --format=none
}

[[ "${1:-}" == list || "${1:-}" == apply ]] || die "usage: access.sh list|apply"
load_config
load_access
require_tools gcloud
require_login

# First into variables, so that a failed question stops the script instead of looking like an empty list.
wanted="$(tr , '\n' <<<"$ADMINS,$PARTICIPANTS" | sed '/^$/d' | sort -u)"
present="$(granted)"
mapfile -t missing < <(comm -23 <(printf '%s\n' "$wanted") <(printf '%s\n' "$present") | sed '/^$/d')
mapfile -t extra < <(comm -13 <(printf '%s\n' "$wanted") <(printf '%s\n' "$present") | sed '/^$/d')
show

if [[ "$1" == apply ]]; then
  state="$("${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" --format='value(status)')"
  [[ "$state" == RUNNING ]] || die "The VM is $state, and access.json is on it. Run operations/platform.sh reactivate first"
  confirm_typed apply "This changes who can open Kronos."
  # access.json first: it takes effect at the next request, while IAP may need a few minutes.
  kronosctl access "${ACCESS_ARGS[@]}"
  for email in "${extra[@]}"; do log "Revoking the IAP role: $email"; iap remove "$email"; done
  for email in "${missing[@]}"; do log "Granting the IAP role: $email"; iap add "$email"; done
  log "Done"
fi
