#!/usr/bin/env bash
# Checks report the result of [[ ]] tests through $? on purpose.
# shellcheck disable=SC2319
# On the VM, as root: /usr/local/sbin/kronosctl. vm-startup.sh installs it from the instance metadata on every boot.
# The admin scripts call it through IAP SSH. It never stops a running benchmark and never deletes data.
set -euo pipefail

ROOT=/srv/kronos
DATA=$ROOT/data
MARKER=$ROOT/.kronos-data-disk
DEPLOY=$ROOT/deploy
RUNTIME_ENV=$ROOT/config/kronos.env
EVIDENCE=/usr/local/lib/kronos/evidence.py
# The storage setting that apply or rollback accepted last. Not on the data disk: a snapshot of that disk, once restored,
# would bring back a setting that was given up since.
EVIDENCE_APPROVED=/var/lib/kronos/evidence-approved
COMPOSE=(docker compose --project-name kronos --project-directory "$DEPLOY" --env-file "$RUNTIME_ENV")

die() { echo "kronosctl: $*" >&2; exit 1; }

# Containers may reach the internet and the metadata server's DNS, no private range and not the VM itself. Only kr-mon
# (monitor) also reaches the metadata server for a service account token; kr-app (portal, runner) never does. Applied
# before Docker starts and again before Kronos starts; Docker never changes DOCKER-USER.
firewall() {
  iptables -N DOCKER-USER 2>/dev/null || true
  iptables -F DOCKER-USER
  iptables -N KRONOS-INPUT 2>/dev/null || iptables -F KRONOS-INPUT
  iptables -C INPUT -j KRONOS-INPUT 2>/dev/null || iptables -I INPUT 1 -j KRONOS-INPUT
  iptables -A DOCKER-USER -i kr-mon -d 169.254.169.254/32 -p tcp --dport 80 -j RETURN
  local bridge
  for bridge in kr-app kr-mon; do restrict "$bridge"; done
  iptables -A DOCKER-USER -j RETURN
  iptables -A KRONOS-INPUT -j RETURN
}

# The rules that all containers of Kronos share, for one bridge.
restrict() {
  local bridge="$1" range
  iptables -A DOCKER-USER -i "$bridge" -m conntrack --ctstate ESTABLISHED,RELATED -j RETURN
  iptables -A DOCKER-USER -i "$bridge" -d 169.254.169.254/32 -p udp --dport 53 -j RETURN
  iptables -A DOCKER-USER -i "$bridge" -d 169.254.169.254/32 -p tcp --dport 53 -j RETURN
  for range in 0.0.0.0/8 10.0.0.0/8 100.64.0.0/10 127.0.0.0/8 169.254.0.0/16 172.16.0.0/12 192.0.0.0/24 \
    192.0.2.0/24 192.168.0.0/16 198.18.0.0/15 198.51.100.0/24 203.0.113.0/24 224.0.0.0/4 240.0.0.0/4; do
    iptables -A DOCKER-USER -i "$bridge" -d "$range" -j DROP
  done
  iptables -A KRONOS-INPUT -i "$bridge" -m conntrack --ctstate ESTABLISHED,RELATED -j RETURN
  iptables -A KRONOS-INPUT -i "$bridge" -j DROP
}

preflight() {
  mountpoint -q "$ROOT" || die "$ROOT is not mounted; Kronos does not start on the boot disk"
  [[ -f "$MARKER" ]] || die "$MARKER is missing; this is not the Kronos data disk"
  firewall
}

deployed() { [[ -f "$DEPLOY/compose.yaml" && -f "$RUNTIME_ENV" ]]; }

up() {
  preflight
  if ! deployed; then
    echo "kronosctl: nothing deployed yet (run deploy/deploy.sh up from an admin machine)"
    return 0
  fi
  monitoring_folders
  watch_for_stop
  # The monitor first: until it has read who may enter, the portal turns participants away.
  if has_monitor; then
    "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" up -d monitor \
      || echo "kronosctl: WARNING: the monitor did not start. Benchmarks and reports work without it" >&2
  fi
  # A rollback to a version without the monitor removes its container.
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" up -d --wait --wait-timeout 300 --remove-orphans portal runner
}

has_monitor() { "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" config --services | grep -qx monitor; }

