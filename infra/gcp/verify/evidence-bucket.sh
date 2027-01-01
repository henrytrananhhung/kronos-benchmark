#!/usr/bin/env bash
# Is the bucket for raw evidence as it has to be, who can reach it, and has the owner approved exactly that (decision 120)?
# Reads only, and changes nothing. deploy.sh up asks it each time that raw evidence may leave the VM.
#   evidence-bucket.sh [copy]           the settings of the bucket and everybody who reaches it
#   evidence-bucket.sh move             also whether deleted objects outlive old states of the data disk
#   evidence-bucket.sh move --already   without the approval of those old states, which counts for the moment when move begins
# It looks at the bucket, the project, and the folders and organization above it. What it may not read, it names: then nobody
# can say that access is restricted, and only a written exception of the owner lets files out. An approval is a fingerprint of
# what was found, so it ends by itself when the bucket, a setting or an access changes. Members of groups are not resolved.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud
mode="${1:-copy}"
[[ ("$mode" == copy || "$mode" == move) && ("${2:-}" == "" || "${2:-}" == --already) ]] \
  || die "usage: evidence-bucket.sh [copy | move [--already]]"

bucket="gs://$EVIDENCE_BUCKET"
account="serviceAccount:$SA_EMAIL"
work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
touch "$work/bindings" "$work/facts"
failed=0
unread=()
pass() { echo "PASS $*"; }
fail() { echo "FAIL $*"; failed=1; }
note() { echo "NOTE $*"; }
expect() { if [[ "$2" == "$3" ]]; then pass "$1"; else fail "$1: ${2:-nothing} instead of $3"; fi; }
# What an approval covers. fingerprint reads it, whatever its order.
fact() { printf '%s\n' "$*" >>"$work/facts"; }
fingerprint() {
  local sum
  if command -v sha256sum >/dev/null; then sum="$(sort | sha256sum)"; else sum="$(sort | shasum -a 256)"; fi
  printf '%s' "${sum:0:32}"
}

if [[ -n "${KRONOS_EXISTING_EVIDENCE_BUCKET:-}" ]]; then
  exists "${GC[@]}" storage buckets describe "$bucket" || die "$bucket is named as existing but was not found"
elif [[ -z "$("${GC[@]}" storage buckets list --filter="name=$EVIDENCE_BUCKET" --format='value(name)')" ]]; then
  die "$bucket is not in $KRONOS_PROJECT. Run provision/storage.sh first"
fi

# --- Settings of the bucket -------------------------------------------------------------------------------------------
# In one answer, because an empty field means "not set" only when the bucket could be read. The time of its creation tells a
# bucket from a later one with the same name.
fields='creation_time,location,uniform_bucket_level_access,public_access_prevention,soft_delete_policy.retentionDurationSeconds'
fields+=',lifecycle_config.rule[].action.type,retention_policy.retentionPeriod,default_event_based_hold,versioning_enabled'
settings="$("${GC[@]}" storage buckets describe "$bucket" --format="value[separator=\"|\"]($fields)" 2>/dev/null \
  | tr -d '\r' || true)"
IFS='|' read -r created location uniform public deleted_for rules retention hold _ <<<"$settings"
fact "bucket|$EVIDENCE_BUCKET|$settings"
if [[ -z "$created" ]]; then
  fail "the settings of the bucket cannot be read"
else
  expect "location" "$(tr '[:upper:]' '[:lower:]' <<<"$location")" "$KRONOS_REGION"
  expect "one policy for all objects" "$uniform" True
  expect "no public access" "$public" enforced
  if [[ "$rules" == *Delete* ]]; then
    fail "a lifecycle rule of the bucket deletes objects, so evidence would disappear by itself"
  else
    pass "no lifecycle rule deletes objects"
  fi
  if [[ -n "$retention" || "$hold" == True ]]; then
    fail "a retention policy or hold of the bucket keeps objects, so the copy of a deleted report could not be deleted"
  else
    pass "no retention policy or hold keeps the copies of deleted reports"
  fi
