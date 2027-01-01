#!/usr/bin/env bash
# Checks of raw evidence in Cloud Storage (decision 120): kronosctl evidence-archive, evidence-fetch and evidence-state, and
# what apply and rollback refuse. On a copy pointed at a temporary folder, with real locks, the real users and a stand-in for
# gcloud that keeps objects in a folder. Needs Linux, root, bash and python3, but no Docker and no Google Cloud. From the
# repository root, also on Windows (there with MSYS_NO_PATHCONV=1 in Git Bash):
#   docker run --rm -v "$PWD/infra/gcp:/gcp:ro" debian:12-slim sh -c \
#     'apt-get -qq update; apt-get -qqy install python3 procps >/dev/null; bash /gcp/verify/kronosctl-evidence.test.sh'
# With the name of a part, only that part: archive, lost, benchmark, move, fetch, deletion, single, setting or approval.
# Values in the checks are expanded later, by eval.
# shellcheck disable=SC2016,SC2034
set -uo pipefail
[[ "$(uname -s)" == Linux && "$(id -u)" == 0 ]] && command -v python3 >/dev/null && command -v pkill >/dev/null \
  || { echo "Needs Linux, root, python3 and procps, see the head of this file" >&2; exit 2; }

work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
chmod 755 "$work"
# One folder for each case: the disk of Kronos, the bucket, the calls of gcloud and what happens at them.
export CASE="$work/case"
data="$CASE/srv/data"
provision="$(dirname "$0")/../provision"
install -m 0644 "$provision/evidence.py" "$work/evidence.py"
sed -e "s#^ROOT=/srv/kronos#ROOT=$CASE/srv#" -e "s#^EVIDENCE=.*#EVIDENCE=$work/evidence.py#" \
  -e "s#^EVIDENCE_APPROVED=.*#EVIDENCE_APPROVED=$CASE/vm/approved#" \
  "$provision/kronosctl.sh" >"$work/kronosctl"
failed=0
output=""
code=""

ctl() { output="$(bash "$work/kronosctl" "$@" 2>&1)"; code=$?; }
calls() { sed 's/[0-9]\{8\}-[0-9]\{6\}-//g' "$CASE/calls" | paste -sd, -; }
check() {
  if eval "$2"; then echo "PASS $1"; return; fi
  echo "FAIL $1"
  printf '     %s\n' "exit code $code, calls: $(calls)" "$output" "$(cat "$data"/evidence/archived/*.json 2>/dev/null)"
  failed=1
}

# --- Stand-in for gcloud. It writes down every call, and at-<call> says what else happens --------------------------------
mkdir "$work/bin"
export PATH="$work/bin:$PATH"
cat >"$work/bin/gcloud" <<'PY'
#!/usr/bin/env python3
import json, os, re, subprocess, sys
case = os.environ["CASE"]
def parts(url):
    found = re.fullmatch(r"gs://([a-z-]+)/raw-evidence/(.+?)\.zip(?:#(\d+))?", url)
    folder = os.path.join(case, "bucket" if found[1] == "evidence-bucket" else found[1])
    return os.path.join(folder, found[2]), found[2], found[3]
def refuse(text):
    print("ERROR: " + text, file=sys.stderr)
    sys.exit(1)
def hook(name, run):
    with open(case + "/calls", "a") as calls:
        calls.write("%s %s\n" % (name, run))
    with open(case + "/environment", "a") as seen:
        seen.write("%d %s\n" % (os.getuid(), os.environ["CLOUDSDK_CONFIG"]))
    if os.path.exists("%s/at-%s" % (case, name)) and subprocess.run(["bash", "%s/at-%s" % (case, name), run]).returncode:
        refuse("HTTPError 503: the service is not available")
def generation(path):
    with open(path + ".generation") as file:
        return file.read().strip()
def store(path, content):
    with open(path, "wb") as file:
        file.write(content)
    with open(case + "/generation", "r+") as file:
        number = int(file.read()) + 1
        file.seek(0)
        file.write(str(number))
    with open(path + ".generation", "w") as file:
        file.write(str(number))
assert sys.argv[1] == "storage"
command, *rest = sys.argv[2:]
if command == "objects":
    path, run, _ = parts(rest[1])
    hook("list", run)
    bucket = os.path.dirname(path)
    print(json.dumps([{"name": "raw-evidence/%s.zip" % name, "generation": generation(os.path.join(bucket, name)),
                       "size": os.path.getsize(os.path.join(bucket, name))} for name in sorted(os.listdir(bucket))
                      if "." not in name and run in ("*", name)]))
elif command == "rm":
    path, run, wanted = parts(rest[0])
    hook("rm", run)
    if not os.path.exists(path) or wanted != generation(path):
        refuse("The following URLs matched no objects or files:\n" + rest[0])
    os.unlink(path)
    os.unlink(path + ".generation")
elif rest[1].startswith("gs://"):
    path, run, _ = parts(rest[1])
    assert rest[2] == "--if-generation-match=0"
    hook("upload", run)
    if os.path.exists(path):
        refuse("HTTPError 412: At least one of the pre-conditions you specified did not hold.")
    with open(rest[0], "rb") as source:
        store(path, source.read())
    if os.path.exists(case + "/after-upload"):
        subprocess.run(["bash", case + "/after-upload", run])
else:
    path, run, wanted = parts(rest[0])
    hook("download", run)
    if not os.path.exists(path) or wanted and wanted != generation(path):
        refuse("The following URLs matched no objects or files:\n" + rest[0])
    with open(rest[1], "wb") as file, open(path, "rb") as source:
        file.write(source.read())
PY
cat >"$work/bin/docker" <<'SH'
#!/usr/bin/env bash
echo "docker" >>"$CASE/docker"
SH
printf '#!/bin/sh\nexit 0\n' | tee "$work/bin/mountpoint" "$work/bin/iptables" >"$work/bin/systemctl"
chmod 755 "$work/bin/"*

