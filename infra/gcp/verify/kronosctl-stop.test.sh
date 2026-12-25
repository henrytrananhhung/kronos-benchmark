#!/usr/bin/env bash
# Checks of Stop (decision 112): kronosctl stop-idle, and what drain and up do for it. On a copy pointed at a temporary
# folder, with real locks and stand-ins for docker and systemctl. Needs Linux, root, bash and python3, but no Docker and no
# Google Cloud. From the repository root, also on Windows (there with MSYS_NO_PATHCONV=1 in Git Bash):
#   docker run --rm -v "$PWD/infra/gcp:/gcp:ro" debian:12-slim sh -c \
#     'apt-get -qq update; apt-get -qqy install python3 >/dev/null; bash /gcp/verify/kronosctl-stop.test.sh'
set -uo pipefail
[[ "$(uname -s)" == Linux && "$(id -u)" == 0 ]] && command -v python3 >/dev/null \
  || { echo "Needs Linux, root and python3, see the head of this file" >&2; exit 2; }

work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
# One folder for each case: the disk of Kronos, the calls of the stand-ins and what happens at them.
export CASE="$work/case"
data="$CASE/srv/data"
pause="$data/state/maintenance.json"
request="$data/platform/stop-request"
sed "s#^ROOT=/srv/kronos#ROOT=$CASE/srv#" "$(dirname "$0")/../provision/kronosctl.sh" >"$work/kronosctl"
failed=0
output=""
code=""

ctl() { output="$(bash "$work/kronosctl" "$@" 2>&1)"; code=$?; }
calls() { paste -sd, "$CASE/calls"; }
answer() { cat "$data/platform/stop-answer.json" 2>/dev/null; }
check() {
  if eval "$2"; then echo "PASS $1"; return; fi
  echo "FAIL $1"
  printf '     %s\n' "exit code $code, calls: $(calls)" "answer: $(answer)" "$output"
  failed=1
}

# --- Stand-ins. They write down every call, and at-<call> says what else happens ------------------------------------------
mkdir "$work/bin"
export PATH="$work/bin:$PATH"
cat >"$work/bin/docker" <<'SH'
#!/usr/bin/env bash
command="$*"
command="${command#*compose.yaml }"
[[ "$command" != "config --services" ]] || { printf 'portal\nrunner\nmonitor\n'; exit 0; }
echo "$command" >>"$CASE/calls"
[[ ! -e "$CASE/at-${command// /-}" ]] || bash "$CASE/at-${command// /-}"
SH
cat >"$work/bin/systemctl" <<'SH'
#!/usr/bin/env bash
[[ "$1" != is-active ]] || { [[ -e "$CASE/watching" ]]; exit; }
echo "$*" >>"$CASE/calls"
[[ ! -e "$CASE/at-$1" ]] || bash "$CASE/at-$1" || exit 1
[[ "$1" != start ]] || touch "$CASE/watching"
SH
printf '#!/bin/sh\nexit 0\n' | tee "$work/bin/mountpoint" >"$work/bin/iptables"
chmod +x "$work/bin/"*

# --- An idle Kronos that waits for Stop, with everything that must not be in its way --------------------------------------
json() { mkdir -p "$(dirname "$data/$1")"; printf '%s\n' "$2" >"$data/$1"; }
idle_kronos() {
  rm -rf -- "${CASE:?}"
  mkdir -p "$CASE/srv/deploy" "$CASE/srv/config" "$data/state" "$data/platform" "$data/requests"
  touch "$CASE/srv/.kronos-data-disk" "$CASE/srv/deploy/compose.yaml" "$CASE/srv/config/kronos.env" \
    "$data/state/worker.lock" "$data/state/load.lock" "$CASE/calls" "$CASE/watching"
  json state/open-batches/kept.json '{"batchId":"kept","retained":true}'
  json state/open-batches/failed.json '{"batchId":"failed","problem":"Cleanup answers 500"}'
  json monitoring/requests/runs/old.json '{"runId":"old","token":"t2"}'
  json monitoring/results/runs/old.json '{"runId":"old","token":"t2","finished":true}'
  json access/requests/done.json '{"id":"done"}'
  json access/state/changes/done.json '{"id":"done"}'
}
# What the portal does when an administrator confirms, and then systemd.
stop() { touch "$request"; ctl stop-idle; }