fi

# --- Who has which role, and where ------------------------------------------------------------------------------------
# collect <where> <command that reads a policy...>. A condition is part of the access, so it is kept too, encoded.
collect() {
  local where="$1"
  shift
  if "$@" --flatten='bindings[].members' \
    --format='value(bindings.role,bindings.members,bindings.condition.expression.encode(base64))' \
    >"$work/policy" 2>/dev/null; then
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
# Who gets there in a second step: with the VM's account or a key of it, through a build, as anybody on the VM, with a copy of
# its disk, or by changing a policy, a role or the bucket.
indirect='^iam\.serviceAccounts\.(actAs|getAccessToken|implicitDelegation|signBlob|signJwt|setIamPolicy)$'
indirect+='|^iam\.(serviceAccountKeys\.create|roles\.update)$|^cloudbuild\.builds\.create$'
indirect+='|^resourcemanager\.(projects|folders|organizations)\.setIamPolicy$'
indirect+='|^storage\.(hmacKeys\.create|buckets\.update|managedFolders\.setIamPolicy)$'
indirect+='|^compute\.(instances\.(osLogin|osAdminLogin|setMetadata|setServiceAccount)|projects\.setCommonInstanceMetadata)$'
indirect+='|^compute\.(disks\.(createSnapshot|use|useReadOnly)|snapshots\.useReadOnly)$'
project_number="$(project_number | tr -d '\r')"
vm_access=""
second=()
while IFS=$'\t' read -r where role member condition; do
  file="$(rights_file "$role")"
  if [[ ! -s "$file" ]]; then unread+=("role $role"); continue; fi
  if grep -qE "$direct" "$file"; then
    fact "direct|$where|$role|$member|${condition:-}"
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
    fact "second|$where|$role|$member|${condition:-}"
    second+=("$member ($role, $where${condition:+, with a condition})")
  fi
done < <(tr -d '\r' <"$work/bindings" | sort -u)

missing=""
for right in ${EVIDENCE_RIGHTS//,/ }; do grep -qxF "$right" <<<"$vm_access" || missing+=" $right"; done
if [[ -n "$missing" ]]; then fail "the VM's account lacks on the bucket:$missing"; else pass "the VM's account can copy, check, bring back and delete"; fi
extra="$(grep -E '^storage\.' <<<"$vm_access" | sort -u | grep -vxF "$(tr ',' '\n' <<<"$EVIDENCE_RIGHTS")" | paste -sd' ' - || true)"
[[ -z "$extra" ]] || note "the VM's account has more rights on the bucket than it needs: $extra"
fact "rights of the VM's account|$extra"
note "the monitor uses the VM's account too, so it could technically do the same"
for person in "${second[@]+"${second[@]}"}"; do note "in a second step, as with the data disk: $person"; done

# --- Deleted objects and old states of the data disk -----------------------------------------------------------------
# A report that comes back with an old state needs its object, which Google keeps only for a while after its deletion.
old=()
if [[ "$mode" == move ]]; then
  kept=$((${deleted_for:-0} / 86400))
  daily="$("${GC[@]}" compute resource-policies describe "$SNAPSHOT_POLICY" --region "$KRONOS_REGION" \
    --format='value(snapshotSchedulePolicy.retentionPolicy.maxRetentionDays)' 2>/dev/null | tr -dc '0-9' || true)"
  if [[ -n "$daily" ]] && ((kept > daily)); then
    pass "deleted objects are kept for $kept days, longer than the daily snapshots ($daily days)"
  else
    fail "deleted objects are kept for $kept days, but daily snapshots for ${daily:-an unknown number of} days: a restored" \
      "snapshot would bring back reports whose raw evidence is gone. Run provision/storage.sh"
  fi
  # Also those of earlier data disks, and the disks themselves: backup.sh restore keeps the old one.
  ours="^($DATA_DISK|$KRONOS_PREFIX-data(-[0-9]+-[0-9]+)?)\$"
  # Two days later than its end, a daily snapshot that is still there has none.
  TZ=UTC printf -v expired '%(%Y%m%d)T' "$(($(date +%s) - (${daily:-0} + 2) * 86400))"
  if "${GC[@]}" compute snapshots list >"$work/snapshots" 2>/dev/null \
    --format='value[separator="|"](name,autoCreated,sourceDisk.basename(),labels.app,creationTimestamp.date("%Y%m%d",tz=UTC))' \
    && "${GC[@]}" compute disks list --format='value[separator="|"](name,labels.app)' >"$work/disks" 2>/dev/null; then
    while IFS='|' read -r name automatic source app day; do
      [[ "$app" == kronos || "$source" =~ $ours ]] || continue
      [[ "$automatic" == True && "$source" == "$DATA_DISK" && ! "$day" < "$expired" ]] || old+=("snapshot $name")
    done < <(tr -d '\r' <"$work/snapshots")
    while IFS='|' read -r name app; do
      [[ "$name" != "$DATA_DISK" && "$name" != "$VM" && ("$app" == kronos || "$name" =~ $ours) ]] || continue
      old+=("disk $name")
    done < <(tr -d '\r' <"$work/disks")
  else
    fail "the snapshots and disks of the project cannot be listed"
  fi
fi

# --- Result and approval ---------------------------------------------------------------------------------------------
if ((failed)); then
  echo "Result: the bucket is not as it has to be. No approval helps against a FAIL"
  exit 1
fi
approval="$(fingerprint <"$work/facts")"
if ((${#unread[@]})); then
  what="$(printf '%s\n' "${unread[@]}" | sort -u | paste -sd, - | sed 's/,/, /g')"
  echo "NOT VERIFIED: this account cannot read $what"
  # Another name, so that an approval of what was verified never covers what was not.
  approval="unverified-$({ cat "$work/facts"; echo "$what"; } | fingerprint)"
fi
waiting=0
# needs <setting> <value> <what it approves>
needs() {
  waiting=1
  [[ -z "${!1:-}" ]] || echo "The approval in $1 was for another state: something has changed since."
  echo "To approve $3, set in kronos.env: $1=$2"
}
[[ "${KRONOS_EVIDENCE_ACCESS_APPROVED:-}" == "$approval" ]] \
  || needs KRONOS_EVIDENCE_ACCESS_APPROVED "$approval" "this bucket with these settings and everybody named above"
if ((${#unread[@]})) && [[ ! "${KRONOS_EVIDENCE_ACCESS_EXCEPTION:-}" =~ [^[:space:]] ]]; then
  waiting=1
  echo "Access is NOT proven to be restricted. Let somebody look who may read it. To accept it as it is, also write down who" \
    "decided that, when and why: KRONOS_EVIDENCE_ACCESS_EXCEPTION=\"...\""
fi
if [[ "$mode" == move && "${2:-}" != --already ]]; then
  note "${#old[@]} old state(s) of the data have no end:$(printf ' %s,' "${old[@]+"${old[@]}"}" | sed 's/,$//')"
  echo "From a state of before move, everything comes back. From a later one, a report that was deleted more than $kept days" \
    "before comes back without its raw evidence."
  recovery="$({ echo "$approval|$kept|$daily"; printf '%s\n' "${old[@]+"${old[@]}"}"; } | fingerprint)"
  [[ "${KRONOS_EVIDENCE_MOVE_APPROVED:-}" == "$recovery" ]] \
    || needs KRONOS_EVIDENCE_MOVE_APPROVED "$recovery" "move with these old states, after a restore has been tried"
fi
if ((waiting)); then
  echo "Result: nothing wrong was found, but it is not approved, so nothing leaves the VM"
  exit 1
fi
if ((${#unread[@]})); then
  echo "Result: approved by an exception, NOT proven to be restricted: $KRONOS_EVIDENCE_ACCESS_EXCEPTION"
else
  echo "Result: the bucket is as it has to be, and who reaches it is approved. The check finds the usual ways in, not every one"
fi
echo "Approved: $approval"
