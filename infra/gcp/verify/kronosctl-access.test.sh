#!/usr/bin/env bash
# Checks of kronosctl's access commands and rollback guard (decisions 106 and 107), on a copy pointed at a temporary
# folder. Needs bash and python3, no root, no Docker, no Google Cloud:  bash infra/gcp/verify/kronosctl-access.test.sh
set -uo pipefail

work="$(mktemp -d)"
trap 'rm -rf -- "$work"' EXIT
root="$work/srv"
sed "s#^ROOT=/srv/kronos#ROOT=$root#" "$(dirname "$0")/../provision/kronosctl.sh" >"$work/kronosctl"
mkdir -p "$root/access" "$root/data/access/state" "$root/data/owners" "$root/data/state" "$root/deploy" "$root/config"
failed=0

ctl() { bash "$work/kronosctl" "$@"; }
check() { if eval "$2"; then echo "PASS $1"; else echo "FAIL $1"; failed=1; fi; }
access_file() { cat "$root/access/access.json"; }
reading() { # reading <seconds ago> <participants as JSON>
  python3 - "$root/data/access/state/participants.json" "$1" "$2" <<'PY'
import datetime, json, sys
path, ago, participants = sys.argv[1], int(sys.argv[2]), json.loads(sys.argv[3])
at = datetime.datetime.now(datetime.timezone.utc) - datetime.timedelta(seconds=ago)
json.dump({"readAt": at.isoformat().replace("+00:00", "Z"), "etag": "BwY1", "participants": participants},
          open(path, "w"))
PY
}
runtime() { printf 'KRONOS_PORTAL_IMAGE=x\n%s\n' "$@" >"$root/config/kronos.env"; }

echo '{"admins": ["hal@x.com"], "participants": ["hal@x.com", "Mia@x.com", "ned@x.com"], "other": 1}' \
  >"$root/access/access.json"

# admins
out=$(ctl admins --admins hal@x.com --participants a@x.com 2>&1)
check "admins refuses --participants" '[[ $? != 0 && "$out" == *"Admin -> Access"* ]]'
out=$(ctl access --admins hal@x.com 2>&1)
check "the old access command is refused before anything is written" \
  '[[ $? != 0 && "$out" == *"renamed to admins"* && "$(access_file)" == *Mia@x.com* ]]'
ctl admins --admins 'Hal@x.com,ann@x.com' --max-runs-per-day 3 >/dev/null
check "admins writes administrators and limit, keeps the participant list and other fields" \
  'python3 -c "import json,sys; d=json.load(open(sys.argv[1])); sys.exit(not (d[\"admins\"]==[\"ann@x.com\",\"hal@x.com\"] and d[\"maxRunsPerDay\"]==3 and \"participants\" in d and d[\"other\"]==1))" "$root/access/access.json"'

# the switch
runtime KRONOS_ACCESS_VERSION=2
out=$(ctl participants-from-iam 2>&1)
check "no switch without a reading of the policy" '[[ $? != 0 && "$out" == *"has not read"* ]] && grep -q participants "$root/access/access.json"'
reading 400 '["mia@x.com", "ned@x.com"]'
out=$(ctl participants-from-iam 2>&1)
check "no switch with a reading older than 5 minutes" '[[ $? != 0 && "$out" == *"older than 5 minutes"* ]]'
reading 10 '["mia@x.com"]'
out=$(ctl participants-from-iam 2>&1)
check "no switch when somebody would lose access" '[[ $? != 0 && "$out" == *"would lose access: ned@x.com"* ]]'
reading 10 '["mia@x.com", "ned@x.com", "zed@x.com"]'
out=$(ctl participants-from-iam 2>&1)
check "no switch when somebody would gain access" '[[ $? != 0 && "$out" == *"would gain access: zed@x.com"* ]]'
reading 10 '["mia@x.com", "ned@x.com"]'
runtime KRONOS_DATA_SCHEMA=2
out=$(ctl participants-from-iam 2>&1)
check "no switch while the deployed portal is older" '[[ $? != 0 && "$out" == *"older than decision 107"* ]]'
runtime KRONOS_DATA_SCHEMA=2 KRONOS_ACCESS_VERSION=2
out=$(ctl access-state 2>&1)
check "access-state says the switch keeps everybody's access" '[[ "$out" == *"keeps everybody"* ]]'
out=$(ctl participants-from-iam 2>&1)
check "the switch removes the list when the reading agrees" '[[ $? == 0 ]] && ! grep -q participants "$root/access/access.json"'
out=$(ctl participants-from-iam 2>&1)
check "a second switch is refused" '[[ $? != 0 && "$out" == *"already switched"* ]]'

# rollback guard
cp "$root/config/kronos.env" "$root/deploy/kronos.env" 2>/dev/null
touch "$root/deploy/compose.yaml" "$root/deploy/compose.previous.yaml" "$root/data/state/maintenance.json"
echo '{"version": 2}' >"$root/data/owners/schema.json"
printf 'KRONOS_PORTAL_IMAGE=old\n' >"$root/deploy/kronos.previous.env"
out=$(ctl rollback 2>&1)
check "rollback to a version that predates application roles is refused" \
  '[[ $? != 0 && "$out" == *"data version 1"* ]] && grep -q KRONOS_DATA_SCHEMA=2 "$root/config/kronos.env"'
printf 'KRONOS_DATA_SCHEMA=2\n' >"$root/deploy/kronos.previous.env"
reading 1000 '["mia@x.com", "ned@x.com"]'
out=$(ctl rollback 2>&1)
check "rollback before the switch's version is refused without a usable reading" \
  '[[ $? != 0 && "$out" == *"older than 15 minutes"* ]] && ! grep -q participants "$root/access/access.json"'
reading 60 '["mia@x.com", "ned@x.com", "hal@x.com"]'
out=$(ctl rollback 2>&1)
check "rollback writes the participants back for the older portal, without administrators" \
  'python3 -c "import json,sys; sys.exit(json.load(open(sys.argv[1]))[\"participants\"] != [\"mia@x.com\",\"ned@x.com\"])" "$root/access/access.json"'
check "the rollback went past the guard to the switch of files" '[[ "$out" == *"not mounted"* ]]'
printf 'KRONOS_DATA_SCHEMA=2\nKRONOS_ACCESS_VERSION=2\n' >"$root/deploy/kronos.previous.env"
python3 -c 'import json,sys; p=sys.argv[1]; d=json.load(open(p)); d.pop("participants"); json.dump(d, open(p,"w"))' \
  "$root/access/access.json"
out=$(ctl rollback 2>&1)
check "rollback between versions of decision 107 leaves access.json alone" \
  '! grep -q participants "$root/access/access.json" && [[ "$out" == *"not mounted"* ]]'

exit "$failed"
