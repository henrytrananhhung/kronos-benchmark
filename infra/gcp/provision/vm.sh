#!/usr/bin/env bash
# Step 3. Data disk with daily snapshots, and the private VM (no public address, Shielded VM, OS Login). Safe to run
# again: an existing VM only gets the current startup script and kronosctl, which take effect at the next boot or with
# 'operations/platform.sh refresh'.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

here="$(cd "$(dirname "$0")" && pwd)"
metadata_files="startup-script=$(local_path "$here/vm-startup.sh"),kronosctl=$(local_path "$here/kronosctl.sh")"
metadata_files+=",kronos-evidence=$(local_path "$here/evidence.py")"
metadata="enable-oslogin=TRUE,block-project-ssh-keys=TRUE,kronos-registry-host=$REPO_LOCATION-docker.pkg.dev"
metadata+=",kronos-docker-version=${KRONOS_DOCKER_VERSION:-}"

ensure_or_reuse "Data disk" "${KRONOS_EXISTING_DATA_DISK:-}" \
  "${GC[@]}" compute disks describe "$DATA_DISK" --zone "$KRONOS_ZONE" -- \
  "${GC[@]}" compute disks create "$DATA_DISK" --zone "$KRONOS_ZONE" --type pd-balanced \
  --size "${KRONOS_DATA_DISK_GB}GB" --labels app=kronos

# 18:00 UTC is 02:00 in Singapore. Snapshots stay when the disk is deleted.
ensure_or_reuse "Snapshot schedule" "" \
  "${GC[@]}" compute resource-policies describe "$SNAPSHOT_POLICY" --region "$KRONOS_REGION" -- \
  "${GC[@]}" compute resource-policies create snapshot-schedule "$SNAPSHOT_POLICY" --region "$KRONOS_REGION" \
  --daily-schedule --start-time 18:00 --max-retention-days "$SNAPSHOT_DAYS" \
  --on-source-disk-delete keep-auto-snapshots --storage-location "$KRONOS_REGION"

policies="$("${GC[@]}" compute disks describe "$DATA_DISK" --zone "$KRONOS_ZONE" --format='value(resourcePolicies)')"
if [[ "$policies" != *"/$SNAPSHOT_POLICY"* ]]; then
  log "Data disk: daily snapshots"
  "${GC[@]}" compute disks add-resource-policies "$DATA_DISK" --zone "$KRONOS_ZONE" \
    --resource-policies "$SNAPSHOT_POLICY"
fi

if exists "${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE"; then
  log "VM: already there; updating its startup script and kronosctl"
  "${GC[@]}" compute instances add-metadata "$VM" --zone "$KRONOS_ZONE" --metadata "$metadata" \
    --metadata-from-file "$metadata_files"
else
  log "VM: creating $KRONOS_MACHINE_TYPE without a public address"
  "${GC[@]}" compute instances create "$VM" --zone "$KRONOS_ZONE" \
    --machine-type "$KRONOS_MACHINE_TYPE" --min-cpu-platform "$KRONOS_MIN_CPU_PLATFORM" \
    --subnet "projects/$NETWORK_PROJECT/regions/$KRONOS_REGION/subnetworks/$SUBNET" --no-address \
    --image-family debian-12 --image-project debian-cloud \
    --boot-disk-size "${KRONOS_BOOT_DISK_GB}GB" --boot-disk-type pd-balanced \
    --disk "name=$DATA_DISK,device-name=kronos-data,mode=rw,boot=no,auto-delete=no" \
    --service-account "$SA_EMAIL" --scopes cloud-platform \
    --shielded-secure-boot --shielded-vtpm --shielded-integrity-monitoring \
    --maintenance-policy MIGRATE --deletion-protection \
    --tags "$TAG_VM" --labels app=kronos \
    --metadata "$metadata" --metadata-from-file "$metadata_files"
  log "The first boot installs Docker; follow it with: operations/platform.sh boot-log"
fi
log "Next: provision/load-balancer.sh"
