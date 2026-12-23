#!/usr/bin/env bash
# Builds, publishes and deploys Kronos to the VM without interrupting a benchmark.
#   deploy.sh build      build both images from the committed tree and push them, tagged with the Git commit
#   deploy.sh up         build if needed, snapshot the data disk, drain, wait until idle, switch, check, undrain
#   deploy.sh rollback   the same switch back to the previous version (across a schema change: restore a snapshot)
#   deploy.sh status     what runs on the VM
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud git

# DataSchema.VERSION of the portal; DataSchemaTest compares the two.
DATA_SCHEMA=2

image_ref() { printf '%s/%s:%s' "$REGISTRY" "$1" "$COMMIT"; }

# What the two Dockerfiles copy. The images are tagged with the last commit that changed any of it, so a change of
# infra/ or docs/ alone deploys without building again.
IMAGE_INPUTS=(gradlew settings.gradle.kts build.gradle.kts gradle.properties gradle contract core worker
  mock-app/build.gradle.kts portal)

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
EOF
  log "Administrators in access.json"
  kronosctl admins "${ACCESS_ARGS[@]}"
  folder="$(to_vm "$work/compose.yaml" "$work/kronos.env")"
  log "Switching to $COMMIT"
  switch "apply $folder/compose.yaml $folder/kronos.env"
  log "Deployed $COMMIT: https://$domain_name"
}

case "${1:-}" in
  build) build ;;
  up) up ;;
  rollback) switch rollback; log "Rolled back" ;;
  status) kronosctl status ;;
  *) die "usage: deploy.sh build|up|rollback|status" ;;
esac
