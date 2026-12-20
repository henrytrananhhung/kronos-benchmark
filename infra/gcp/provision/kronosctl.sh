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
COMPOSE=(docker compose --project-name kronos --project-directory "$DEPLOY" --env-file "$RUNTIME_ENV")

die() { echo "kronosctl: $*" >&2; exit 1; }

# Containers on kr-app (portal, runner) may reach the internet and the metadata server's DNS, nothing else on the
# metadata address (no service account token), no private range and not the VM itself. Applied before Docker starts
# and again before Kronos starts; Docker never changes DOCKER-USER.
firewall() {
  iptables -N DOCKER-USER 2>/dev/null || true
  iptables -F DOCKER-USER
  iptables -A DOCKER-USER -i kr-app -m conntrack --ctstate ESTABLISHED,RELATED -j RETURN
  iptables -A DOCKER-USER -i kr-app -d 169.254.169.254/32 -p udp --dport 53 -j RETURN
  iptables -A DOCKER-USER -i kr-app -d 169.254.169.254/32 -p tcp --dport 53 -j RETURN
  local range
  for range in 0.0.0.0/8 10.0.0.0/8 100.64.0.0/10 127.0.0.0/8 169.254.0.0/16 172.16.0.0/12 192.0.0.0/24 \
    192.0.2.0/24 192.168.0.0/16 198.18.0.0/15 198.51.100.0/24 203.0.113.0/24 224.0.0.0/4 240.0.0.0/4; do
    iptables -A DOCKER-USER -i kr-app -d "$range" -j DROP
  done
  iptables -A DOCKER-USER -j RETURN

  iptables -N KRONOS-INPUT 2>/dev/null || iptables -F KRONOS-INPUT
  iptables -C INPUT -j KRONOS-INPUT 2>/dev/null || iptables -I INPUT 1 -j KRONOS-INPUT
  iptables -A KRONOS-INPUT -i kr-app -m conntrack --ctstate ESTABLISHED,RELATED -j RETURN
  iptables -A KRONOS-INPUT -i kr-app -j DROP
  iptables -A KRONOS-INPUT -j RETURN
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
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" up -d --wait --wait-timeout 300
}

# Stops the containers and keeps them, their networks and all data. The runner gets 60 s to stop k6 cleanly.
stop_containers() {
  deployed || return 0
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" stop
}