idle_kronos
stop
check "an idle Kronos stops: the portal first, then the rest, then the VM" \
  '[[ $code == 0 && "$(calls)" == "stop portal,stop,poweroff" ]]'
check "the portal learns it from a file that it may read, and the request is gone" \
  '[[ "$(answer)" == *"\"stopping\": true"* && "$(stat -c %a "$data/platform/stop-answer.json")" == 644 && ! -e "$request" ]]'

# --- What keeps Kronos running. Every file is 40 days old: no age makes it safe -------------------------------------------
refused() { [[ $code == 0 && -z "$(calls)" && "$(answer)" == *'"stopping": false'*"$1"* ]]; }
unfinished() { # unfinished <what> <file> <content> <part of the reason>
  idle_kronos
  json "$2" "$3"
  touch -d '40 days ago' "$data/$2"
  local reason="$4"
  stop
  check "refused: $1" 'refused "$reason"'
}
unfinished "a pause that somebody made on purpose" state/maintenance.json '{"since":"x"}' "paused for maintenance"
unfinished "the pause of a deactivate" state/maintenance.json '{"since":"x","until":"start"}' "paused for maintenance"
unfinished "a benchmark that waits or runs" requests/run.json '{}' "benchmark or a cleanup is waiting or running"
unfinished "a cleanup that somebody asked for" requests/run.cleanup '' "benchmark or a cleanup is waiting or running"
unfinished "test data that the worker removes by itself" state/open-batches/new.json '{"batchId":"new"}' "automatic cleanup"
unfinished "measurements that have not begun" monitoring/requests/runs/new.json '{"token":"t"}' "measurements of 1 "
unfinished "measurements that go on" monitoring/results/runs/old.json '{"token":"t2","finished":false}' "measurements of 1 "
unfinished "measurements that began again" monitoring/results/runs/old.json '{"token":"t1","finished":true}' "measurements of 1 "
unfinished "a change of participants without an answer" access/requests/new.json '{"id":"new"}' "change of participants"
unfinished "a file that cannot be read" monitoring/results/runs/old.json '{"token":' "cannot read everything"

# hold <lockf|flock> <lock>: another process has the lock until it is killed. Java takes the first kind, k6's lock is the second.
hold() {
  python3 -c 'import fcntl, sys, time
file = open(sys.argv[2], "r+")
getattr(fcntl, sys.argv[1])(file, fcntl.LOCK_EX)
print("held", flush=True)
time.sleep(60)' "$1" "$data/state/$2" >"$work/held" &
  holder=$!
  until grep -q held "$work/held"; do sleep 0.02; done
}
for lock in "lockf worker.lock" "flock load.lock"; do
  idle_kronos
  # shellcheck disable=SC2086
  hold $lock
  stop
  check "refused: somebody holds ${lock#* }" 'refused "worker is busy"'
  kill -KILL "$holder"
  wait "$holder" 2>/dev/null
  stop
  check "a process that died is not in the way: ${lock#* }" '[[ $code == 0 && "$(calls)" == *poweroff ]]'
done
idle_kronos
rm "$data/state/worker.lock"
stop
check "refused: the worker has never started, and its lock is not created" \
  'refused "cannot read everything" && [[ ! -e "$data/state/worker.lock" ]]'

# --- While it stops -------------------------------------------------------------------------------------------------------
idle_kronos
cat >"$CASE/at-poweroff" <<'SH'
python3 - "$CASE/srv/data/state" >>"$CASE/calls" <<'PY'
import fcntl, sys
for name, lock in (("worker.lock", fcntl.lockf), ("load.lock", fcntl.flock)):
    try:
        lock(open(sys.argv[1] + "/" + name, "r+"), fcntl.LOCK_EX | fcntl.LOCK_NB)
        print(name, "is free")
    except BlockingIOError:
        pass
PY
SH
cp "$CASE/at-poweroff" "$CASE/at-stop"
cp "$CASE/at-poweroff" "$CASE/at-stop-portal"
stop
check "no benchmark and no cleanup can begin: both locks stay taken until the VM goes off" \
  '[[ $code == 0 && "$(calls)" == "stop portal,stop,poweroff" ]]'

