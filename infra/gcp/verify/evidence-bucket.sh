#!/usr/bin/env bash
# Is the bucket for raw evidence as it has to be, and who can reach it (decision 120)? Reads only, and changes nothing.
#   evidence-bucket.sh [copy|move]   move also checks that deleted objects outlive the daily snapshots
# It looks at the bucket, the project, and the folders and organization above it. What it may not read, it names: then nobody
# can say that access is restricted. Members of groups are not resolved. Ends with an error when something is wrong.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud
mode="${1:-copy}"
[[ "$mode" == copy || "$mode" == move ]] || die "usage: evidence-bucket.sh [copy|move]"

bucket="gs://$EVIDENCE_BUCKET"
account="serviceAccount:$SA_EMAIL"
work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
touch "$work/bindings"
failed=0
unread=()
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; failed=1; }
note() { echo "NOTE $*"; }
expect() { if [[ "$2" == "$3" ]]; then pass "$1"; else fail "$1: ${2:-nothing} instead of $3"; fi; }

if [[ -n "${KRONOS_EXISTING_EVIDENCE_BUCKET:-}" ]]; then
  exists "${GC[@]}" storage buckets describe "$bucket" || die "$bucket is named as existing but was not found"
elif [[ -z "$("${GC[@]}" storage buckets list --filter="name=$EVIDENCE_BUCKET" --format='value(name)')" ]]; then
  die "$bucket is not in $KRONOS_PROJECT. Run provision/storage.sh first"
fi
# What cannot be read stays empty, and an empty value never passes.
field() { "${GC[@]}" storage buckets describe "$bucket" --format="value($1)" 2>/dev/null || true; }
expect "location" "$(field location | tr '[:upper:]' '[:lower:]')" "$KRONOS_REGION"
expect "one policy for all objects" "$(field uniform_bucket_level_access)" True
expect "no public access" "$(field public_access_prevention)" enforced

# --- Who has which role, and where ------------------------------------------------------------------------------------
# collect <where> <command that reads a policy...>
collect() {
  local where="$1"
  shift
  if "$@" --flatten='bindings[].members' --format='value(bindings.role,bindings.members)' >"$work/policy" 2>/dev/null; then
    awk -v where="$where" '{ print where "\t" $0 }' "$work/policy" >>"$work/bindings"
  else
    unread+=("$where")
  fi
}
collect bucket "${GC[@]}" storage buckets get-iam-policy "$bucket"
collect "VM's account" "${GC[@]}" iam service-accounts get-iam-policy "$SA_EMAIL"
collect project gcloud --quiet projects get-iam-policy "$KRONOS_PROJECT"
if gcloud --quiet projects get-ancestors "$KRONOS_PROJECT" --format='value(type,id)' >"$work/ancestors" 2>/dev/null; then
  while read -r type id; do
    case "$type" in
      folder) collect "folder $id" gcloud --quiet resource-manager folders get-iam-policy "$id" ;;
      organization) collect "organization $id" gcloud --quiet organizations get-iam-policy "$id" ;;
    esac
  done < <(tr -d '\r' <"$work/ancestors")
else
  unread+=("folders and organization")
fi

# The rights of every role, a few roles at a time.
rights_file() { printf '%s/rights-%s' "$work" "$(tr '/ ' '__' <<<"$1")"; }
read_rights() {
  local describe=(gcloud --quiet iam roles describe "$1")
  case "$1" in
    projects/*) describe=(gcloud --quiet iam roles describe "${1##*/}" --project "$(cut -d/ -f2 <<<"$1")") ;;
    organizations/*) describe=(gcloud --quiet iam roles describe "${1##*/}" --organization "$(cut -d/ -f2 <<<"$1")") ;;
  esac
  "${describe[@]}" --format='value(includedPermissions)' 2>/dev/null | tr -d '\r' | tr ';' '\n' >"$(rights_file "$1")" || true
}
number=0
while read -r role; do
  read_rights "$role" &
  ((++number % 6)) || wait
done < <(cut -f2 "$work/bindings" | tr -d '\r' | sort -u)
wait

