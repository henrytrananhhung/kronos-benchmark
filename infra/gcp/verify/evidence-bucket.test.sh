#!/usr/bin/env bash
# Checks of evidence-bucket.sh, storage.sh and of what deploy.sh asks before raw evidence moves (decision 120). Stand-ins for
# gcloud, git and docker answer from files, so nothing reaches Google Cloud. Needs only bash:
#   bash infra/gcp/verify/evidence-bucket.test.sh
# Values in the checks are expanded later, by eval.
# shellcheck disable=SC2016,SC2034
set -uo pipefail
here="$(cd "$(dirname "$0")/.." && pwd)"
work="$(mktemp -d)"
trap 'rm -rf -- "${work:?}"' EXIT
mkdir "$work/bin"
export PATH="$work/bin:$PATH" KRONOS_CONFIG="$work/kronos.env"
failed=0
output=""
code=""
check() {
  if eval "$2"; then echo "PASS $1"; return; fi
  echo "FAIL $1"
  printf '     %s\n' "exit code $code" "$output" "calls: $(cat "$ANSWERS/calls")"
  failed=1
}

# An answer is a file whose name is a part of the command, with + for /. The longest name that fits wins. "refused" is an error.
cat >"$work/bin/gcloud" <<'STANDIN'
#!/usr/bin/env bash
command="$*"
echo "$command" >>"$ANSWERS/calls"
[[ "$command" != *set-iam-policy* ]] || cp "${@: -2:1}" "$ANSWERS/policy"
best=""
for file in "$ANSWERS"/is\ *; do
  name="$(basename "$file")"
  name="${name#is }"
  [[ "$command" != *"${name//+//}"* || ${#name} -le ${#best} ]] || best="$name"
done
[[ -n "$best" ]] || exit 0
[[ "$(cat "$ANSWERS/is $best")" != refused ]] || { echo "ERROR: PERMISSION_DENIED" >&2; exit 1; }
cat "$ANSWERS/is $best"
STANDIN
printf '#!/bin/sh\ncase "$*" in *log*) echo 0123456789abcdef;; esac\n' >"$work/bin/git"
printf '#!/bin/sh\nexit 1\n' >"$work/bin/docker"
chmod +x "$work/bin/"*

answer() { printf '%b' "${2:+$2\n}" >"$ANSWERS/is $1"; }
settings() {
  printf '%s\n' KRONOS_PROJECT=demo KRONOS_REGION=asia-southeast1 KRONOS_ZONE=asia-southeast1-c KRONOS_ADMINS=a@example.com \
    KRONOS_PARTICIPANT_DOMAINS=example.com "$@" >"$KRONOS_CONFIG"
}
VM="serviceAccount:kronos-platform@demo.iam.gserviceaccount.com"
EVIDENCE="projects/demo/roles/kronosEvidence"
RIGHTS="storage.objects.create;storage.objects.delete;storage.objects.get;storage.objects.list"
OWNERS="roles/storage.legacyBucketOwner\tprojectOwner:demo"
# created, location, one policy, public access, seconds that deleted objects are kept, lifecycle, retention, hold, versions
bucket_is() { answer "creation_time,location" "$(IFS='|'; echo "$*")"; }
SOUND=(2027-01-05T00:00:00+0000 ASIA-SOUTHEAST1 True enforced 1814400 "" "" "" "")
today="$(TZ=UTC printf '%(%Y%m%d)T' -1)"
# A bucket and a project as they have to be, with answers in a folder of their own.
sound() {
  ANSWERS="$(mktemp -d "$work/case-XXXXXX")"
  export ANSWERS
  : >"$ANSWERS/calls"
  settings "$@"
  answer "buckets list" demo-kronos-evidence
  bucket_is "${SOUND[@]}"
  answer "resource-policies describe" 14
  answer "snapshots list" "daily-1|True|kronos-data||$today\npre-deploy-1||kronos-data|kronos|20261220\nother||another-disk||20200101"
  answer "disks list" "kronos-data|kronos\nkronos-vm|\nanother-disk|"
  answer "buckets get-iam-policy" "$OWNERS\n$EVIDENCE\t$VM"
  answer "projects get-iam-policy" "roles/owner\tuser:owner@example.com"
  answer "get-ancestors" "project\tdemo\norganization\t42"
  answer "organizations get-iam-policy" "roles/viewer\tuser:viewer@example.com"
  answer "value(projectNumber)" 77
  answer "roles describe kronosEvidence" "$RIGHTS"
  answer "roles describe roles+storage.legacyBucketOwner" "storage.objects.list;storage.buckets.setIamPolicy"
  answer "roles describe roles+storage.admin" "storage.objects.get;storage.buckets.setIamPolicy"
  answer "roles describe roles+storage.legacyObjectReader" "storage.objects.get"
  answer "roles describe roles+compute.serviceAgent" "storage.objects.get;iam.serviceAccounts.actAs"
  answer "roles describe roles+owner" "resourcemanager.projects.setIamPolicy;iam.serviceAccounts.actAs"
  answer "roles describe roles+editor" "iam.serviceAccounts.actAs;storage.buckets.list"
  answer "roles describe roles+viewer" "storage.buckets.list"
}
bucket() { output="$(bash "$here/verify/evidence-bucket.sh" "$@" 2>&1)"; code=$?; }
printed() { sed -n "s/.*set in kronos.env: $1=//p" <<<"$output"; }
# The owner reads the result and approves it, with the value that the check prints.
approve() { # approve <copy | move>
  local name
  bucket "$1"
  for name in KRONOS_EVIDENCE_ACCESS_APPROVED KRONOS_EVIDENCE_MOVE_APPROVED; do
    [[ -z "$(printed $name)" ]] || echo "$name=$(printed $name)" >>"$KRONOS_CONFIG"
  done
}

sound
bucket copy
check "a sound bucket that nobody has approved is no success" \
  '[[ $code == 1 && "$output" == *"not approved"* && "$output" != *FAIL* && "$output" != *"Approved:"* && "$(printed KRONOS_EVIDENCE_ACCESS_APPROVED)" =~ ^[0-9a-f]{32}$ ]]'
check "who gets there in a second step is named, and so is the monitor" \
  '[[ "$output" == *"the monitor uses"*"second step"*"owner@example.com"* && "$output" != *viewer@* ]]'
approve copy
bucket copy
check "with the approval it passes, and does not claim to know every way in" \
  '[[ $code == 0 && "$output" == *"not every one"*"Approved: "* ]]'
check "it only reads" '! grep -qE " (create|update|delete|add-|remove-|set-)" "$ANSWERS/calls"'

# --- An approval ends when something changes ----------------------------------------------------------------------------
outdated() { # outdated <what has changed since the approval>
  bucket copy
  check "the approval ends: $1" '[[ $code == 1 && "$output" == *"for another state"* && "$output" != *"Approved:"* ]]'
}
approved() { sound "$@"; approve copy; }
approved
bucket_is 2027-02-01T00:00:00+0000 "${SOUND[@]:1}"
outdated "the bucket was deleted and made again with the same name"
approved
bucket_is "${SOUND[@]:0:4}" 1900800 "${SOUND[@]:5}"
outdated "deleted objects are kept for another time"
approved
answer "projects get-iam-policy" "roles/owner\tuser:owner@example.com\nroles/owner\tuser:second@example.com"
outdated "one more account gets there in a second step"
approved
answer "projects get-iam-policy" "roles/compute.serviceAgent\tserviceAccount:service-77@compute-system.iam.gserviceaccount.com\nroles/owner\tuser:owner@example.com"
outdated "one more account of Google reaches it"
answer "projects get-iam-policy" "roles/owner\tuser:owner@example.com\tY29uZGl0aW9u"
approve copy
answer "projects get-iam-policy" "roles/owner\tuser:owner@example.com"
outdated "an access has lost its condition"
approved
answer "roles describe roles+viewer" "iam.serviceAccounts.actAs"
outdated "a role has got another right that leads there"
approved
answer "organizations get-iam-policy" refused
outdated "something cannot be read any more"
approved
echo KRONOS_EXISTING_EVIDENCE_BUCKET=theirs >>"$KRONOS_CONFIG"
outdated "another bucket with the same settings and accounts"
approved
answer "projects get-iam-policy" "roles/owner\tuser:owner@example.com\nroles/viewer\tuser:new@example.com"
bucket copy
check "the approval stays when somebody gets a role that does not lead there" '[[ $code == 0 ]]'

# --- What cannot be read needs an exception in writing --------------------------------------------------------------------

refused() { # refused <what> <part of the line>: the last change has to make the check fail
  local reason="$2"
  bucket copy
  check "refused: $1" '[[ $code == 1 && "$output" == *"FAIL"*"$reason"*"No approval helps"* && -z "$(printed KRONOS_EVIDENCE_ACCESS_APPROVED)" ]]'
}
sound
bucket_is "${SOUND[@]:0:3}" inherited "${SOUND[@]:4}"
refused "public access is possible" "no public access"
sound
bucket_is "${SOUND[@]:0:2}" False "${SOUND[@]:3}"
refused "objects can have rights of their own" "one policy"
sound
bucket_is "${SOUND[0]}" US "${SOUND[@]:2}"
refused "another region" "location"
sound
bucket_is "${SOUND[@]:0:5}" "SetStorageClass;Delete" "" "" ""
refused "a lifecycle rule deletes objects" "lifecycle rule"
sound
bucket_is "${SOUND[@]:0:6}" 2592000 "" ""
refused "a retention policy keeps the copies of deleted reports" "retention policy"
sound
bucket_is "${SOUND[@]:0:7}" True ""
refused "so does a hold" "hold"
sound
answer "creation_time,location" refused
refused "the settings of the bucket cannot be read" "cannot be read"
sound
answer "buckets get-iam-policy" "$OWNERS\n$EVIDENCE\t$VM\nroles/storage.legacyObjectReader\tprojectViewer:demo"
refused "Google's own policy still lets in viewers of the project" "projectViewer:demo"
sound
answer "buckets get-iam-policy" "$OWNERS\n$EVIDENCE\t$VM\nroles/storage.legacyObjectReader\tallUsers"
refused "everybody gets in" "allUsers"
sound
answer "projects get-iam-policy" "roles/storage.admin\tuser:x@example.com"
refused "somebody has a storage role on the project" "x@example.com reaches the evidence through the project"
sound
answer "organizations get-iam-policy" "roles/storage.admin\tgroup:all@example.com"
refused "a group has a storage role on the organization" "group:all@example.com reaches the evidence through the organization 42"
sound
answer "buckets get-iam-policy" "$OWNERS"
refused "the VM has no rights" "lacks on the bucket: storage.objects.create"
sound
answer "projects get-iam-policy" "roles/compute.serviceAgent\tserviceAccount:service-77@demo.iam.gserviceaccount.com"
refused "an account of the project has a name like one of Google's" "service-77@demo"

sound
answer "projects get-iam-policy" "roles/compute.serviceAgent\tserviceAccount:service-77@compute-system.iam.gserviceaccount.com"
approve copy
bucket copy
check "an account of Google itself is named, and is no failure" \
  '[[ $code == 0 && "$output" == *"an account of Google itself"*compute-system* ]]'
# Every way in that a role can hold alone. Without it in the list, nobody would know of x@example.com.
for right in iam.serviceAccountKeys.create iam.serviceAccounts.getAccessToken iam.roles.update cloudbuild.builds.create \
  storage.hmacKeys.create storage.buckets.update compute.instances.osLogin compute.disks.useReadOnly compute.snapshots.useReadOnly; do
  sound
  answer "iam service-accounts get-iam-policy" "roles/some.role\tuser:x@example.com"
  answer "roles describe roles+some.role" "$right"
  bucket copy
  check "named: who has only $right" '[[ "$output" == *"second step"*"x@example.com"* ]]'
done
for unread in "organizations get-iam-policy" "get-ancestors" "projects get-iam-policy" "roles describe roles+viewer"; do
  sound
  answer "$unread" refused
  approve copy
  bucket copy
  check "an approval alone does not do for what cannot be read: $unread" \
    '[[ $code == 1 && "$output" == *"NOT VERIFIED"*"NOT proven to be restricted"*"KRONOS_EVIDENCE_ACCESS_EXCEPTION"* && "$output" != *"Approved:"* ]]'
done
echo 'KRONOS_EVIDENCE_ACCESS_EXCEPTION="  "' >>"$KRONOS_CONFIG"
bucket copy
check "nor does an empty reason" '[[ $code == 1 ]]'
echo 'KRONOS_EVIDENCE_ACCESS_EXCEPTION="Owner, 2027-01-05: the organization was asked"' >>"$KRONOS_CONFIG"
bucket copy
check "with a written exception it passes, and still says what is not proven" \
  '[[ $code == 0 && "$output" == *"NOT proven to be restricted: Owner, 2027-01-05"*"Approved: unverified-"* ]]'
answer "organizations get-iam-policy" refused
bucket copy
check "an exception does not cover the next thing that cannot be read" '[[ $code == 1 && "$output" == *"for another state"* ]]'
approved 'KRONOS_EVIDENCE_ACCESS_EXCEPTION="from an earlier time"'
answer "organizations get-iam-policy" refused
bucket copy
check "nor does an old one turn an approval of verified access into one of unverified access" '[[ $code == 1 ]]'
sound
answer "buckets list" ""
bucket copy
check "a bucket with this name in another project is not accepted" '[[ $code == 1 && "$output" == *"is not in demo"* ]]'

# --- Deleted objects and snapshots ----------------------------------------------------------------------------------------
seven_days() { bucket_is "${SOUND[@]:0:4}" 604800 "${SOUND[@]:5}"; }
sound
seven_days
bucket move
check "move is refused when daily snapshots live longer than deleted objects" \
  '[[ $code == 1 && "$output" == *"FAIL deleted objects are kept for 7 days, but daily snapshots for 14 days"* ]]'
approve copy
bucket copy
check "for copy that does not matter: the disk and every snapshot have the files" '[[ $code == 0 ]]'
for unknown in "" refused; do
  sound
  answer "resource-policies describe" "$unknown"
  bucket move
  check "move is refused when nobody knows how long snapshots live: ${unknown:-no schedule}" \
    '[[ $code == 1 && "$output" == *"unknown number"*"Result: the bucket is not as it has to be"* ]]'
done
sound
bucket_is "${SOUND[@]:0:4}" "" "${SOUND[@]:5}"
bucket move
check "or how long deleted objects are kept" '[[ $code == 1 && "$output" == *"FAIL deleted objects are kept for 0 days"*"Result:"* ]]'

sound
approve copy
bucket move
check "the approval of copy is none for move" \
  '[[ $code == 1 && "$output" == *"1 old state(s)"*"snapshot pre-deploy-1"* && -n "$(printed KRONOS_EVIDENCE_MOVE_APPROVED)" && "$output" != *daily-1* && "$output" != *other* ]]'
approve move
bucket move
check "with both approvals move passes" '[[ $code == 0 && "$output" == *"Approved:"* ]]'
old_states() { # old_states <what> <part of the line>: one more old state ends the approval of move, and is named
  local name="$2"
  bucket move
  check "the approval of move ends: $1" '[[ $code == 1 && "$output" == *"$name"* && "$output" == *"for another state"* ]]'
  bucket move --already
  check "but it is asked only when move begins: $1" '[[ $code == 0 ]]'
}
sound
approve move
answer "snapshots list" "pre-deploy-1||kronos-data|kronos|20261220\npre-deploy-2||kronos-data|kronos|20261221"
old_states "another snapshot without an end" "snapshot pre-deploy-2"
sound
approve move
answer "snapshots list" "pre-deploy-1||kronos-data|kronos|20261220\ndaily-9|True|kronos-data-20270101-120000||$today"
old_states "a daily snapshot of an earlier data disk" "snapshot daily-9"
sound
approve move
answer "snapshots list" "pre-deploy-1||kronos-data|kronos|20261220\ndaily-0|True|kronos-data||20200101"
old_states "a daily snapshot that should be gone" "snapshot daily-0"
sound
approve move
answer "disks list" "kronos-data|kronos\nkronos-vm|\nkronos-data-20270101-120000|kronos"
old_states "the old disk that a restore has kept" "disk kronos-data-20270101-120000"
for list in "snapshots list" "disks list"; do
  sound
  answer "$list" refused
  bucket move
  check "move is refused when nobody can look: $list" '[[ $code == 1 && "$output" == *"FAIL the snapshots and disks"* ]]'
done
sound KRONOS_EXISTING_EVIDENCE_BUCKET=theirs
answer "value(name)" ""
answer "buckets describe gs:++theirs --format=value(name)" refused
bucket copy
check "an existing bucket that cannot be read is no success" '[[ $code == 1 && "$output" != *"Result: nothing wrong"* ]]'

# --- storage.sh -----------------------------------------------------------------------------------------------------------
storage() { output="$(bash "$here/provision/storage.sh" 2>&1)"; code=$?; }
sound
answer "buckets list" ""
storage
check "a new bucket: private, in the region, and deleted objects outlive the daily snapshots by a week" \
  '[[ $code == 0 ]] && grep -q "buckets create gs://demo-kronos-evidence --location asia-southeast1 .*--public-access-prevention --soft-delete-duration 21d" "$ANSWERS/calls"'
check "its policy names the owners and the VM, and nobody else" \
  '[[ "$(grep -o "\"members\": [^]]*" "$ANSWERS/policy" | sort -u | wc -l)" == 2 && "$(cat "$ANSWERS/policy")" == *"$VM"* \
    && "$(cat "$ANSWERS/policy")" != *project[EV]* ]]'
sound KRONOS_SNAPSHOT_DAYS=84
storage
check "snapshots that live longer than Google keeps deleted objects are refused before anything is created" \
  '[[ $code == 1 && ! -s "$ANSWERS/calls" ]]'
sound KRONOS_EXISTING_EVIDENCE_BUCKET=theirs
storage
check "a bucket that is named as existing is never changed" '[[ $code == 0 ]] && ! grep -q "storage buckets" "$ANSWERS/calls"'

# --- deploy.sh asks before its snapshot, so before anything changes -------------------------------------------------------
deploy() { # deploy <mode on the VM>
  answer "image_summary.digest" sha256:1
  answer "evidence-mode" "$1"
  answer "compute disks snapshot" refused
  : >"$ANSWERS/calls"
  output="$(bash "$here/deploy/deploy.sh" up 2>&1)"
  code=$?
}
asked() { grep -q "buckets get-iam-policy" "$ANSWERS/calls"; }
went_on() { grep -q "compute disks snapshot" "$ANSWERS/calls"; }
sound
deploy disk
check "deploy with disk asks nothing about bucket or mode" '! asked && ! grep -q evidence-mode "$ANSWERS/calls" && went_on'
for step in "disk copy" "disk move" "copy move"; do
  sound "KRONOS_EVIDENCE=${step#* }"
  deploy "${step% *}"
  check "deploy from ${step/ / to } is refused without an approval" '[[ $code == 1 && "$output" == *"nothing was changed"* ]] && asked && ! went_on'
  approve "${step#* }"
  deploy "${step% *}"
  check "and goes on with it" 'asked && went_on'
  bucket_is "${SOUND[@]:0:3}" inherited "${SOUND[@]:4}"
  deploy "${step% *}"
  check "but not when the bucket has changed since" '[[ $code == 1 && "$output" == *"nothing was changed"* ]] && asked && ! went_on'
done
sound KRONOS_EVIDENCE=copy
approve copy
echo KRONOS_EXISTING_EVIDENCE_BUCKET=theirs >>"$KRONOS_CONFIG"
deploy copy
check "deploy with another bucket looks at that one, and the old approval does not count" \
  '[[ $code == 1 ]] && grep -q "get-iam-policy gs://theirs" "$ANSWERS/calls" && ! went_on'
sound KRONOS_EVIDENCE=copy
approve copy
answer "organizations get-iam-policy" refused
deploy disk
check "the first copy is refused when a policy cannot be read" '[[ $code == 1 && "$output" == *"NOT VERIFIED"* ]] && ! went_on'
sound KRONOS_EVIDENCE=move
approve copy
deploy move
check "deploy from move to move does not ask for the old snapshots again" 'went_on'
deploy "move paused"
check "but after a restored snapshot it does" '[[ $code == 1 && "$output" == *KRONOS_EVIDENCE_MOVE_APPROVED* ]]'
sound KRONOS_EVIDENCE=move
approve move
answer "evidence-allows" refused
deploy copy
check "the VM has the last word, before anything changes" '[[ $code == 1 && "$output" == *"The VM refuses"* ]] && ! asked && ! went_on'
for current in move "copy paused"; do
  sound KRONOS_EVIDENCE=copy
  bucket_is "${SOUND[@]:0:3}" inherited "${SOUND[@]:4}"
  deploy "$current"
  check "the way back is not held up, but uploads nothing: $current to copy" 'asked && went_on && [[ "$output" == *"nothing is uploaded"* ]]'
done
sound KRONOS_EVIDENCE=copy
deploy ""
check "an older kronosctl on the VM is named with its remedy" '[[ $code == 1 && "$output" == *"older kronosctl"* ]] && ! went_on'
sound KRONOS_EVIDENCE=cloud
deploy disk
check "an unknown setting is refused" '[[ $code == 1 && "$output" == *"must be disk, copy or move"* ]]'

exit "$failed"
