#!/usr/bin/env bash
# Builds, publishes and deploys Kronos to the VM without interrupting a benchmark.
#   deploy.sh build      build both images from the committed tree and push them, tagged with the Git commit
#   deploy.sh up         build if needed, snapshot the data disk, drain, wait until idle, switch, check, undrain
#   deploy.sh rollback   the same switch back to the previous version (across a schema change: restore a snapshot)
#   deploy.sh launcher   the page with Wake Up on Cloud Run, after provision/launcher.sh. up and rollback leave it alone
#   deploy.sh status     what runs on the VM
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud git

# DataSchema.VERSION of the portal; DataSchemaTest compares the two.
DATA_SCHEMA=2

image_ref() { printf '%s/%s:%s' "$REGISTRY" "$1" "$COMMIT"; }

# What the two Dockerfiles copy. The images are tagged with the last commit that changed any of it, so a change of
# infra/ alone, or of a document that participants cannot download, deploys without building again.
IMAGE_INPUTS=(gradlew settings.gradle.kts build.gradle.kts gradle.properties gradle contract core worker
  mock-app/build.gradle.kts portal docs/integration-guide.md docs/workloads.md)

commit() {
  local repo
  repo="$(local_path "$REPO_DIR")"
  [[ -z "$(git -C "$repo" status --porcelain)" ]] || die "The working tree has changes; deploy only committed code"
  COMMIT="$(git -C "$repo" log -1 --format=%H -- "${IMAGE_INPUTS[@]}" | cut -c1-12)"
  [[ -n "$COMMIT" ]] || die "No commit found for the image sources"
}

published() {
  gcloud artifacts docker images describe "$(image_ref "$1")" --format='value(image_summary.digest)' 2>/dev/null
}

build() {
  require_tools docker
  commit
  gcloud auth configure-docker "$REPO_LOCATION-docker.pkg.dev" --quiet >/dev/null
  local name
  for name in portal worker; do
    if [[ -n "$(published "$name")" ]]; then
      log "$name $COMMIT: already published"
      continue
    fi
    log "Building $name $COMMIT"
    docker build --platform linux/amd64 --pull -f "$(local_path "$REPO_DIR/$name/Dockerfile")" -t "$(image_ref "$name")" \
      "$(local_path "$REPO_DIR")"
    docker push "$(image_ref "$name")"
  done
}

digest_ref() {
  local digest
  digest="$(published "$1")"
  [[ -n "$digest" ]] || die "$(image_ref "$1") is not published; run deploy.sh build"
  printf '%s/%s@%s' "$REGISTRY" "$1" "$digest"
}

# Drains, waits until no benchmark and no cleanup runs, then runs the given kronosctl step. A benchmark is never
# stopped: when it does not end in time, the deploy gives up and new runs are allowed again.
switch() {
  local step="$1"
  kronosctl drain
  if ! kronosctl wait-idle "${KRONOS_DRAIN_TIMEOUT_MINUTES:-45}"; then
    kronosctl undrain
    die "A benchmark is still running; nothing was changed. Try again later"
  fi
  if ! kronosctl "$step" || ! kronosctl healthy; then
    warn "The new version is not healthy. Kronos stays drained: no new benchmark starts."
    warn "Look at: operations/platform.sh logs. Then: deploy/deploy.sh rollback, or operations/platform.sh undrain"
    exit 1
  fi
  kronosctl undrain
}

