#!/usr/bin/env bash
# Optional: the bucket for raw evidence of finished runs (decision 120), and the one role on it for the VM's account. Nothing
# uses the bucket before KRONOS_EVIDENCE is copy or move. Safe to run again: it sets the bucket and its access back to what
# this file says. A bucket named in KRONOS_EXISTING_EVIDENCE_BUCKET is never changed.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

bucket="gs://$EVIDENCE_BUCKET"
role="projects/$KRONOS_PROJECT/roles/$EVIDENCE_ROLE"
# A deleted object can be restored as long as a daily snapshot can bring its report back, and a week longer for the work.
keep=$((SNAPSHOT_DAYS + 7))
((keep <= 90)) || die "Google keeps deleted objects for 90 days at most, so KRONOS_SNAPSHOT_DAYS may be 83 at most with this bucket"

ensure_or_reuse "Role for raw evidence" "" \
  gcloud --quiet iam roles describe "$EVIDENCE_ROLE" --project "$KRONOS_PROJECT" -- \
  gcloud --quiet iam roles create "$EVIDENCE_ROLE" --project "$KRONOS_PROJECT" --title "Kronos raw evidence" --stage GA \
  --permissions "$EVIDENCE_RIGHTS" --format=none

if [[ -n "${KRONOS_EXISTING_EVIDENCE_BUCKET:-}" ]]; then
  log "$bucket is named as existing and is not changed. Its owner gives serviceAccount:$SA_EMAIL the rights $EVIDENCE_RIGHTS" \
    "on it, and keeps deleted objects for at least $keep days"
else
  # Names of buckets are shared by everybody, so "it exists" is not enough: it has to be in this project.
  if [[ -z "$("${GC[@]}" storage buckets list --filter="name=$EVIDENCE_BUCKET" --format='value(name)')" ]]; then
    log "Bucket: creating $bucket"
    "${GC[@]}" storage buckets create "$bucket" --location "$KRONOS_REGION" --default-storage-class STANDARD \
      --uniform-bucket-level-access --public-access-prevention --soft-delete-duration "${keep}d"
  fi
  log "Bucket: no public access, one policy for all objects, deleted objects kept for $keep days"
  "${GC[@]}" storage buckets update "$bucket" --uniform-bucket-level-access --public-access-prevention \
    --soft-delete-duration "${keep}d" --update-labels app=kronos
  work="$(mktemp -d)"
  trap 'rm -rf -- "${work:?}"' EXIT
  # Google's own policy for a new bucket also lets in editors and viewers of the project. This one replaces it.
  cat >"$work/policy.json" <<EOF
{"bindings": [
  {"role": "roles/storage.legacyBucketOwner", "members": ["projectOwner:$KRONOS_PROJECT"]},
  {"role": "roles/storage.legacyObjectOwner", "members": ["projectOwner:$KRONOS_PROJECT"]},
  {"role": "$role", "members": ["serviceAccount:$SA_EMAIL"]}
]}
EOF
  log "Access: the owners of the project, and the VM's account with $EVIDENCE_RIGHTS"
  "${GC[@]}" storage buckets set-iam-policy "$bucket" "$(local_path "$work/policy.json")" --format=none \
    || die "The policy is not set yet. Google may not know the new role yet: run this again in a minute"
fi
log "Next: verify/evidence-bucket.sh shows who gets in, also through the project, and what you have to approve"
