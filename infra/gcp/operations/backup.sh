#!/usr/bin/env bash
# Snapshots of the data disk. Daily ones come from the snapshot schedule (provision/vm.sh); deploy.sh takes one before
# every deploy.
#   backup.sh snapshot [label]   take one now (the disk stays in use)
#   backup.sh list
#   backup.sh restore <snapshot> create a new disk from a snapshot and put it in place of the current one, which is
#                                kept, detached, for comparison or a way back
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

case "${1:-}" in
  snapshot)
    name="manual-${2:-backup}-$(date -u +%Y%m%d-%H%M%S)"
    "${GC[@]}" compute disks snapshot "$DATA_DISK" --zone "$KRONOS_ZONE" --snapshot-names "$name" \
      --storage-location "$KRONOS_REGION" --labels app=kronos,reason=manual
    log "Snapshot $name"
    ;;
  list)
    "${GC[@]}" compute snapshots list --filter="sourceDisk~/$DATA_DISK\$" \
      --format='table(name,creationTimestamp,diskSizeGb,storageBytes.size(units_out=G),status)' --sort-by=~creationTimestamp
    ;;
  restore)
    snapshot="${2:?usage: backup.sh restore <snapshot>}"
    restored="$KRONOS_PREFIX-data-$(date -u +%Y%m%d-%H%M%S)"
    confirm_typed restore "Kronos stops (after the running benchmark), $DATA_DISK is detached and kept, and a new disk $restored from $snapshot takes its place."
    kronosctl drain
    kronosctl wait-idle "${KRONOS_DRAIN_TIMEOUT_MINUTES:-45}" || { kronosctl undrain; die "A benchmark is still running"; }
    # With this label nobody can start the VM with Wake Up while its disks are exchanged (decision 113).
    "${GC[@]}" compute instances add-labels "$VM" --zone "$KRONOS_ZONE" --labels "$MAINTENANCE_LABEL=restore" \
      || { kronosctl undrain; die "The VM cannot be marked; nothing was changed"; }
    trap 'warn "Not restored. Wake Up stays blocked until the VM has its disk again and you run: gcloud compute instances" \
      "remove-labels $VM --project $KRONOS_PROJECT --zone $KRONOS_ZONE --labels $MAINTENANCE_LABEL"' EXIT
    kronosctl stop
    "${GC[@]}" compute disks create "$restored" --zone "$KRONOS_ZONE" --source-snapshot "$snapshot" \
      --type pd-balanced --labels app=kronos
    "${GC[@]}" compute instances stop "$VM" --zone "$KRONOS_ZONE"
    "${GC[@]}" compute instances detach-disk "$VM" --zone "$KRONOS_ZONE" --disk "$DATA_DISK"
    "${GC[@]}" compute instances attach-disk "$VM" --zone "$KRONOS_ZONE" --disk "$restored" --device-name kronos-data
    "${GC[@]}" compute instances remove-labels "$VM" --zone "$KRONOS_ZONE" --labels "$MAINTENANCE_LABEL"
    trap - EXIT
    "${GC[@]}" compute disks add-resource-policies "$restored" --zone "$KRONOS_ZONE" --resource-policies "$SNAPSHOT_POLICY"
    "${GC[@]}" compute instances start "$VM" --zone "$KRONOS_ZONE"
    log "Restored. Set KRONOS_EXISTING_DATA_DISK=$restored in kronos.env. The old disk $DATA_DISK is kept."
    log "Raw evidence: unless the snapshot has exactly the setting of today, nothing is uploaded or removed until deploy.sh up has checked it"
    log "A run that was active when the snapshot was taken is completed by the worker's recovery at start, as after a crash"
    ;;
  *) die "usage: backup.sh snapshot [label]|list|restore <snapshot>" ;;
esac