# May raw evidence leave the VM with this deployment (decision 120)? Asked each time, because the bucket, its settings and who
# reaches it can change without anybody here. Sets CHECKED, the approval that the VM keeps; without it files only come back.
check_evidence() {
  CHECKED=""
  [[ "$EVIDENCE" != disk ]] || return 0
  local current found arguments=("$EVIDENCE")
  current="$(kronosctl evidence-mode | tr -d '\r' | grep -oxE '(disk|copy|move)( paused)?' | tail -1)" \
    || die "The VM has an older kronosctl. Run provision/vm.sh, then operations/platform.sh refresh, then this again"
  log "Raw evidence: $current -> $EVIDENCE in $EVIDENCE_BUCKET"
  kronosctl evidence-allows "$EVIDENCE" "$EVIDENCE_BUCKET" || die "The VM refuses this step, see above; nothing was changed"
  # The old snapshots are approved once, when move begins: each deployment adds one. A restored snapshot begins it again.
  [[ "$current" != move ]] || arguments+=(--already)
  log "Who can reach the bucket, and is that approved? This takes about a minute"
  if found="$(bash "$GCP_DIR/verify/evidence-bucket.sh" "${arguments[@]}" 2>&1)"; then
    printf '%s\n' "$found" >&2
    CHECKED="$(sed -n 's/^Approved: //p' <<<"$found" | tr -d '\r')"
    [[ -n "$CHECKED" ]] || die "The check of the bucket gave no approval; nothing was changed"
    return 0
  fi
  printf '%s\n' "$found" >&2
  # The way back is never held up: the files have to come home, also from a bucket that is not trusted any more.
  if [[ "$EVIDENCE" == copy && ("$current" == move* || "$current" == *paused) ]]; then
    warn "Files come back from the bucket, but nothing is uploaded until the check passes and deploy.sh up has run again"
    return 0
  fi
  die "Raw evidence may not leave the VM with KRONOS_EVIDENCE=$EVIDENCE, see above; nothing was changed"
}

