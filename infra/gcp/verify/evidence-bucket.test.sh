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
# A bucket and a project as they have to be, with answers in a folder of their own.
sound() {
  ANSWERS="$(mktemp -d "$work/case-XXXXXX")"
  export ANSWERS
  : >"$ANSWERS/calls"
  settings "$@"
  answer "buckets list" demo-kronos-evidence
  answer "value(location)" ASIA-SOUTHEAST1
  answer "value(uniform_bucket_level_access)" True
  answer "value(public_access_prevention)" enforced
  answer "value(soft_delete_policy.retentionDurationSeconds)" 1814400
  answer "resource-policies describe" 14
  answer "snapshots list" "True\tdaily\n\tpre-deploy-1\n\tmanual-1"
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

sound
bucket move
check "a sound bucket passes, and only then access counts as restricted" \
  '[[ $code == 0 && "$output" == *"Only the accounts above reach the evidence"* && "$output" != *FAIL* ]]'
check "who gets there in a second step is named, and so is the monitor" \
  '[[ "$output" == *"the monitor uses"*"second step"*"owner@example.com"* && "$output" != *viewer@* ]]'
check "snapshots without an end are named" '[[ "$output" == *"2 snapshot(s) of deployments"* ]]'
check "it only reads" '! grep -qE " (create|update|delete|add-|remove-|set-)" "$ANSWERS/calls"'

refused() { # refused <what> <part of the line>: the last change has to make the check fail
  local reason="$2"
  bucket copy
  check "refused: $1" '[[ $code == 1 && "$output" == *"FAIL"*"$reason"* && "$output" != *"Only the accounts"* ]]'
}
sound
answer "value(public_access_prevention)" inherited
refused "public access is possible" "no public access"
sound
answer "value(uniform_bucket_level_access)" False
refused "objects can have rights of their own" "one policy"
sound
answer "value(location)" US
refused "another region" "location"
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
bucket copy
check "an account of Google itself is named, and is no failure" \
  '[[ $code == 0 && "$output" == *"an account of Google itself"*compute-system* ]]'
for unread in "organizations get-iam-policy" "get-ancestors" "projects get-iam-policy" "roles describe roles+viewer"; do
  sound
  answer "$unread" refused
  bucket copy
  check "what cannot be read is named, and access does not count as restricted: $unread" \
    '[[ $code == 0 && "$output" == *"NOT VERIFIED"*"NOT proven to be restricted"* ]]'
done
sound
answer "buckets list" ""
bucket copy
check "a bucket with this name in another project is not accepted" '[[ $code == 1 && "$output" == *"is not in demo"* ]]'

# --- Deleted objects and snapshots ----------------------------------------------------------------------------------------
sound
answer "value(soft_delete_policy.retentionDurationSeconds)" 604800
bucket move
check "move is refused when daily snapshots live longer than deleted objects" \
  '[[ $code == 1 && "$output" == *"FAIL deleted objects are kept for 7 days, but daily snapshots for 14 days"* ]]'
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
answer "value(soft_delete_policy.retentionDurationSeconds)" refused
bucket move
check "or how long deleted objects are kept" '[[ $code == 1 && "$output" == *"FAIL deleted objects are kept for 0 days"*"Result:"* ]]'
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
  check "deploy from ${step/ / to } looks at the bucket first" 'asked && went_on'
  sound "KRONOS_EVIDENCE=${step#* }"
  answer "value(public_access_prevention)" inherited
  deploy "${step% *}"
  check "and changes nothing when it does not fit" '[[ $code == 1 && "$output" == *"nothing was changed"* ]] && ! went_on'
done
sound KRONOS_EVIDENCE=move
answer "value(soft_delete_policy.retentionDurationSeconds)" 604800
deploy copy
check "deploy to move is refused when deleted objects do not outlive the snapshots" '[[ $code == 1 ]] && ! went_on'
for step in "move copy" "copy copy" "move move"; do
  sound "KRONOS_EVIDENCE=${step#* }"
  answer "value(public_access_prevention)" inherited
  deploy "${step% *}"
  check "deploy from ${step/ / to } is not held up" '! asked && went_on'
done
sound KRONOS_EVIDENCE=copy
deploy ""
check "an older kronosctl on the VM is named with its remedy" '[[ $code == 1 && "$output" == *"older kronosctl"* ]] && ! went_on'
sound KRONOS_EVIDENCE=cloud
deploy disk
check "an unknown setting is refused" '[[ $code == 1 && "$output" == *"must be disk, copy or move"* ]]'

exit "$failed"