# The portal (10001) writes requests and deletes results; the monitor (10002, same group) writes only results.
monitoring_folders() {
  local folder
  install -d -o 10001 -g 10001 -m 0750 "$DATA/monitoring"
  for folder in requests requests/runs requests/checks; do
    install -d -o 10001 -g 10001 -m 0750 "$DATA/monitoring/$folder"
  done
  for folder in results results/runs results/checks; do
    install -d -o 10002 -g 10001 -m 2770 "$DATA/monitoring/$folder"
  done
  # Participant access (decision 107): the portal asks, the monitor answers and keeps the participant list.
  install -d -o 10001 -g 10001 -m 0750 "$DATA/access" "$DATA/access/requests"
  install -d -o 10002 -g 10001 -m 2770 "$DATA/access/state" "$DATA/access/state/changes"
  # Stop (decision 112): the portal leaves stop-request here, and stop-idle answers with stop-answer.json.
  install -d -o 10001 -g 10001 -m 0750 "$DATA/platform"
  # Raw evidence in Cloud Storage (decision 120): the portal leaves requests, and evidence.py keeps the notes.
  install -d -o 10001 -g 10001 -m 0750 "$DATA/evidence" "$DATA/evidence/requests" "$DATA/evidence/archived"
}

# At the first start after a boot, an old request to stop is forgotten, or it would switch the VM off again, and the pause
# of a deactivate ends. Boot does not start kronos-stop.path by itself, so only this first start finds it inactive. Docker
# may have started the portal already: whoever asks before this moment learns that the VM does not answer.
watch_for_stop() {
  local answer=$DATA/platform/stop-answer.json
  # A stop that was killed half-way could not take back its answer that Kronos is switching off.
  if grep -qs '"stopping": true' "$answer"; then rm -f "$answer"; fi
  systemctl is-active --quiet kronos-stop.path && return 0
  rm -f "$DATA/platform/stop-request" "$answer"
  if grep -qs '"until":"start"' "$DATA/state/maintenance.json"; then undrain; fi
  systemctl start kronos-stop.path \
    || echo "kronosctl: WARNING: Stop in the portal does not work. platform.sh deactivate does" >&2
}