up() {
  build
  local portal worker vm_ip number backend_id audience domain_name folder
  portal="$(digest_ref portal)"
  worker="$(digest_ref worker)"
  vm_ip="$("${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" --format='value(networkInterfaces[0].networkIP)')"
  number="$(project_number)"
  backend_id="$("${GC[@]}" compute backend-services describe "$BACKEND" --global --format='value(id)')"
  audience="/projects/$number/global/backendServices/$backend_id"
  domain_name="$(domain)"
  load_access
  # The folders, firewall rules and access commands come from the kronosctl on the VM, not from the images.
  kronosctl access-state >/dev/null \
    || die "The VM has an older kronosctl. Run provision/vm.sh, then operations/platform.sh refresh, then this again"
  check_evidence

  local snapshot
  snapshot="pre-deploy-$COMMIT-$(date -u +%Y%m%d-%H%M%S)"
  log "Snapshot of the data disk: $snapshot"
  "${GC[@]}" compute disks snapshot "$DATA_DISK" --zone "$KRONOS_ZONE" --snapshot-names "$snapshot" \
    --storage-location "$KRONOS_REGION" --labels app=kronos,reason=pre-deploy

  local work
  work="$(mktemp -d)"
  # Expanded now: work is local to this function and gone when the script exits.
  # shellcheck disable=SC2064
  trap "rm -rf -- '$work'" EXIT
  cp "$GCP_DIR/deploy/compose.yaml" "$work/compose.yaml"
  cat >"$work/kronos.env" <<EOF
# Written by deploy.sh for commit $COMMIT. No secrets.
KRONOS_PORTAL_IMAGE=$portal
KRONOS_WORKER_IMAGE=$worker
KRONOS_VM_IP=$vm_ip
KRONOS_DOMAIN=$domain_name
KRONOS_IAP_AUDIENCE=$audience
KRONOS_MONITORING_ACCOUNT=$SA_EMAIL
# Version of the data (application roles, decision 106): kronosctl rollback refuses a version that knows an older one.
KRONOS_DATA_SCHEMA=$DATA_SCHEMA
# 2: participants come from the IAP policy once kronosctl participants-from-iam has switched (decision 107).
KRONOS_ACCESS_VERSION=2
KRONOS_IAP_RESOURCE=projects/$number/iap_web/compute/services/$backend_id
KRONOS_PARTICIPANT_DOMAINS=$PARTICIPANT_DOMAINS
KRONOS_ACCESS_CHANGES=$ACCESS_CHANGES
# Raw evidence of finished runs (decision 120): disk, copy or move.
KRONOS_EVIDENCE=$EVIDENCE
KRONOS_EVIDENCE_BUCKET=$EVIDENCE_BUCKET
KRONOS_EVIDENCE_CHECKED=$CHECKED
EOF
  if [[ "$CHECKED" == unverified-* ]]; then
    printf '# Security exception of the owner: %s\n' "$(tr '\r\n' '  ' <<<"$KRONOS_EVIDENCE_ACCESS_EXCEPTION")" >>"$work/kronos.env"
  fi
  log "Administrators in access.json"
  kronosctl admins "${ACCESS_ARGS[@]}"
  folder="$(to_vm "$work/compose.yaml" "$work/kronos.env")"
  log "Switching to $COMMIT"
  switch "apply $folder/compose.yaml $folder/kronos.env"
  log "Deployed $COMMIT: https://$domain_name"
}

# The page with Wake Up is one more command of the worker's image (decision 113). Everybody in the participants' domains
# may open it. Whether they may also press the button, it asks the portal's IAP policy each time.
launcher() {
  exists "${GC[@]}" iam service-accounts describe "$LAUNCHER_SA" || die "Run provision/launcher.sh first"
  load_access
  build
  local image number backend_id domain_name members work
  image="$(digest_ref worker)"
  number="$(project_number)"
  backend_id="$("${GC[@]}" compute backend-services describe "$BACKEND" --global --format='value(id)')"
  domain_name="$(domain)"
  members="$({ tr , '\n' <<<"$PARTICIPANT_DOMAINS" | sed 's/^/domain:/'; tr , '\n' <<<"$ADMINS" | sed 's/^/user:/'; } \
    | sed 's/.*/"&"/' | paste -sd, -)"

  work="$(mktemp -d)"
  # Expanded now, as in up.
  # shellcheck disable=SC2064
  trap "rm -rf -- '$work'" EXIT
  # In a file, because Git Bash on Windows would rewrite the first path in an argument.
  cat >"$work/launcher.yaml" <<EOF
KRONOS_IAP_AUDIENCE: /projects/$number/locations/$KRONOS_REGION/services/$LAUNCHER
KRONOS_LAUNCHER_VM: projects/$KRONOS_PROJECT/zones/$KRONOS_ZONE/instances/$VM
KRONOS_LAUNCHER_GROUP: projects/$KRONOS_PROJECT/zones/$KRONOS_ZONE/instanceGroups/$INSTANCE_GROUP
KRONOS_LAUNCHER_BACKEND: projects/$KRONOS_PROJECT/global/backendServices/$BACKEND
KRONOS_IAP_RESOURCE: projects/$number/iap_web/compute/services/$backend_id
KRONOS_PORTAL_URL: https://$domain_name
EOF
  printf '{"bindings":[{"role":"roles/iap.httpsResourceAccessor","members":[%s]}]}\n' "$members" >"$work/policy.json"

  log "Deploying the launcher $COMMIT"
  "${GC[@]}" run deploy "$LAUNCHER" --region "$KRONOS_REGION" --image "$image" --args launcher \
    --service-account "$LAUNCHER_SA" --env-vars-file "$(local_path "$work/launcher.yaml")" \
    --no-allow-unauthenticated --iap --min-instances 0 --max-instances 1 --cpu 1 --memory 512Mi \
    --labels app=kronos --format=none
  # run deploy does this too, but only warns when it fails.
  log "Only IAP may call it"
  "${GC[@]}" run services add-iam-policy-binding "$LAUNCHER" --region "$KRONOS_REGION" --role roles/run.invoker \
    --member "serviceAccount:service-$number@gcp-sa-iap.iam.gserviceaccount.com" --format=none \
    || die "Nobody can open the page yet. After the first use of IAP on Cloud Run, Google may need a few minutes to create" \
      "IAP's account. Then run deploy.sh launcher again"
  log "Who may open the page: $PARTICIPANT_DOMAINS and the administrators"
  "${GC[@]}" iap web set-iam-policy "$(local_path "$work/policy.json")" --resource-type cloud-run \
    --service "$LAUNCHER" --region "$KRONOS_REGION" --format=none
  log "Wake Up: $("${GC[@]}" run services describe "$LAUNCHER" --region "$KRONOS_REGION" --format='value(status.url)')"
}

case "${1:-}" in
  build) build ;;
  up) up ;;
  rollback) switch rollback; log "Rolled back" ;;
  launcher) launcher ;;
  status) kronosctl status ;;
  *) die "usage: deploy.sh build|up|rollback|launcher|status" ;;
esac