# --- A Kronos with finished runs ------------------------------------------------------------------------------------------
A=20270101-100000-aaaaaa
B=20270101-110000-bbbbbb
C=20270101-120000-cccccc
MARK='{"deletedAt":"2027-01-02T00:00:00Z"}'
json() { mkdir -p "$(dirname "$data/$1")"; printf '%s\n' "$2" >"$data/$1"; }
run() { # run <id>: what the worker leaves behind for a finished run
  json "runs/$1/run-spec.json" '{}'
  json "runs/$1/result.json" '{"verdict":"PASS"}'
  json "runs/$1/status.json" '{"state":"FINISHED"}'
  json "owners/runs/$1.json" '{"owner":"anna@example.com","deletedAt":null}'
  json "runs/$1/executions/race/execution.json" '{}'
  json "runs/$1/executions/race/audit.json" "{\"run\":\"$1\"}"
  seq -f "record %.0f of $1" 20000 >"$data/runs/$1/executions/race/records.txt"
}
# mode <mode> [bucket] [approval]: what deploy.sh writes, accepted by the VM. An empty approval: the bucket was not approved.
settings_of() { printf 'KRONOS_EVIDENCE=%s\nKRONOS_EVIDENCE_BUCKET=%s\nKRONOS_EVIDENCE_CHECKED=%s\n' "$1" "${2:-evidence-bucket}" "${3-checked}"; }
mode() {
  settings_of "$@" >"$CASE/srv/config/kronos.env"
  mkdir -p "$CASE/vm"
  echo "$1 ${2:-evidence-bucket} ${3-checked}" >"$CASE/vm/approved"
}
owned() { chown -R 10001:10001 "$CASE"; }
# The place of the private folders of evidence.py, to see that nothing stays in them. A new one after a kill, which leaves some.
new_tmp() { TMPDIR="$(mktemp -d "$CASE/tmp-XXXXXX")"; export TMPDIR; owned; }
kronos() { # kronos <mode> <run...>
  local id
  unset TMPDIR
  rm -rf -- "${CASE:?}"
  mkdir -p "$CASE/srv/deploy" "$CASE/srv/config" "$CASE/bucket" "$data/state" "$data/requests" "$data/runs" \
    "$data/evidence/requests" "$data/evidence/archived"
  touch "$CASE/srv/.kronos-data-disk" "$CASE/srv/deploy/compose.yaml" "$CASE/calls" "$data/state/worker.lock" \
    "$data/state/load.lock"
  echo 1000 >"$CASE/generation"
  mode "$1"
  shift
  for id in "$@"; do run "$id"; done
  new_tmp
}
at() { printf '%s\n' "$2" >"$CASE/$1"; owned; }
raw() { find "$data/runs/$1/executions/race" -name records.txt -o -name audit.json 2>/dev/null | sed 's#.*/##' | sort | paste -sd' ' -; }
BOTH="audit.json records.txt"
sums() { (cd "$data/runs/$1/executions/race" 2>/dev/null && sha256sum audit.json records.txt 2>/dev/null); }
value() { # value <run> <field>: one field of the note, "no note" without one
  python3 -c 'import json, sys
try:
    print(json.load(open(sys.argv[1]))[sys.argv[2]])
except FileNotFoundError:
    print("no note")' "$data/evidence/archived/$1.json" "$2"
}
change() { # change <run> <field> <JSON>: changes the note
  python3 -c 'import json, sys
path, field, new = sys.argv[1:]
note = json.load(open(path))
note[field] = json.loads(new)
json.dump(note, open(path, "w"))' "$data/evidence/archived/$1.json" "$2" "$3"
}
due() { change "$1" keptUntil '"2027-01-01T00:00:00.000000Z"'; }
hours_left() { python3 -c 'import datetime, sys
end = datetime.datetime.fromisoformat(sys.argv[1].replace("Z", "+00:00"))
print(round((end - datetime.datetime.now(datetime.timezone.utc)).total_seconds() / 3600))' "$(value "$1" keptUntil)"; }
ask() { date >"$data/evidence/requests/$1"; owned; }
requests() { find "$data/evidence/requests" -type f | wc -l; }
delete_report() { # What the portal does: first the mark, then the folder.
  json "owners/runs/$1.json" "$MARK"
  rm -rf -- "${data:?}/runs/$1"
  owned
}
moved() { # moved <run...>: these runs are only in Cloud Storage
  local id
  kronos move "$@"
  for id in "$@"; do sums "$id" >"$CASE/sums-$id"; done
  ctl evidence-archive
  for id in "$@"; do due "$id"; done
  ctl evidence-archive
  : >"$CASE/calls"
}
other_copy() { # other_copy <run> <name...>: a sound ZIP with these names and something else in them
  python3 -c 'import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w") as archive:
    for name in sys.argv[2:]:
        archive.writestr("executions/race/" + name, "other")' "$CASE/bucket/$1" "${@:2}"
}
restored() { [[ "$(sums "$1")" == "$(cat "$CASE/sums-$1")" ]]; }
nothing_left() {
  [[ -z "$(ls -A "$TMPDIR")" && ! -e "$data/evidence/work" && -z "$(find "$data/evidence/archived" -type f ! -name '*.json')" ]]
}
# hold <lockf|flock> <lock>: another process has the lock until it is killed. Java takes the first kind, k6's lock is the second.
hold() {
  : >"$work/held"
  python3 -c 'import fcntl, sys, time
file = open(sys.argv[2], "r+")
getattr(fcntl, sys.argv[1])(file, fcntl.LOCK_EX)
print("held", flush=True)
time.sleep(60)' "$1" "$data/state/$2" >"$work/held" &
  holder=$!
  until grep -q held "$work/held"; do sleep 0.02; done
}
release() { kill -KILL "$holder"; wait "$holder" 2>/dev/null; }
milliseconds() { echo $(($(date +%s%N) / 1000000)); }
# A transfer that hangs: this process of the stand-in has to be gone when evidence.py ends it.
HANG="exec sleep 47.$$"
hangs() { pgrep -f "sleep 47.$$" >/dev/null; }

part_archive() {
  local before
  kronos disk "$A"
  ctl evidence-archive
  check "disk: Cloud Storage is never asked, and nothing is written" \
    '[[ $code == 0 && -z "$(calls)" && "$(raw $A)" == "$BOTH" && "$(value $A files)" == "no note" ]]'
  ctl evidence-state
  check "disk: the counts need no Cloud Storage either" '[[ $code == 0 && -z "$(calls)" && "$output" == *"1 run(s)"* ]]'
  echo >"$CASE/srv/config/kronos.env"
  ctl evidence-archive
  check "settings from before decision 120 mean disk" '[[ $code == 0 && -z "$(calls)" ]]'

  kronos copy "$A" "$B"
  before="$(sums $A)$(sums $B)"
  ctl evidence-archive
  check "copy: every finished run is uploaded, the newest first, and each copy is read back" \
    '[[ $code == 0 && "$(calls)" == "list *,upload bbbbbb,list bbbbbb,download bbbbbb,upload aaaaaa,list aaaaaa,download aaaaaa" ]]'
  check "copy: everything stays on the disk, for good" '[[ "$(sums $A)$(sums $B)" == "$before" && "$(value $A keptUntil)" == None ]]'
  check "the note has size and SHA-256 of both files, and nothing of their content" \
    '[[ "$(value $A files)" == *race/audit.json*"$(sums $A | head -c 64)"*race/records.txt*sha256* && "$(value $A files)" != *"record 1"* ]]'
  check "gcloud runs as the user of the portal, and its token is never on the data disk" \
    '! grep -qv "^10001 $TMPDIR/kronos-evidence-" "$CASE/environment" && nothing_left'
  check "nothing but the two files is in the copy" \
    '[[ "$(python3 -c "import sys, zipfile; print(*zipfile.ZipFile(sys.argv[1]).namelist())" "$CASE/bucket/$A")" == "executions/race/audit.json executions/race/records.txt" ]]'
  : >"$CASE/calls"
  ctl evidence-archive
  check "a second time nothing is uploaded" '[[ $code == 0 && "$(calls)" == "list *" ]]'
  ctl evidence-state
  check "the counts agree with the bucket" \
    '[[ $code == 0 && "$output" == *"2 copied to Cloud Storage, 0 only there"*"good"*"yes"*"copied files: 4"*"objects in the bucket: 2"*"replaced: 0"* ]]'

  kronos copy "$A" "$B"
  json "runs/$A/status.json" '{"state":"RUNNING"}'
  rm "$data/runs/$B/result.json"
  owned
  ctl evidence-archive
  check "a run without an end or without a result is left alone" '[[ $code == 0 && "$(calls)" == "list *" ]]'

  kronos copy "$A"
  at at-upload 'exit 1'
  ctl evidence-archive
  check "an upload that fails leaves everything as it was, and says so" \
    '[[ $code == 1 && "$(raw $A)" == "$BOTH" && "$(value $A files)" == "no note" && "$output" == *"Cloud Storage:"* ]] && nothing_left'
  rm "$CASE/at-upload"
  at after-upload "pkill -KILL -f '$work/evidence.py archive'"
  ctl evidence-archive
  rm "$CASE/after-upload"
  new_tmp
  check "killed between upload and note: the object is there, the note is not" \
    '[[ -e "$CASE/bucket/$A" && "$(value $A files)" == "no note" && "$(raw $A)" == "$BOTH" ]]'
  ctl evidence-archive
  check "the next time the same object is checked and noted, and not written again" \
    '[[ $code == 0 && "$(value $A generation)" == 1001 && "$(cat "$CASE/generation")" == 1001 ]]'

  kronos copy "$A" "$B"
  other_copy "$A" audit.json records.txt
  echo 7 >"$CASE/bucket/$A.generation"
  owned
  ctl evidence-archive
  check "another object with this name is never replaced and never trusted; the other runs go on" \
    '[[ $code == 1 && "$(cat "$CASE/bucket/$A.generation")" == 7 && "$(value $A problem)" == *"differs from"* \
      && "$(value $A generation)" == None && "$(value $B generation)" == 1001 && "$(raw $A)" == "$BOTH" ]]'
  : >"$CASE/calls"
  ctl evidence-archive
  check "such a run is not tried again at once" '[[ "$(calls)" == "list *" ]]'
  change "$A" problemAt '"2026-12-31T00:00:00.000000Z"'
  ctl evidence-archive
  check "but some hours later" '[[ "$(calls)" == *"upload aaaaaa"* ]]'
  ctl evidence-state
  check "and it counts as a problem" '[[ $code == 1 && "$output" == *"1 problem(s)"* ]]'

  kronos copy "$A"
  at after-upload 'printf x | dd of="$CASE/bucket/$1" bs=1 seek=200 conv=notrunc 2>/dev/null'
  ctl evidence-archive
  check "a copy that is damaged on the way is not accepted" \
    '[[ $code == 1 && "$(value $A generation)" == None && "$(value $A problem)" == *"Cloud Storage"* ]]'

  kronos copy "$A"
  echo secret >"$CASE/secret"
  ln -sf "$CASE/secret" "$data/runs/$A/executions/race/records.txt"
  ctl evidence-archive
  check "a link is never followed" '[[ $code == 1 && ! -e "$CASE/bucket/$A" && "$(value $A problem)" == *"no ordinary file"* ]]'
}

# The bucket lost a copy, or is another one.
part_lost() {
  kronos copy "$A" "$B"
  ctl evidence-archive
  rm "$CASE/bucket/$A" "$CASE/bucket/$A.generation"
  : >"$CASE/calls"
  ctl evidence-archive
  check "a lost copy is made again from the disk, checked and noted" \
    '[[ $code == 0 && "$(calls)" == "list *,upload aaaaaa,list aaaaaa,download aaaaaa" && "$(value $A generation)" == "$(cat "$CASE/bucket/$A.generation")" ]]'
  ctl evidence-state
  check "and the counts are right again" '[[ $code == 0 && "$output" == *"objects in the bucket: 2"*"replaced: 0"* ]]'

  rm "$CASE/bucket/$A" "$CASE/bucket/$A.generation"
  echo more >>"$data/runs/$A/executions/race/records.txt"
  : >"$CASE/calls"
  ctl evidence-archive
  check "but never from files that are not those of the note" \
    '[[ $code == 1 && "$(calls)" == "list *" && ! -e "$CASE/bucket/$A" && "$(value $A problem)" == *"not those that were copied"* ]]'

  kronos copy "$A" "$B"
  ctl evidence-archive
  mkdir "$CASE/new-bucket"
  mode copy new-bucket
  owned
  ctl evidence-archive
  check "another bucket gets every copy, and the notes name it" \
    '[[ $code == 0 && -e "$CASE/new-bucket/$A" && -e "$CASE/new-bucket/$B" && "$(value $A bucket)" == new-bucket ]]'
  moved "$A"
  mkdir "$CASE/new-bucket"
  mode move new-bucket
  ask "$A"
  ctl evidence-fetch
  check "files that are only in the earlier bucket come back from there" 'restored $A'
}

# What is wrong with one report does not stop the others.
part_single() {
  kronos copy "$A" "$B"
  echo '{' >"$data/owners/runs/$B.json"
  owned
  ctl evidence-archive
  check "a mark that cannot be read: the other run is copied" '[[ $code == 1 && ! -e "$CASE/bucket/$B" && "$(value $A generation)" =~ ^1 ]]'
  ctl evidence-state
  check "and the counts name the run, and the other ones still count" '[[ $code == 1 && "$output" == *"$B"*"1 copied"*"1 problem(s)"* ]]'
  kronos copy "$A" "$B"
  echo '{' >"$data/evidence/archived/$B.json"
  owned
  ctl evidence-archive
  check "a note that cannot be read: the other run is copied" '[[ $code == 1 && ! -e "$CASE/bucket/$B" && "$(value $A generation)" =~ ^1 ]]'
  kronos copy "$A" "$B"
  at at-upload '[[ "$1" != *bbbbbb ]]'
  ctl evidence-archive
  check "an upload that always fails: the other run is copied" \
    '[[ $code == 1 && "$(value $B files)" == "no note" && "$(value $A generation)" =~ ^1 && "$output" == *"$B: Cloud Storage:"* ]]'
  kronos copy "$A"
  ctl evidence-archive
  delete_report "$A"
  run "$B"
  at at-rm 'exit 1'
  ctl evidence-archive
  check "a copy that cannot be deleted: the other run is copied, and the deletion is tried again" \
    '[[ $code == 1 && "$(value $A generation)" =~ ^1 && "$(value $B generation)" =~ ^1 ]]'
  rm "$CASE/at-rm"
  ctl evidence-archive
  check "until it works" '[[ $code == 0 && ! -e "$CASE/bucket/$A" && "$(value $A files)" == "no note" ]]'
  kronos copy "$A" "$B" "$C" 20270101-130000-dddddd
  at at-upload 'exit 1'
  ctl evidence-archive
  check "when Cloud Storage is silent for three runs in a row, the rest waits" \
    '[[ $code == 1 && "$(grep -c upload "$CASE/calls")" == 3 && "$output" == *"does not answer"* ]] && nothing_left'
}

part_benchmark() {
  local what begin took prober fetcher archiver
  for what in requests/new.json requests/old.cleanup state/active-run.json state/maintenance.json; do
    kronos copy "$A"
    json "$what" '{}'
    owned
    ctl evidence-archive
    check "nothing is copied while this is there: $what" '[[ $code == 0 && -z "$(calls)" && "$output" == *"comes first"* ]]'
  done
  kronos copy "$A"
  hold flock load.lock
  ctl evidence-archive
  check "nothing is copied while k6 sends load" '[[ $code == 0 && -z "$(calls)" ]]'
  release

  kronos copy "$A" "$B"
  at at-upload "touch \"\$CASE/uploading\"; $HANG"
  bash "$work/kronosctl" evidence-archive >/dev/null 2>&1 &
  archiver=$!
  until [[ -e "$CASE/uploading" ]]; do sleep 0.02; done
  begin=$(milliseconds)
  json requests/new.json '{}'
  while hangs; do sleep 0.02; done
  took=$(($(milliseconds) - begin))
  wait "$archiver"
  code=$?
  check "an upload ends when somebody starts a benchmark (after $took ms)" \
    '[[ $code == 0 && $took -lt 1000 && "$(calls)" == "list *,upload bbbbbb" && "$(value $B files)" == "no note" ]] && nothing_left'
  rm "$CASE/at-upload" "$data/requests/new.json"
  ctl evidence-archive
  check "the next time goes on where it ended" '[[ $code == 0 && "$(value $A generation)" =~ ^1 && "$(value $B generation)" =~ ^1 ]]'

  # The locks of k6 and of the worker, tried again and again during an archive and a fetch, as both would do it at a start.
  kronos move "$A" "$B"
  at at-download 'sleep 0.3'
  python3 - "$data/state" >"$work/refused" <<'PY' &
import fcntl, os, sys, time
end, refused = time.time() + 2.5, 0
while time.time() < end:
    for name, lock in (("worker.lock", fcntl.lockf), ("load.lock", fcntl.flock)):
        with open(os.path.join(sys.argv[1], name), "r+") as file:
            try:
                lock(file, fcntl.LOCK_EX | fcntl.LOCK_NB)
            except BlockingIOError:
                refused += 1
    time.sleep(0.003)
print(refused)
PY
  prober=$!
  while kill -0 "$prober" 2>/dev/null; do ctl evidence-archive; ctl evidence-state; ask "$A"; ctl evidence-fetch; done
  wait "$prober"
  check "the locks of k6 and the worker are never taken, not even for a moment" '[[ "$(cat "$work/refused")" == 0 ]]'

  moved "$A"
  ask "$A"
  hold flock load.lock
  bash "$work/kronosctl" evidence-fetch >/dev/null 2>&1 &
  fetcher=$!
  sleep 1.2
  check "a download waits while k6 sends load" '[[ -z "$(calls)" && "$(requests)" == 1 && -z "$(raw $A)" ]]'
  release
  wait "$fetcher"
  check "and is served right after the load" 'restored $A && [[ "$(requests)" == 0 ]]'

  moved "$A"
  ask "$A"
  at at-download "[[ ! -e \"\$CASE/downloading\" ]] || exit 0; touch \"\$CASE/downloading\"; $HANG"
  bash "$work/kronosctl" evidence-fetch >/dev/null 2>&1 &
  fetcher=$!
  until [[ -e "$CASE/downloading" ]]; do sleep 0.02; done
  hold flock load.lock
  begin=$(milliseconds)
  while hangs; do sleep 0.02; done
  took=$(($(milliseconds) - begin))
  check "a transfer ends when the load begins (after $took ms), and the request stays" \
    '[[ $took -lt 1000 && "$(requests)" == 1 && -z "$(raw $A)" ]]'
  release
  wait "$fetcher"
  check "and is done again after the load" 'restored $A && nothing_left'

  # systemd ends the service, for example because the VM stops.
  kronos copy "$A"
  at at-upload "touch \"\$CASE/uploading\"; $HANG"
  bash "$work/kronosctl" evidence-archive >"$CASE/output" 2>&1 &
  archiver=$!
  until [[ -e "$CASE/uploading" ]]; do sleep 0.02; done
  pkill -TERM -f "$work/evidence.py archive"
  wait "$archiver"
  code=$?
  check "the end of the VM ends the transfer and leaves nothing half done" \
    '[[ $code == 0 && "$(value $A files)" == "no note" && "$(raw $A)" == "$BOTH" ]] && ! hangs && nothing_left'
}

part_move() {
  local before
  kronos move "$A"
  before="$(sums $A)"
  ctl evidence-archive
  check "move: after the copy the files stay for a day" '[[ $code == 0 && "$(hours_left $A)" == 24 && "$(sums $A)" == "$before" ]]'
  ctl evidence-archive
  check "move: none of them goes earlier" '[[ "$(raw $A)" == "$BOTH" && "$(hours_left $A)" == 24 ]]'
  due "$A"
  ctl evidence-archive
  check "move: then both leave the disk, and everything else of the run stays" \
    '[[ $code == 0 && -z "$(raw $A)" && -e "$data/runs/$A/result.json" && -e "$data/runs/$A/executions/race/execution.json" ]]'
  ctl evidence-state
  check "the counts say that they are only in Cloud Storage" '[[ $code == 0 && "$output" == *"1 only there"*"good"*"no"* ]]'

  kronos copy "$A"
  ctl evidence-archive
  mode move
  ctl evidence-archive
  check "from copy to move: the day begins with the first start, so no original goes at once" \
    '[[ $code == 0 && "$(raw $A)" == "$BOTH" && "$(hours_left $A)" == 24 ]]'

  due "$A"
  rm "$CASE/bucket/$A" "$CASE/bucket/$A.generation"
  ctl evidence-archive
  check "nothing leaves the disk when the copy is gone: it is made again first, and another day begins" \
    '[[ $code == 0 && "$(raw $A)" == "$BOTH" && -e "$CASE/bucket/$A" && "$(hours_left $A)" == 24 ]]'

  kronos move "$A" "$B"
  ctl evidence-archive
  due "$A"
  due "$B"
  other_copy "$A" audit.json records.txt
  echo 99 >"$CASE/bucket/$A.generation"
  ctl evidence-archive
  check "nothing leaves the disk when the object was replaced by another; other runs go on" \
    '[[ $code == 1 && "$(raw $A)" == "$BOTH" && "$(value $A generation)" != 99 && "$(value $A problem)" == *"differs from"* && -z "$(raw $B)" ]]'

  # Somebody has restored the object: the same content with another generation.
  kronos move "$A"
  ctl evidence-archive
  due "$A"
  echo 99 >"$CASE/bucket/$A.generation"
  : >"$CASE/calls"
  ctl evidence-archive
  check "a restored object is read and compared first, and only then the files leave the disk" \
    '[[ $code == 0 && "$(calls)" == "list *,download aaaaaa,list *" && "$(value $A generation)" == 99 && -z "$(raw $A)" ]]'
  moved "$A"
  mv "$CASE/bucket/$A" "$CASE/kept"
  ctl evidence-archive
  ctl evidence-state
  check "a copy that is gone while nothing is on the disk is a problem that the counts show" \
    '[[ $code == 1 && "$(value $A problem)" == *"is gone"* && "$output" == *"1 problem(s)"*"replaced: $A"* ]]'
  mv "$CASE/kept" "$CASE/bucket/$A"
  echo 98 >"$CASE/bucket/$A.generation"
  ctl evidence-archive
  check "and none any more as soon as it is restored" '[[ $code == 0 && "$(value $A problem)" == None && "$(value $A generation)" == 98 ]]'

  kronos move "$A"
  ctl evidence-archive
  due "$A"
  echo more >>"$data/runs/$A/executions/race/records.txt"
  ctl evidence-archive
  check "nothing leaves the disk when a file differs from the copy" \
    '[[ $code == 1 && "$(raw $A)" == "$BOTH" && "$(value $A problem)" == *"not those of the copy"* ]]'

  kronos move "$A"
  ctl evidence-archive
  due "$A"
  at at-list 'exit 1'
  ctl evidence-archive
  check "nothing leaves the disk when Cloud Storage does not answer" '[[ $code == 1 && "$(raw $A)" == "$BOTH" ]]'
}

part_fetch() {
  local archiver
  moved "$A" "$B"
  check "(both runs are only in Cloud Storage)" '[[ -z "$(raw $A)$(raw $B)" ]]'
  ask "$A"
  ctl evidence-fetch
  check "a request brings exactly the same files back, for a day, and only of this run" \
    'restored $A && [[ $code == 0 && "$(hours_left $A)" == 24 && -z "$(raw $B)" && "$(requests)" == 0 ]] && nothing_left'
  check "only the user of Kronos may read them" '[[ "$(stat -c "%u %a" "$data/runs/$A/executions/race/records.txt")" == "10001 600" ]]'
  : >"$CASE/calls"
  due "$A"
  ask "$A"
  ctl evidence-fetch
  check "files that are still there stay for another day without a transfer" \
    'restored $A && [[ "$(hours_left $A)" == 24 && -z "$(calls)" ]]'
  rm "$data/runs/$A/executions/race/audit.json"
  ask "$A"
  ctl evidence-fetch
  check "a single missing file comes back too" 'restored $A'

  moved "$A"
  rm "$CASE/bucket/$A" "$CASE/bucket/$A.generation"
  ask "$A"
  ctl evidence-fetch
  check "a copy that is gone is answered with the reason" \
    '[[ "$(value $A problem)" == *"is gone"* && "$(value $A problemAt)" == 20* && "$(requests)" == 0 ]]'
  moved "$A"
  printf x | dd of="$CASE/bucket/$A" bs=1 seek=200 conv=notrunc 2>/dev/null
  ask "$A"
  ctl evidence-fetch
  check "a damaged copy never reaches the folder of the run" '[[ -z "$(raw $A)" && "$(value $A problem)" == *damaged* ]] && nothing_left'
  moved "$A"
  other_copy "$A" audit.json records.txt
  ask "$A"
  ctl evidence-fetch
  check "nor does a sound copy with another content" '[[ -z "$(raw $A)" && "$(value $A problem)" == *damaged* ]] && nothing_left'
  moved "$A"
  other_copy "$A" records.txt
  ask "$A"
  ctl evidence-fetch
  check "nor one without all files" '[[ -z "$(raw $A)" && "$(value $A problem)" == *"does not hold the files"* ]] && nothing_left'
  moved "$A"
  at at-download 'exit 1'
  ask "$A"
  ctl evidence-fetch
  check "when Cloud Storage does not answer, only the log of the VM has the details" \
    '[[ "$(value $A problem)" == "Cloud Storage does not answer." && "$output" == *503* ]]'
  rm "$CASE/at-download"
  ask "$A"
  ctl evidence-fetch
  check "the next request works again and forgets the problem" 'restored $A && [[ "$(value $A problem)" == None ]]'

  moved "$A"
  echo 5000 >"$CASE/bucket/$A.generation"
  ask "$A"
  ctl evidence-fetch
  check "what has come back is written down: copy has to prove that before move" '[[ "$(value $A restoredAt)" == 20* ]]'
  check "a copy that was restored in Cloud Storage has another generation, and counts by its content" 'restored $A'

  moved "$A"
  ask "$A"
  touch -d '11 minutes ago' "$data/evidence/requests/$A"
  touch "$data/evidence/requests/strange"
  ctl evidence-fetch
  check "a request that nobody waits for any more, and a name that is no run, go without a transfer" \
    '[[ $code == 0 && -z "$(calls)" && "$(requests)" == 0 ]]'

  moved "$A"
  at at-download "pkill -KILL -f '$work/evidence.py fetch'"
  ask "$A"
  ctl evidence-fetch
  rm "$CASE/at-download"
  new_tmp
  check "a fetch that is killed keeps the request" '[[ "$(requests)" == 1 && -z "$(raw $A)" ]]'
  mkdir "$data/evidence/work"
  echo half >"$data/evidence/work/0"
  owned
  ctl evidence-fetch
  check "and the next one starts from the beginning" 'restored $A && nothing_left'

  # Archive and fetch at the same time, and several requests at once.
  moved "$A" "$B"
  run "$C"
  owned
  at at-upload 'touch "$CASE/uploading"; sleep 0.5'
  bash "$work/kronosctl" evidence-archive >/dev/null 2>&1 &
  archiver=$!
  until [[ -e "$CASE/uploading" ]]; do sleep 0.02; done
  ask "$A"
  ask "$B"
  ctl evidence-fetch
  check "a fetch during an archive waits for its turn, and both are right" 'restored $A && restored $B && [[ $code == 0 ]]'
  wait "$archiver"
  check "the archive went on" '[[ "$(value $C generation)" =~ ^1 && "$(raw $C)" == "$BOTH" ]] && restored $A && nothing_left'

  # One failure is no problem for ever.
  moved "$A"
  at at-download 'exit 1'
  ask "$A"
  ctl evidence-fetch
  rm "$CASE/at-download"
  ctl evidence-state
  check "(one failed download counts as a problem)" '[[ $code == 1 && "$output" == *"1 problem(s)"* ]]'
  ctl evidence-archive
  ctl evidence-state
  check "the next archive looks at the copy again and ends it, also when nobody downloads again" \
    '[[ $code == 0 && "$(value $A problem)" == None && "$output" == *"0 problem(s)"* && -z "$(raw $A)" ]]'

  moved "$A" "$B"
  echo '{' >"$data/evidence/archived/$A.json"
  ask "$A"
  ask "$B"
  output="$(timeout 20 bash "$work/kronosctl" evidence-fetch 2>&1)"
  code=$?
  check "a note that cannot be read does not keep the service busy for ever, nor others waiting" \
    '[[ $code == 0 && "$(requests)" == 0 && "$(grep -c . <<<"$output")" == 2 ]] && restored $B'
  mkdir "$data/evidence/requests/folder"
  owned
  output="$(timeout 2 bash "$work/kronosctl" evidence-fetch 2>&1)"
  code=$?
  check "something that is no request makes one quiet service, not one start after another" '[[ $code == 124 && -z "$output" ]]'

  moved "$A"
  mode disk
  ask "$A"
  ctl evidence-fetch
  check "with disk a request is answered at once, without Cloud Storage" \
    '[[ -z "$(calls)" && "$(value $A problem)" == *"only its own disk"* && "$(requests)" == 0 ]]'
}

part_deletion() {
  moved "$A" "$B"
  delete_report "$A"
  ask "$A"
  ctl evidence-fetch
  check "a deleted report is not brought back" '[[ $code == 0 && -z "$(calls)" && ! -e "$data/runs/$A" && "$(requests)" == 0 ]]'

  moved "$A"
  at at-download "echo '$MARK' >\"\$CASE/srv/data/owners/runs/\$1.json\"; rm -r \"\$CASE/srv/data/runs/\$1\""
  ask "$A"
  ctl evidence-fetch
  check "a report that is deleted during the transfer does not come back" '[[ ! -e "$data/runs/$A" ]] && nothing_left'
  moved "$A"
  at at-download "echo '$MARK' >\"\$CASE/srv/data/owners/runs/\$1.json\""
  ask "$A"
  ctl evidence-fetch
  check "nor when only its mark is there yet" '[[ -d "$data/runs/$A" && -z "$(raw $A)" ]]'

  moved "$A" "$B"
  delete_report "$A"
  ctl evidence-archive
  check "the next archive deletes the copy and the note of a deleted report, and no other" \
    '[[ $code == 0 && ! -e "$CASE/bucket/$A" && "$(value $A files)" == "no note" && -e "$CASE/bucket/$B" && "$(value $B generation)" =~ ^1 ]]'

  kronos copy "$A"
  at after-upload "pkill -KILL -f '$work/evidence.py archive'"
  ctl evidence-archive
  rm "$CASE/after-upload"
  new_tmp
  delete_report "$A"
  ctl evidence-archive
  check "also a copy that never got its note" '[[ $code == 0 && ! -e "$CASE/bucket/$A" ]]'
  kronos copy "$A"
  at after-upload "echo '$MARK' >\"\$CASE/srv/data/owners/runs/\$1.json\"; rm -r \"\$CASE/srv/data/runs/\$1\""
  ctl evidence-archive
  rm "$CASE/after-upload"
  check "a report that is deleted during its copy gets no note" '[[ "$(value $A files)" == "no note" && ! -e "$data/runs/$A" ]]'
  ctl evidence-archive
  check "and loses the copy next time" '[[ ! -e "$CASE/bucket/$A" ]]'

  moved "$A"
  rm -rf -- "${data:?}/runs/$A"
  ctl evidence-archive
  check "a folder that is only missing is no reason to delete the copy" '[[ -e "$CASE/bucket/$A" && "$(value $A generation)" =~ ^1 ]]'
  rm "$data/evidence/archived/$A.json" "$data/owners/runs/$A.json"
  ctl evidence-archive
  ctl evidence-state
  check "a copy of a run from after a restored snapshot is kept and counted" \
    '[[ $code == 0 && -e "$CASE/bucket/$A" && "$output" == *"without a note"*": 1"* ]]'
  moved "$A"
  echo '{"deletedAt":' >"$data/owners/runs/$A.json"
  ctl evidence-archive
  check "a mark that cannot be read deletes nothing" '[[ -e "$CASE/bucket/$A" ]]'
}

# deploy.sh and the VM: what may follow on what.
part_setting() {
  local version
  next() { printf '%s\n' "$1" >"$CASE/next.env"; echo new >"$CASE/next.yaml"; }
  paused() { echo '{}' >"$data/state/maintenance.json"; }
  previous() {
    printf 'KRONOS_DATA_SCHEMA=2\nKRONOS_ACCESS_VERSION=2\n%s\n' "$1" >"$CASE/srv/deploy/kronos.previous.env"
    echo old >"$CASE/srv/deploy/compose.previous.yaml"
  }
  deployed() { cat "$CASE/srv/deploy/compose.yaml"; }

  moved "$A" "$B"
  mode copy
  ctl evidence-archive
  check "back from move to copy: every file comes back and stays for good" \
    'restored $A && restored $B && [[ $code == 0 && "$(value $A keptUntil)" == None && "$output" == *"2 brought back"* ]]'
  ctl evidence-state
  check "the counts say that disk is possible now" '[[ "$output" == *"good"*"yes"* ]]'
  paused
  next "KRONOS_EVIDENCE=disk"
  ctl apply "$CASE/next.yaml" "$CASE/next.env"
  check "then a deployment with disk is allowed" '[[ $code == 0 && "$(deployed)" == new ]]'

  for version in "KRONOS_EVIDENCE=disk" "# from before decision 120"; do
    moved "$A"
    paused
    next "$version"
    ctl apply "$CASE/next.yaml" "$CASE/next.env"
    check "a deployment is refused while files are only in Cloud Storage: $version" \
      '[[ $code == 1 && "$output" == *"Nothing was changed"* && -z "$(deployed)" && ! -e "$CASE/docker" ]]'
  done
  next "$(settings_of copy)"
  ctl apply "$CASE/next.yaml" "$CASE/next.env"
  check "the way back over copy is never refused" '[[ $code == 0 && "$(deployed)" == new ]]'

  moved "$A"
  paused
  previous ""
  ctl rollback
  check "a rollback to a version that cannot bring files back is refused" \
    '[[ $code == 1 && "$output" == *"Nothing was changed"* && -z "$(deployed)" ]]'
  previous "KRONOS_EVIDENCE=copy"
  ctl rollback
  check "and allowed to one that can" '[[ $code == 0 && "$(deployed)" == old ]]'

  kronos move "$A"
  ctl evidence-archive
  paused
  next "KRONOS_EVIDENCE=disk"
  ctl apply "$CASE/next.yaml" "$CASE/next.env"
  check "files that are about to leave the disk count too" '[[ $code == 1 && -z "$(deployed)" ]]'

  kronos disk "$A"
  paused
  previous ""
  mv "$work/evidence.py" "$work/away.py"
  ctl rollback
  check "without any copy nothing is asked, also without evidence.py" '[[ $code == 0 && "$(deployed)" == old ]]'
  ctl evidence-archive
  check "a missing evidence.py is named with its remedy" '[[ $code == 1 && "$output" == *"provision/vm.sh"* ]]'
  mv "$work/away.py" "$work/evidence.py"
  mode somewhere
  ctl evidence-archive
  check "an unknown setting is refused" '[[ $code == 1 && "$output" == *"not disk, copy or move"* ]]'
}

part_approval() {
  local step
  next() { settings_of "$@" >"$CASE/next.env"; echo new >"$CASE/next.yaml"; }
  paused() { echo '{}' >"$data/state/maintenance.json"; }
  goes_on() { rm "$data/state/maintenance.json"; }
  previous() {
    { printf 'KRONOS_DATA_SCHEMA=2\nKRONOS_ACCESS_VERSION=2\n'; settings_of "$@"; } >"$CASE/srv/deploy/kronos.previous.env"
    echo old >"$CASE/srv/deploy/compose.previous.yaml"
  }
  now() { ctl evidence-mode; echo "$output"; }
  apply() { paused; next "$@"; ctl apply "$CASE/next.yaml" "$CASE/next.env"; goes_on; }

  # --- Nothing leaves the VM without an approval that fits -------------------------------------------------------------
  kronos disk "$A"
  apply copy evidence-bucket ""
  ctl evidence-archive
  check "copy without an approval uploads nothing, and says so" \
    '[[ $code == 0 && "$(calls)" == "list *" && "$(raw $A)" == "$BOTH" && "$output" == *"not approved"* && "$(now)" == "copy paused" ]]'
  apply copy
  ctl evidence-archive
  check "with the approval of deploy.sh it does" '[[ $code == 0 && "$(value $A generation)" =~ ^1 && "$(now)" == copy ]]'
  moved "$A"
  run "$B"
  apply copy evidence-bucket ""
  ctl evidence-archive
  check "the way back from move works without an approval: files come back, and nothing new goes out" \
    'restored $A && [[ $code == 0 && "$(value $B files)" == "no note" && "$(calls)" != *upload* ]]'

  # A restored data disk brings the settings of that day. What was approved last is on the other disk of the VM.
  kronos disk "$A"
  settings_of copy >"$CASE/srv/config/kronos.env"
  ctl evidence-archive
  check "a restored snapshot with copy uploads nothing after disk was in force" '[[ "$(calls)" == "list *" && "$(now)" == "copy paused" ]]'
  kronos copy "$A"
  ctl evidence-archive
  settings_of move >"$CASE/srv/config/kronos.env"
  ctl evidence-archive
  change "$A" keptUntil '"2027-01-01T00:00:00.000000Z"'
  ctl evidence-archive
  check "nor does one with move take files off the disk after copy was in force" '[[ "$(raw $A)" == "$BOTH" && "$(now)" == "move paused" ]]'

  # --- Rollback ---------------------------------------------------------------------------------------------------------
  for step in "disk copy disk" "disk move disk" "copy move copy" "move copy copy" "copy disk disk" "move move move"; do
    read -r before earlier after <<<"$step"
    kronos "$before" "$A"
    [[ "$before" == disk ]] || ctl evidence-archive
    [[ "$before" != move || "$earlier" != disk ]] || continue
    previous "$earlier" evidence-bucket older
    paused
    ctl rollback
    check "rollback from $before to a version with $earlier: $after, with the approval of now" \
      '[[ $code == 0 && "$(now)" == "$after" ]] && { [[ "$after" == disk ]] || grep -qx KRONOS_EVIDENCE_CHECKED=checked "$CASE/srv/config/kronos.env"; }'
  done
  kronos copy "$A"
  previous copy earlier-bucket
  paused
  ctl rollback
  check "a rollback does not bring back another bucket" \
    '[[ $code == 0 && "$(grep BUCKET "$CASE/srv/config/kronos.env")" == KRONOS_EVIDENCE_BUCKET=evidence-bucket ]]'
  kronos disk "$A"
  settings_of copy >"$CASE/srv/config/kronos.env"
  previous copy
  paused
  ctl rollback
  check "nor does it approve what is paused" '[[ $code == 0 && "$(now)" == "copy paused" ]]'

  # --- Another bucket ---------------------------------------------------------------------------------------------------
  moved "$A"
  apply move new-bucket
  check "another bucket is refused while files are only in the one of now" \
    '[[ $code == 1 && "$output" == *"Nothing was changed"* && "$(now)" == move && ! -s "$CASE/srv/deploy/compose.yaml" ]]'
  apply copy new-bucket
  check "also on the way back" '[[ $code == 1 && "$(now)" == move ]]'
  ctl evidence-allows copy new-bucket
  check "deploy.sh learns that before it changes anything" '[[ $code == 1 && "$output" == *"Nothing was changed"* ]]'
  apply copy
  ctl evidence-archive
  mkdir "$CASE/new-bucket"
  owned
  apply copy new-bucket
  ctl evidence-archive
  check "and allowed when everything is on the disk for good; then it gets its own copies" \
    '[[ $code == 0 && -e "$CASE/new-bucket/$A" ]] && restored $A'

  # --- move only after a copy that has proven itself ----------------------------------------------------------------------
  kronos disk "$A"
  ctl evidence-allows move evidence-bucket
  check "move straight from disk is refused" '[[ $code == 1 && "$output" == *"move needs KRONOS_EVIDENCE=copy"* ]]'
  kronos copy "$A" "$B"
  touch -d '2 hours ago' "$data/runs/$A/status.json"
  owned
  ctl evidence-allows move evidence-bucket
  check "nor before every run has its copy" '[[ $code == 1 && "$output" == *"1 run(s) of more than an hour ago are not copied"* ]]'
  ctl evidence-archive
  ctl evidence-allows move evidence-bucket
  check "nor before files have really come back from the bucket" '[[ $code == 1 && "$output" == *"no raw files have come back"* ]]'
  rm "$data/runs/$A/executions/race/records.txt"
  ask "$A"
  ctl evidence-fetch
  rm "$CASE/bucket/$B" "$CASE/bucket/$B.generation"
  ctl evidence-allows move evidence-bucket
  check "nor while a copy is gone" '[[ $code == 1 && "$output" == *"gone or were replaced: $B"* && "$output" != *"come back"* ]]'
  ctl evidence-archive
  ctl evidence-allows move new-bucket
  check "nor together with another bucket" '[[ $code == 1 && "$output" == *"same bucket"* ]]'
  settings_of copy evidence-bucket other >"$CASE/srv/config/kronos.env"
  ctl evidence-allows move evidence-bucket
  check "nor while copy is paused" '[[ $code == 1 && "$output" == *"approved and running"* ]]'
  mode copy
  ctl evidence-allows move evidence-bucket
  check "then it is allowed" '[[ $code == 0 && "$output" == *"allowed: move"* ]]'
  apply move
  check "and the VM asks the same again when it happens" '[[ $code == 0 && "$(now)" == move ]]'
  kronos copy "$A"
  apply move
  check "so a deployment that did not ask is refused too" '[[ $code == 1 && "$(now)" == copy ]]'
}

parts=("$@")
((${#parts[@]})) || parts=(archive lost benchmark move fetch deletion single setting approval)
for part in "${parts[@]}"; do "part_$part"; done
exit "$failed"