drain() {
  install -d -o 10001 -g 10001 -m 0750 "$DATA/state"
  install -o root -g root -m 0644 /dev/null "$DATA/state/maintenance.json.tmp"
  printf '{"since":"%s"}\n' "$(date -u +%Y-%m-%dT%H:%M:%SZ)" >"$DATA/state/maintenance.json.tmp"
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

# apply <new compose file> <new runtime env file>: the files of the next version, already on the VM. Expects a drain.
apply() {
  local compose="$1" env="$2"
  [[ -f "$DATA/state/maintenance.json" ]] || die "drain first"
  idle || die "not idle"
  install -d -o root -g root -m 0700 "$DEPLOY"
  if deployed; then
    cp -p "$DEPLOY/compose.yaml" "$DEPLOY/compose.previous.yaml"
    cp -p "$RUNTIME_ENV" "$DEPLOY/kronos.previous.env"
  fi
  install -o root -g root -m 0600 "$compose" "$DEPLOY/compose.yaml"
  install -o root -g root -m 0600 "$env" "$RUNTIME_ENV"
  rm -f "$compose" "$env"
  rmdir "$(dirname "$compose")" 2>/dev/null || true
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" pull --quiet
  up
}

rollback() {
  [[ -f "$DEPLOY/compose.previous.yaml" && -f "$DEPLOY/kronos.previous.env" ]] || die "no previous version"
  [[ -f "$DATA/state/maintenance.json" ]] || die "drain first"
  idle || die "not idle"
  cp -p "$DEPLOY/compose.previous.yaml" "$DEPLOY/compose.yaml"
  cp -p "$DEPLOY/kronos.previous.env" "$RUNTIME_ENV"
  up
}

# The portal answers and the runner wrote a sign of life in the last 20 s.
healthy() {
  "${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps --format '{{.Service}} {{.Health}}' | tee /dev/stderr \
    | awk '$2 != "healthy" { bad = 1 } END { exit bad }'
  local age=$(($(date +%s) - $(stat -c %Y "$DATA/state/heartbeat.json")))
  ((age < 20)) || die "the runner's last sign of life is $age s old"
}

# access --admins <a@x,b@y> [--participants <c@x>] [--max-runs-per-day <n>]: writes who may use Kronos to access.json and
# keeps every other entry. What is left out is removed. The portal reads it again by itself. Atomic: the portal never
# sees half a file.
access() {
  python3 - "$ROOT/access/access.json" "$@" <<'PY'
import argparse, json, os
parser = argparse.ArgumentParser(prog="kronosctl access")
parser.add_argument("path")
parser.add_argument("--admins", required=True)
parser.add_argument("--participants", default="")
parser.add_argument("--max-runs-per-day", type=int)
arguments = parser.parse_args()
path = arguments.path
document = {}
if os.path.exists(path):
    with open(path) as existing:
        document = json.load(existing)
def accounts(text):
    return sorted({a.strip().lower() for a in text.split(",") if a.strip()})
document["admins"] = accounts(arguments.admins)
document["participants"] = accounts(arguments.participants)
document.pop("maxRunsPerDay", None)
if arguments.max_runs_per_day is not None:
    document["maxRunsPerDay"] = arguments.max_runs_per_day
if not document["admins"]:
    parser.error("at least one administrator is needed")
temporary = path + ".tmp"
with open(temporary, "w") as new:
    json.dump(document, new, indent=2)
    new.write("\n")
os.chmod(temporary, 0o644)
os.replace(temporary, path)
print("administrators:", ", ".join(document["admins"]))
print("participants:", ", ".join(document["participants"]) or "none")
PY
}

# Checks on the VM that only the inside can see. Prints PASS or FAIL per check and fails when one fails.
check() {
  set +e
  local failed=0 vm_ip runner portal
  result() { if [[ "$1" == 0 ]]; then echo "PASS $2"; else echo "FAIL $2"; failed=1; fi; }
  expect_blocked() { ! docker exec "$1" curl -sS -o /dev/null -m 4 "${@:3}" >/dev/null 2>&1; result $? "$2"; }
  mountpoint -q "$ROOT" && [[ -f "$MARKER" ]]; result $? "data disk mounted with marker"
  vm_ip=$(curl -fsS -H "Metadata-Flavor: Google" \
    http://169.254.169.254/computeMetadata/v1/instance/network-interfaces/0/ip)
  runner=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q runner)
  portal=$("${COMPOSE[@]}" -f "$DEPLOY/compose.yaml" ps -q portal)
  [[ -n "$runner" && -n "$portal" ]]; result $? "portal and runner are running"
  (healthy) >/dev/null 2>&1; result $? "portal healthy, runner's sign of life fresh"
  for container in "$runner" "$portal"; do
    local name; name=$(docker inspect -f '{{.Name}}' "$container")
    expect_blocked "$container" "$name: no service account token from the metadata server" \
      -H "Metadata-Flavor: Google" http://169.254.169.254/computeMetadata/v1/instance/service-accounts/default/token
    expect_blocked "$container" "$name: VM not reachable (portal port)" "http://$vm_ip:8090/actuator/health"
    expect_blocked "$container" "$name: private network not reachable" http://10.0.0.1/
    docker exec "$container" curl -fsS -o /dev/null -m 10 https://www.gstatic.com/iap/verify/public_key-jwk
    result $? "$name: internet and DNS through Cloud NAT"
  done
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

drained() { [[ -f "$DATA/state/maintenance.json" ]]; }

count() { compgen -G "$1" | wc -l; }

status() {
  echo "data disk: $(mountpoint -q "$ROOT" && echo mounted || echo NOT MOUNTED), marker: $([[ -f $MARKER ]] && echo yes || echo NO)"
  echo "drained (new benchmarks and cleanups paused): $(drained && echo yes || echo no)"
  echo "benchmarks: $(load_lock_held && echo 'one is running' || echo 'none running'), $(count "$DATA/requests/*.json") requested"
  echo "cleanups: $(count "$DATA/requests/*.cleanup") requested; kept test data: $(count "$DATA/state/open-batches/*.json") batch(es)"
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
  stop) stop_containers ;;
  drain) drain ;;
  undrain) undrain ;;
  drained) drained ;;
  idle) idle ;;
  wait-idle) wait_idle "$@" ;;
  apply) apply "$@" ;;
  rollback) rollback ;;
  healthy) healthy ;;
  access) access "$@" ;;
  check) check ;;
  status) status ;;
  logs) logs "$@" ;;
  *) die "usage: kronosctl firewall|preflight|up|stop|drain|undrain|drained|idle|wait-idle [min]|apply <compose> <env>|rollback|healthy|access --admins <list> [...]|check|status|logs [lines] [service]" ;;
esac