idle_kronos
echo 'touch "$CASE/srv/data/requests/late.json"' >"$CASE/at-stop-portal"
stop
check "a benchmark that the portal accepted at the last moment is done first, and the portal comes back" \
  '[[ $code == 1 && "$(calls)" == "stop portal" && "$(answer)" == *"\"stopping\": false"*"waiting or running"* ]]'

for step in stop-portal stop poweroff; do
  idle_kronos
  echo 'exit 1' >"$CASE/at-$step"
  stop
  check "Kronos comes back when this fails: ${step/-/ }" \
    '[[ $code == 1 && "$(answer)" == *"\"stopping\": false"*"started again"* ]]'
done

# end_during <call>: systemd ends the service at this moment.
end_during() {
  idle_kronos
  touch "$request"
  echo 'until [[ -s "$CASE/service" ]]; do sleep 0.02; done; kill -TERM "$(cat "$CASE/service")"; sleep 0.5' >"$CASE/at-$1"
  bash "$work/kronosctl" stop-idle >"$CASE/output" 2>&1 &
  echo $! >"$CASE/service"
  wait $!
  code=$?
  output="$(cat "$CASE/output")"
}
end_during stop
check "Kronos comes back when the stop took too long" \
  '[[ $code == 1 && "$(calls)" == "stop portal,stop" && "$(answer)" == *"started again"* ]]'
end_during poweroff
check "the end of the VM is no failure, so nothing starts again" \
  '[[ $code == 0 && "$(answer)" == *"\"stopping\": true"* ]]'

# What kronos-stop.service does after a failure: it starts Kronos again.
idle_kronos
json platform/stop-answer.json '{"stopping": true, "reasons": []}'
ctl up
check "when the stop was killed half-way, the start takes back the answer that Kronos is switching off" \
  '[[ $code == 0 && ! -e "$data/platform/stop-answer.json" ]]'
json platform/stop-answer.json '{"stopping": false, "reasons": ["why"]}'
ctl up
check "the reason why Kronos goes on is still there after the start" '[[ $code == 0 && "$(answer)" == *why* ]]'

# --- The folder belongs to the portal's user ------------------------------------------------------------------------------
idle_kronos
ctl stop-idle
check "a request that the portal took back changes nothing" '[[ $code == 0 && -z "$(calls)" && -z "$(answer)" ]]'
idle_kronos
echo mine >"$CASE/other"
ln -s "$CASE/other" "$data/platform/stop-answer.json"
ln -s "$CASE/other" "$data/platform/stop-answer.new"
stop
check "a link instead of the answer leads nowhere" \
  '[[ "$(cat "$CASE/other")" == mine && ! -L "$data/platform/stop-answer.json" && "$(answer)" == *true* ]]'

# --- The next start -------------------------------------------------------------------------------------------------------
started="up -d monitor,up -d --wait --wait-timeout 300 --remove-orphans portal runner"
idle_kronos
rm "$CASE/watching"
ctl drain until-start
touch "$request" "$data/platform/stop-answer.json"
ctl up
check "the first start after a boot forgets an old request, before it waits for a new one" \
  '[[ $code == 0 && ! -e "$request" && ! -e "$data/platform/stop-answer.json" && "$(calls)" == "start kronos-stop.path,$started" ]]'
check "it ends the pause of a deactivate" '[[ ! -e "$pause" ]]'
ctl drain until-start
touch "$request"
ctl up
check "a later start keeps the pause of a deactivate that is at work, and a new request" \
  '[[ $code == 0 && -e "$pause" && -e "$request" ]]'

idle_kronos
rm "$CASE/watching"
ctl drain
ctl drain until-start
ctl up
check "a pause that somebody made on purpose survives a deactivate and the next start" '[[ $code == 0 && -e "$pause" ]]'
rm "$CASE/watching" "$pause"
ctl drain until-start
ctl drain
ctl up
check "so does one that somebody makes during a deactivate" '[[ $code == 0 && -e "$pause" ]]'

idle_kronos
rm "$CASE/watching"
echo 'exit 1' >"$CASE/at-start"
ctl up
check "Kronos starts even when nothing can wait for Stop, and says so" \
  '[[ $code == 0 && "$(calls)" == *"$started" && "$output" == *"Stop in the portal does not work"* ]]'

exit "$failed"