# Runs whose infrastructure measurements are still being collected. They go on after a restart of the VM.
open_collections() {
  local request count=0
  for request in "$DATA"/monitoring/requests/runs/*.json; do
    [[ -e "$request" ]] || continue
    grep -qsE '"finished" *: *true' "$DATA/monitoring/results/runs/$(basename "$request")" || count=$((count + 1))
  done
  echo "$count"
}

# Stops the containers, or only the named service, and keeps them, their networks and all data. The runner gets 60 s to
# stop k6 cleanly.
stop_containers() {
  deployed || return 0
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" stop "$@"
}

# A pause lasts until undrain. Only that of deactivate (until-start) also ends when the VM starts again. It leaves an
# earlier pause as it is, because somebody set that one on purpose.
drain() {
  local until=""
  if [[ "${1:-}" == until-start ]]; then
    if drained; then echo "drained: already paused"; return 0; fi
    until=',"until":"start"'
  fi
  install -d -o 10001 -g 10001 -m 0750 "$DATA/state"
  install -o root -g root -m 0644 /dev/null "$DATA/state/maintenance.json.tmp"
  printf '{"since":"%s"%s}\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" "$until" >"$DATA/state/maintenance.json.tmp"
  mv "$DATA/state/maintenance.json.tmp" "$DATA/state/maintenance.json"
  echo "drained: new benchmarks and cleanups are paused"
}

undrain() {
  rm -f "$DATA/state/maintenance.json"
  echo "undrained"
}

# Read-only. A lock is held when /proc/locks names the inode of load.lock; nothing here takes the lock.
load_lock_held() {
  local file=$DATA/state/load.lock inode
  [[ -e "$file" ]] || return 1
  inode=$(stat -c %i "$file")
  awk -v inode="$inode" '{ split($6, id, ":"); if (id[3] == inode) found = 1 } END { exit !found }' /proc/locks
}

idle() {
  if compgen -G "$DATA/requests/*" >/dev/null; then
    echo "busy: requests waiting or running: $(ls "$DATA/requests" | tr '\n' ' ')"
    return 1
  fi
  if load_lock_held; then
    echo "busy: k6 holds the load lock"
    return 1
  fi
  echo "idle"
}

wait_idle() {
  local minutes="${1:-45}" deadline
  deadline=$(($(date +%s) + minutes * 60))
  until idle; do
    (($(date +%s) < deadline)) || { echo "kronosctl: still busy after $minutes minutes; nothing was stopped" >&2; return 1; }
    sleep 15
  done
}

# An administrator confirmed Stop in the portal (decision 112). Only kronos-stop.service calls this, when the file
# stop-request appears. It refuses while anything is unfinished or cannot be read; no age makes unfinished work safe.
# Otherwise nothing new can begin: this process holds both locks of the worker until it ends, and the portal stops first.
# When something fails after that, it ends with an error, and kronos-stop.service starts Kronos again.
stop_idle() {
  exec python3 - "$0" "$DATA" <<'PY'
import fcntl, json, os, signal, subprocess, sys
kronosctl, data = sys.argv[1:]
# The portal's user owns this folder, so nothing in it is followed as a link.
folder = os.open(os.path.join(data, "platform"), os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW)

def names(*path):
    """The files of a folder. A folder that is created with its first file may be missing."""
    try:
        return sorted(os.listdir(os.path.join(data, *path)))
    except FileNotFoundError:
        return []

def documents(*path):
    return [name for name in names(*path) if name.endswith(".json")]

def read(*path):
    """A JSON file, empty when it is gone. One that cannot be read is an error: it may stand for unfinished work."""
    try:
        with open(os.path.join(data, *path)) as file:
            return json.load(file)
    except FileNotFoundError:
        return {}

def unfinished():
    """Why Kronos has to go on running, in sentences for the administrator."""
    reasons = []
    if "maintenance.json" in names("state"):
        reasons.append("Kronos is paused for maintenance: a deployment is running or has failed, or an administrator"
                       " paused it.")
    if names("requests"):
        reasons.append("A benchmark or a cleanup is waiting or running.")
    # Kept test data waits for a person, and a cleanup that failed is tried again after the next start.
    batches = [read("state", "open-batches", name) for name in documents("state", "open-batches")]
    if any(batch and not batch.get("retained") and not batch.get("problem") for batch in batches):
        reasons.append("Test data of a benchmark is waiting for its automatic cleanup.")
    measuring = 0
    for name in documents("monitoring", "requests", "runs"):
        request, result = read("monitoring", "requests", "runs", name), read("monitoring", "results", "runs", name)
        # A result with another token answers an earlier request.
        if request and not (result.get("finished") is True and result.get("token") == request["token"]):
            measuring += 1
    if measuring:
        reasons.append("Infrastructure measurements of %d benchmark(s) are not finished. They normally take about 10"
                       " minutes after the load." % measuring)
    if set(documents("access", "requests")) - set(documents("access", "state", "changes")):
        reasons.append("A change of participants is waiting for the monitor.")
    return reasons

def take(name, lock):
    """Holds a lock of the worker until this process ends, or returns False when somebody else has it. The file is opened
    only once, because closing it again would release the lock, and never created, because the worker has to own it."""
    file = os.open(os.path.join(data, "state", name), os.O_RDWR | os.O_NOFOLLOW)
    try:
        lock(file, fcntl.LOCK_EX | fcntl.LOCK_NB)
        return True
    except BlockingIOError:
        return False

def busy():
    # The two kinds do not see each other: the worker's own lock is a POSIX lock, that of k6 comes from flock.
    if take("worker.lock", fcntl.lockf) and take("load.lock", fcntl.flock):
        return []
    return ["The worker is busy with a benchmark or a cleanup."]

def answer(stopping, reasons):
    try:
        os.unlink("stop-answer.new", dir_fd=folder)
    except FileNotFoundError:
        pass
    new = os.open("stop-answer.new", os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o644, dir_fd=folder)
    with os.fdopen(new, "w") as file:
        json.dump({"stopping": stopping, "reasons": reasons}, file)
    os.replace("stop-answer.new", "stop-answer.json", src_dir_fd=folder, dst_dir_fd=folder)
    print("kronosctl:", "stopping" if stopping else "not stopped. " + " ".join(reasons), flush=True)

def ended(*_):
    raise RuntimeError("the service was ended")

# The portal takes a request back when nobody answers in time. Whoever deletes the file decides.
try:
    os.unlink("stop-request", dir_fd=folder)
except FileNotFoundError:
    print("kronosctl: the request to stop was taken back")
    sys.exit()
signal.signal(signal.SIGTERM, ended)
stopped = False
try:
    reasons = unfinished() or busy()
    if not reasons:
        answer(True, [])
        stopped = True
        subprocess.run(["bash", kronosctl, "stop", "portal"], check=True)
        # Nobody can ask for anything now. What the portal accepted at the last moment is done first.
        reasons = unfinished()
    if not reasons:
        subprocess.run(["bash", kronosctl, "stop"], check=True)
        # The end of the VM ends this service too. From here on that is no failure.
        signal.signal(signal.SIGTERM, signal.SIG_IGN)
        subprocess.run(["systemctl", "poweroff"], check=True)
except Exception as problem:
    print("kronosctl: %s: %s" % (type(problem).__name__, problem), flush=True)
    reasons = ["Kronos could not be switched off, so it was started again." if stopped
               else "Kronos cannot read everything it has to check, so it does not know whether something is running."]
if reasons:
    answer(False, reasons)
    sys.exit(1 if stopped else 0)
PY
}

# apply <new compose file> <new runtime env file>: the files of the next version, already on the VM. Expects a drain.
apply() {
  local compose="$1" env="$2"
  [[ -f "$DATA/state/maintenance.json" ]] || die "drain first"
  idle || die "not idle"
  evidence_guard "$(env_value "$env" KRONOS_EVIDENCE disk)" "$(env_value "$env" KRONOS_EVIDENCE_BUCKET "")"
  install -d -o root -g root -m 0700 "$DEPLOY"
  if deployed; then
    cp -p "$DEPLOY/compose.yaml" "$DEPLOY/compose.previous.yaml"
    cp -p "$RUNTIME_ENV" "$DEPLOY/kronos.previous.env"
  fi
  install -o root -g root -m 0600 "$compose" "$DEPLOY/compose.yaml"
  install -o root -g root -m 0600 "$env" "$RUNTIME_ENV"
  evidence_accept
  rm -f "$compose" "$env"
  rmdir "$(dirname "$compose")" 2>/dev/null || true
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" pull --quiet
  up
}

# The value of a KEY=value line of a runtime env file, or the given default.
env_value() { local value; value=$(sed -n "s/^$2=//p" "$1" | tail -1); printf '%s' "${value:-$3}"; }

# Raw evidence of finished runs in Cloud Storage (decision 120): evidence.py says what each command does. It runs as the user
# of the portal, who owns the files, and never as root.
evidence_mode() { runtime_value KRONOS_EVIDENCE disk; }
runtime_value() { if [[ -f "$RUNTIME_ENV" ]]; then env_value "$RUNTIME_ENV" "$1" "$2"; else printf '%s' "$2"; fi; }

# Mode, bucket and the approval that deploy.sh has checked against the bucket, as they are in force now.
evidence_setting() {
  printf '%s %s %s\n' "$(evidence_mode)" "$(runtime_value KRONOS_EVIDENCE_BUCKET "")" "$(runtime_value KRONOS_EVIDENCE_CHECKED "")"
}
evidence_accept() {
  install -d -o root -g root -m 0755 "$(dirname "$EVIDENCE_APPROVED")"
  evidence_setting >"$EVIDENCE_APPROVED.new"
  mv "$EVIDENCE_APPROVED.new" "$EVIDENCE_APPROVED"
}
# May files leave this VM? Only with an approval, and only as long as nobody but apply and rollback has changed the setting.
evidence_approved() {
  [[ -n "$(runtime_value KRONOS_EVIDENCE_CHECKED "")" && -f "$EVIDENCE_APPROVED" \
    && "$(cat "$EVIDENCE_APPROVED")" == "$(evidence_setting)" ]]
}

evidence() {
  local mode bucket="" permission=paused
  mode=$(evidence_mode)
  [[ "$mode" == disk || "$mode" == copy || "$mode" == move ]] || die "KRONOS_EVIDENCE is $mode, not disk, copy or move"
  [[ -f "$EVIDENCE" ]] || die "$EVIDENCE is missing. Run provision/vm.sh, then operations/platform.sh refresh"
  if [[ "$mode" != disk ]]; then
    bucket=$(env_value "$RUNTIME_ENV" KRONOS_EVIDENCE_BUCKET "")
    [[ -n "$bucket" ]] || die "KRONOS_EVIDENCE_BUCKET is missing in $RUNTIME_ENV"
    if evidence_approved; then permission=approved; fi
  fi
  setpriv --reuid 10001 --regid 10001 --clear-groups --no-new-privs \
    python3 -I "$EVIDENCE" "$1" "$DATA" "$mode" "$bucket" "$permission"
}

# evidence_guard <mode> <bucket>: may this be the next setting? move only after a copy that has proven itself. And without
# Cloud Storage, with a version from before decision 120 or with another bucket, nothing could bring raw files back, so those
# have to be on the disk first.
evidence_guard() {
  local mode="$1" bucket="$2" current current_bucket
  current=$(evidence_mode)
  current_bucket=$(runtime_value KRONOS_EVIDENCE_BUCKET "")
  if [[ "$mode" == move && "$current" != move ]]; then
    [[ "$current" == copy && "$bucket" == "$current_bucket" ]] \
      || die "move needs KRONOS_EVIDENCE=copy with the same bucket first. Nothing was changed"
    evidence ready || die "copy has not proven itself yet, see above. Nothing was changed"
    return 0
  fi
  [[ "$mode" == disk || "$bucket" != "$current_bucket" ]] || return 0
  compgen -G "$DATA/evidence/archived/*.json" >/dev/null || return 0
  evidence settled || die "raw evidence of some runs is only in Cloud Storage or about to leave the disk, and this version or" \
    "setting cannot bring it back. Nothing was changed. Deploy KRONOS_EVIDENCE=copy with the version and the bucket that are" \
    "in force now, and wait until kronosctl evidence-state says that everything is on the disk for good"
}

# A rollback brings back a version and its settings, but no storage mode that reaches further than the one in force now, and
# no other bucket: what was given up since may have been given up for a reason.
rollback_mode() {
  case "$(evidence_mode) $(env_value "$DEPLOY/kronos.previous.env" KRONOS_EVIDENCE disk)" in
    *disk*) echo disk ;;
    *copy*) echo copy ;;
    *) echo move ;;
  esac
}
rollback_settings() {
  local previous="$DEPLOY/kronos.previous.env" mode setting checked=""
  mode=$(rollback_mode)
  # Nor does it approve what is paused now.
  if evidence_approved; then checked=$(runtime_value KRONOS_EVIDENCE_CHECKED ""); fi
  setting=$(printf 'KRONOS_EVIDENCE=%s\nKRONOS_EVIDENCE_BUCKET=%s\nKRONOS_EVIDENCE_CHECKED=%s' "$mode" \
    "$(runtime_value KRONOS_EVIDENCE_BUCKET "")" "$checked")
  cp -p "$previous" "$RUNTIME_ENV.new"
  # A version from before decision 120 does not know these lines.
  if grep -q '^KRONOS_EVIDENCE=' "$previous"; then
    { grep -vE '^KRONOS_EVIDENCE(_BUCKET|_CHECKED)?=' "$previous"; echo "$setting"; } >"$RUNTIME_ENV.new"
    echo "kronosctl: raw evidence: $mode. Only deploy.sh up can set more than that, after its checks"
  fi
  mv "$RUNTIME_ENV.new" "$RUNTIME_ENV"
}

# A rollback never weakens application roles and never locks participants out (decisions 106 and 107).
rollback_guard() {
  local previous="$DEPLOY/kronos.previous.env" data_schema previous_schema
  evidence_guard "$(rollback_mode)" "$(runtime_value KRONOS_EVIDENCE_BUCKET "")"
  data_schema=$(python3 -c 'import json,sys; print(json.load(open(sys.argv[1])).get("version", 1))' \
    "$DATA/owners/schema.json" 2>/dev/null || echo 1)
  previous_schema=$(env_value "$previous" KRONOS_DATA_SCHEMA 1)
  ((previous_schema >= data_schema)) || die "the previous version knows data version $previous_schema, the data is" \
    "version $data_schema: an older portal would ignore Viewer, exclusion and revocation rules. Deploy a fix forward" \
    "instead"
  # An older portal takes participants only from access.json. After the switch the list is no longer there, so it is
  # written back from what the monitor last read: the same people IAP admits. Google Cloud is not changed.
  if [[ "$(env_value "$previous" KRONOS_ACCESS_VERSION 1)" -lt 2 ]] && ! access_file_lists_participants; then
    access_python restore || die "the previous version needs the participants in access.json, and the monitor's" \
      "list is missing or older than 15 minutes; nothing was changed"
  fi
}

rollback() {
  [[ -f "$DEPLOY/compose.previous.yaml" && -f "$DEPLOY/kronos.previous.env" ]] || die "no previous version"
  [[ -f "$DATA/state/maintenance.json" ]] || die "drain first"
  idle || die "not idle"
  rollback_guard
  cp -p "$DEPLOY/compose.previous.yaml" "$DEPLOY/compose.yaml"
  rollback_settings
  evidence_accept
  up
}

# The portal answers and the runner wrote a sign of life in the last 20 s. The monitor does not count: nothing needs it.
healthy() {
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps --format '{{.Service}} {{.Health}}' portal runner | tee /dev/stderr \
    | awk '$2 != "healthy" { bad = 1 } END { exit bad }'
  local age=$(($(date +%s) - $(stat -c %Y "$DATA/state/heartbeat.json")))
  ((age < 20)) || die "the runner's last sign of life is $age s old"
}

# Who may enter (decision 107). access.json holds the administrators and the optional limit; the portal and the monitor
# read it again by themselves. Participants come from the IAP policy, which the monitor reads into
# data/access/state/participants.json. Until the switch, access.json still lists the participants of older versions,
# and the portal admits those. Every write is atomic: the portal never sees half a file. Nothing here talks to Google.
#   admins --admins <a@x,b@y> [--max-runs-per-day <n>]  administrators and limit; a participant list is kept as it is
#   access-state                                       where participants come from, and whether the switch is safe
#   participants-from-iam                              the switch: only when the monitor read the same participants
#                                                      in the last 5 minutes and the deployed portal supports it
access_python() {
  python3 - "$ROOT/access/access.json" "$DATA/access/state/participants.json" "$RUNTIME_ENV" "$@" <<'PY'
import argparse, datetime, json, os, sys
access_path, snapshot_path, env_path, command, *rest = sys.argv[1:]
FRESH, USABLE = 5 * 60, 15 * 60

def accounts(values):
    return sorted({value.strip().lower() for value in values if value and value.strip()})

def read_access():
    if not os.path.exists(access_path):
        return {}
    with open(access_path) as existing:
        return json.load(existing)

def write_access(document):
    temporary = access_path + ".tmp"
    with open(temporary, "w") as new:
        json.dump(document, new, indent=2)
        new.write("\n")
    os.chmod(temporary, 0o644)
    os.replace(temporary, access_path)

def snapshot():
    """The monitor's last reading and its age in seconds, or (None, None)."""
    try:
        with open(snapshot_path) as file:
            found = json.load(file)
        read_at = datetime.datetime.fromisoformat(found["readAt"].replace("Z", "+00:00"))
        age = (datetime.datetime.now(datetime.timezone.utc) - read_at).total_seconds()
        return (found, age) if found.get("etag") else (None, None)
    except (OSError, ValueError, KeyError, TypeError):
        return None, None

def access_version():
    try:
        with open(env_path) as file:
            for line in file:
                if line.startswith("KRONOS_ACCESS_VERSION="):
                    return int(line.split("=", 1)[1].strip() or 1)
    except (OSError, ValueError):
        pass
    return 1

def state(document):
    """Prints the state and returns the reason why the switch is not safe now, or None."""
    admins = accounts(document.get("admins", []))
    found, age = snapshot()
    read = accounts(found.get("participants", [])) if found else None
    print("administrators:", ", ".join(admins) or "none")
    if found:
        print("monitor's reading of the IAP policy: %d s old, participants: %s" % (age, ", ".join(read) or "none"))
    else:
        print("monitor's reading of the IAP policy: none (no read permission yet, or the monitor does not run)")
    if "participants" not in document:
        print("participants come from: the IAP policy (switched)")
        return "already switched"
    listed = [email for email in accounts(document["participants"]) if email not in admins]
    print("participants come from: access.json, until the switch:", ", ".join(listed) or "none")
    if access_version() < 2:
        return "the deployed portal is older than decision 107; deploy first"
    if found is None:
        return "the monitor has not read the IAP policy"
    if age > FRESH:
        return "the monitor's reading is older than 5 minutes"
    missing = [email for email in listed if email not in read]
    extra = [email for email in read if email not in listed]
    if missing or extra:
        return "the lists differ; would lose access: %s; would gain access: %s" % (
            ", ".join(missing) or "nobody", ", ".join(extra) or "nobody")
    print("the switch keeps everybody's access")
    return None

document = read_access()
if command == "admins":
    parser = argparse.ArgumentParser(prog="kronosctl admins")
    parser.add_argument("--admins", required=True)
    parser.add_argument("--max-runs-per-day", type=int)
    parser.add_argument("--participants", help=argparse.SUPPRESS)
    arguments = parser.parse_args(rest)
    if arguments.participants is not None:
        parser.error("participants are managed in Admin -> Access since decision 107, not here")
    document["admins"] = accounts(arguments.admins.split(","))
    if not document["admins"]:
        parser.error("at least one administrator is needed")
    document.pop("maxRunsPerDay", None)
    if arguments.max_runs_per_day is not None:
        document["maxRunsPerDay"] = arguments.max_runs_per_day
    write_access(document)
    print("administrators:", ", ".join(document["admins"]))
    if "participants" in document:
        print("participants: still from access.json until kronosctl participants-from-iam")
elif command == "access-state":
    reason = state(document)
    if reason and reason != "already switched":
        print("the switch is not possible now:", reason)
elif command == "participants-from-iam":
    reason = state(document)
    if reason:
        sys.exit("kronosctl: no switch: " + reason)
    del document["participants"]
    write_access(document)
    print("switched: participants now come from the IAP policy, as the monitor reads it")
elif command == "restore":
    found, age = snapshot()
    if found is None or age > USABLE:
        sys.exit(1)
    admins = accounts(document.get("admins", []))
    document["participants"] = [email for email in accounts(found.get("participants", [])) if email not in admins]
    write_access(document)
    print("access.json lists the participants again for the previous version:", ", ".join(document["participants"]) or "none")
else:
    sys.exit("kronosctl: unknown access command " + command)
PY
}

access_file_lists_participants() {
  python3 -c 'import json,sys; sys.exit(0 if "participants" in json.load(open(sys.argv[1])) else 1)' \
    "$ROOT/access/access.json" 2>/dev/null
}

# Checks on the VM that only the inside can see. Prints PASS or FAIL per check and fails when one fails.
check() {
  set +e
  local failed=0 vm_ip runner portal monitor
  result() { if [[ "$1" == 0 ]]; then echo "PASS $2"; else echo "FAIL $2"; failed=1; fi; }
  expect_blocked() { ! docker exec "$1" curl -sS -o /dev/null -m 4 "${@:3}" >/dev/null 2>&1; result $? "$2"; }
  mountpoint -q "$ROOT" && [[ -f "$MARKER" ]]; result $? "data disk mounted with marker"
  vm_ip=$(curl -fsS -H "Metadata-Flavor: Google" \
    http://169.254.169.254/computeMetadata/v1/instance/network-interfaces/0/ip)
  runner=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q runner)
  portal=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q portal)
  monitor=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q monitor)
  [[ -n "$runner" && -n "$portal" ]]; result $? "portal and runner are running"
  (healthy) >/dev/null 2>&1; result $? "portal healthy, runner's sign of life fresh"
  # Every container of the project, not only the known ones: only the monitor may get a token (section 6 of the plan).
  for container in $("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q); do
    local name; name=$(docker inspect -f '{{.Name}}' "$container")
    ! docker inspect -f '{{range .Mounts}}{{.Source}} {{end}}' "$container" | grep -q 'docker.sock'
    result $? "$name: no Docker socket mounted"
    ! docker inspect -f '{{json .Config.Env}}' "$container" | grep -q KRONOS_GOOGLE_STAND_IN
    result $? "$name: no Google stand-in"
    [[ "$container" == "$monitor" ]] && continue
    expect_blocked "$container" "$name: no service account token from the metadata server" \
      -H "Metadata-Flavor: Google" http://169.254.169.254/computeMetadata/v1/instance/service-accounts/default/token
  done
  for container in "$runner" "$portal"; do
    local name; name=$(docker inspect -f '{{.Name}}' "$container")
    expect_blocked "$container" "$name: VM not reachable (portal port)" "http://$vm_ip:8090/actuator/health"
    expect_blocked "$container" "$name: private network not reachable" http://10.0.0.1/
    docker exec "$container" curl -fsS -o /dev/null -m 10 https://www.gstatic.com/iap/verify/public_key-jwk
    result $? "$name: internet and DNS through Cloud NAT"
  done
  monitor_checks
  systemctl is-active --quiet kronos-stop.path; result $? "the VM waits for Stop in the portal"
  if [[ "$(evidence_mode)" != disk ]]; then
    local unit
    for unit in kronos-evidence-archive.timer kronos-evidence-fetch.path; do
      systemctl is-active --quiet "$unit"; result $? "raw evidence: $unit is active"
    done
  fi
  echo "egress address seen from the internet: $(docker exec "$runner" curl -fsS -m 10 https://checkip.amazonaws.com || echo unknown)"
  local code
  code=$(curl -s -o /dev/null -w '%{http_code}' -H 'Host: localhost' "http://$vm_ip:8090/api/me")
  [[ "$code" == 401 ]]; result $? "portal without IAP token answers 401 (got $code)"
  code=$(curl -s -o /dev/null -w '%{http_code}' -H 'Host: localhost' -H 'x-goog-iap-jwt-assertion: forged' \
    "http://$vm_ip:8090/api/me")
  [[ "$code" == 401 ]]; result $? "portal with a forged IAP token answers 401 (got $code)"
  [[ "$(stat -c '%U %a' "$ROOT/access")" == "root 755" && "$(stat -c '%U %a' "$ROOT/access/access.json")" == "root 644" ]]
  result $? "access.json present, root-owned, not writable by the containers"
  [[ "$(docker exec "$portal" ls /config)" == access.json ]]
  result $? "the portal sees access.json and nothing else of the configuration"
  [[ "$(stat -c '%u %a' "$ROOT/secrets")" == "10001 700" ]]; result $? "secrets folder private to Kronos"
  return "$failed"
}

# The monitor may get a token, and in return sees nothing but requests and its own results. Called by check.
monitor_checks() {
  local monitor seen code
  monitor=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q monitor)
  [[ -n "$monitor" && "$(docker inspect -f '{{.State.Health.Status}}' "$monitor")" == healthy ]]
  result $? "monitor is running, its sign of life fresh"
  [[ -n "$monitor" ]] || return 0
  # Only the status code: the token is never shown.
  code=$(docker exec "$monitor" curl -s -o /dev/null -w '%{http_code}' -m 4 -H "Metadata-Flavor: Google" \
    http://169.254.169.254/computeMetadata/v1/instance/service-accounts/default/token)
  [[ "$code" == 200 ]] && curl -fsS -H "Metadata-Flavor: Google" \
    http://169.254.169.254/computeMetadata/v1/instance/service-accounts/default/scopes | grep -q cloud-platform
  result $? "monitor: can get a token with the needed access scope"
  expect_blocked "$monitor" "monitor: VM not reachable (portal port)" "http://$vm_ip:8090/actuator/health"
  expect_blocked "$monitor" "monitor: private network not reachable" http://10.0.0.1/
  seen=$(docker inspect -f '{{range .Mounts}}{{.Destination}}:{{.RW}} {{end}}' "$monitor" | tr ' ' '\n' | sort | xargs)
  [[ "$seen" == "/config:false /data/access/requests:false /data/access/state:true /data/monitoring/requests:false /data/monitoring/results:true" ]]
  result $? "monitor: sees only requests and access.json (read-only) and its results"
  [[ "$(docker exec "$monitor" ls /config)" == access.json ]]
  result $? "monitor: sees access.json and nothing else of the configuration"
  [[ "$(docker inspect -f '{{.Config.User}}' "$monitor")" == 10002:10001 ]]
  result $? "monitor: own user"
}

drained() { [[ -f "$DATA/state/maintenance.json" ]]; }

count() { compgen -G "$1" | wc -l; }

status() {
  echo "data disk: $(mountpoint -q "$ROOT" && echo mounted || echo NOT MOUNTED), marker: $([[ -f $MARKER ]] && echo yes || echo NO)"
  echo "drained (new benchmarks and cleanups paused): $(drained && echo yes || echo no)"
  echo "benchmarks: $(load_lock_held && echo 'one is running' || echo 'none running'), $(count "$DATA/requests/*.json") requested"
  echo "cleanups: $(count "$DATA/requests/*.cleanup") requested; kept test data: $(count "$DATA/state/open-batches/*.json") batch(es)"
  echo "infrastructure measurements: $(open_collections) collection(s) not finished"
  (evidence status-line) || true
  idle || true
  if deployed; then
    "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps --format 'table {{.Service}}\t{{.Status}}\t{{.Image}}'
  else
    echo "nothing deployed"
  fi
}

logs() {
  deployed || die "nothing deployed"
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" logs --no-color --tail "${1:-200}" ${2:+"$2"}
}

command="${1:-}"
shift || true
case "$command" in
  firewall) firewall ;;
  preflight) preflight ;;
  up) up ;;
  stop) stop_containers "$@" ;;
  stop-idle) stop_idle ;;
  drain) drain "$@" ;;
  undrain) undrain ;;
  drained) drained ;;
  idle) idle ;;
  wait-idle) wait_idle "$@" ;;
  apply) apply "$@" ;;
  rollback) rollback ;;
  healthy) healthy ;;
  admins) access_python admins "$@" ;;
  access-state) access_python access-state ;;
  participants-from-iam) access_python participants-from-iam ;;
  access) die "access was renamed to admins in decision 107: participants are managed in Admin → Access. Use the" \
    "infra/gcp scripts of the same checkout as this kronosctl" ;;
  check) check ;;
  status) status ;;
  open-collections) open_collections ;;
  # "paused" when it is not approved, for example after a restored snapshot: then files only come back.
  evidence-mode)
    if [[ "$(evidence_mode)" == disk ]] || evidence_approved; then evidence_mode; echo; else echo "$(evidence_mode) paused"; fi
    ;;
  evidence-allows) evidence_guard "${1:-disk}" "${2:-}"; echo "allowed: ${1:-disk}" ;;
  evidence-archive | evidence-fetch | evidence-state) evidence "${command#evidence-}" ;;
  logs) logs "$@" ;;
  *) die "usage: kronosctl firewall|preflight|up|stop [service]|stop-idle|drain [until-start]|undrain|drained|idle|wait-idle [min]|apply <compose> <env>|rollback|healthy|admins --admins <list> [--max-runs-per-day n]|access-state|participants-from-iam|check|status|open-collections|evidence-mode|evidence-allows <mode> <bucket>|evidence-archive|evidence-fetch|evidence-state|logs [lines] [service]" ;;
esac