# --- What that means for the evidence ---------------------------------------------------------------------------------
direct='^storage\.objects\.|^storage\.buckets\.setIamPolicy$'
# Whoever may use the VM's account, be root on the VM, copy its disk or change the policies gets there in a second step.
indirect='^iam\.serviceAccounts\.(actAs|getAccessToken|implicitDelegation|signBlob|signJwt|setIamPolicy)$'
indirect+='|^resourcemanager\.(projects|folders|organizations)\.setIamPolicy$'
indirect+='|^compute\.(instances\.(osAdminLogin|setMetadata)|disks\.(createSnapshot|use))$'
project_number="$(project_number | tr -d '\r')"
vm_access=""
second=()
while IFS=$'\t' read -r where role member; do
  file="$(rights_file "$role")"
  if [[ ! -s "$file" ]]; then unread+=("role $role"); continue; fi
  if grep -qE "$direct" "$file"; then
    if [[ "$where" == bucket && "$member" == "$account" ]]; then
      vm_access+="$(cat "$file")"$'\n'
    elif [[ "$where" == bucket && "$member" == "projectOwner:$KRONOS_PROJECT" ]]; then
      note "owners of the project reach the evidence ($role)"
    elif [[ "$member" =~ ^serviceAccount:service-$project_number@(.+)\.iam\.gserviceaccount\.com$ \
      && "${BASH_REMATCH[1]}" != "$KRONOS_PROJECT" ]]; then
      note "an account of Google itself reaches the evidence: ${member#*:}, through the $where ($role)"
    else
      fail "$member reaches the evidence through the $where ($role)"
    fi
  elif grep -qE "$indirect" "$file"; then
    second+=("$member ($role, $where)")
  fi
done < <(tr -d '\r' <"$work/bindings" | sort -u)

missing=""
for right in ${EVIDENCE_RIGHTS//,/ }; do grep -qxF "$right" <<<"$vm_access" || missing+=" $right"; done
if [[ -n "$missing" ]]; then fail "the VM's account lacks on the bucket:$missing"; else pass "the VM's account can copy, check, bring back and delete"; fi
extra="$(grep -E '^storage\.' <<<"$vm_access" | sort -u | grep -vxF "$(tr ',' '\n' <<<"$EVIDENCE_RIGHTS")" | paste -sd' ' - || true)"
[[ -z "$extra" ]] || note "the VM's account has more rights on the bucket than it needs: $extra"
note "the monitor uses the VM's account too, so it could technically do the same"
for person in "${second[@]+"${second[@]}"}"; do note "in a second step, as with the data disk: $person"; done

# --- Deleted objects and snapshots -----------------------------------------------------------------------------------
if [[ "$mode" == move ]]; then
  seconds="$(field soft_delete_policy.retentionDurationSeconds | tr -dc '0-9')"
  kept=$((${seconds:-0} / 86400))
  daily="$("${GC[@]}" compute resource-policies describe "$SNAPSHOT_POLICY" --region "$KRONOS_REGION" \
    --format='value(snapshotSchedulePolicy.retentionPolicy.maxRetentionDays)' 2>/dev/null | tr -dc '0-9' || true)"
  if [[ -n "$daily" ]] && ((kept > daily)); then
    pass "deleted objects are kept for $kept days, longer than the daily snapshots ($daily days)"
  else
    fail "deleted objects are kept for $kept days, but daily snapshots for ${daily:-an unknown number of} days: a restored" \
      "snapshot would bring back reports whose raw evidence is gone. Run provision/storage.sh"
  fi
  endless="$("${GC[@]}" compute snapshots list --filter="sourceDisk~/$DATA_DISK\$" --format='value(autoCreated,name)' \
    | grep -civ '^true' || true)"
  note "$endless snapshot(s) of deployments and by hand have no end. Those from before move hold the raw files themselves. One" \
    "taken later needs the bucket: a report that is deleted more than $kept days before such a snapshot is restored comes back" \
    "without its raw evidence"
fi

if ((${#unread[@]})); then
  echo "NOT VERIFIED: this account cannot read $(printf '%s\n' "${unread[@]}" | sort -u | paste -sd, - | sed 's/,/, /g')"
fi
if ((failed)); then
  echo "Result: the bucket is not as it has to be"
elif ((${#unread[@]})); then
  echo "Result: nothing wrong was found, but access is NOT proven to be restricted"
else
  echo "Result: the bucket is as it has to be. Only the accounts above reach the evidence"
fi
exit "$failed"
