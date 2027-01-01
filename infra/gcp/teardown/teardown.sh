#!/usr/bin/env bash
# Removes the Kronos deployment in reverse order. Never removes a resource named in a KRONOS_EXISTING_* setting, and
# never the project. Refuses while a benchmark has kept its test data at a participant (it could then never be cleaned
# up). The data disk and all snapshots are kept, unless --delete-data, which takes a final snapshot first. The bucket with raw
# evidence is always kept: with KRONOS_EVIDENCE=move no snapshot holds those files.
#   teardown.sh [--delete-data]
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

delete_data=false
[[ "${1:-}" == "--delete-data" ]] && delete_data=true

# remove <what> <describe command...> -- <delete command...>: only when it exists.
remove() {
  local what="$1"
  shift
  local describe=()
  while [[ "$1" != "--" ]]; do describe+=("$1"); shift; done
  shift
  if exists "${describe[@]}"; then
    log "Removing $what"
    "$@"
  fi
}

confirm_typed "$KRONOS_PROJECT" "This removes the Kronos deployment from $KRONOS_PROJECT (data disk: $([[ $delete_data == true ]] && echo DELETED after a final snapshot || echo kept))."

if exists "${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE"; then
  [[ "$("${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" --format='value(status)')" == RUNNING ]] \
    || die "Start the VM first (operations/platform.sh reactivate), so that kept test data can be checked"
  kept="$(on_vm "sudo find /srv/kronos/data/state/open-batches -name '*.json' 2>/dev/null | wc -l")"
  [[ "${kept//[^0-9]/}" == 0 ]] \
    || die "Test data is still kept at participants' applications ($kept batches). Clean it up in the portal first"
  kronosctl drain
  kronosctl wait-idle "${KRONOS_DRAIN_TIMEOUT_MINUTES:-45}" || { kronosctl undrain; die "A benchmark is still running"; }
  kronosctl stop
fi

remove "launcher (the page with Wake Up)" "${GC[@]}" run services describe "$LAUNCHER" --region "$KRONOS_REGION" -- \
  "${GC[@]}" run services delete "$LAUNCHER" --region "$KRONOS_REGION"
remove "forwarding rule" "${GC[@]}" compute forwarding-rules describe "$FORWARDING_RULE" --global -- \
  "${GC[@]}" compute forwarding-rules delete "$FORWARDING_RULE" --global
remove "HTTPS proxy" "${GC[@]}" compute target-https-proxies describe "$HTTPS_PROXY" --global -- \
  "${GC[@]}" compute target-https-proxies delete "$HTTPS_PROXY" --global
remove "SSL policy" "${GC[@]}" compute ssl-policies describe "$SSL_POLICY" --global -- \
  "${GC[@]}" compute ssl-policies delete "$SSL_POLICY" --global
remove "certificate" "${GC[@]}" compute ssl-certificates describe "$CERT" --global -- \
  "${GC[@]}" compute ssl-certificates delete "$CERT" --global
remove "URL map" "${GC[@]}" compute url-maps describe "$URL_MAP" --global -- \
  "${GC[@]}" compute url-maps delete "$URL_MAP" --global
remove "backend service (with its IAP access)" "${GC[@]}" compute backend-services describe "$BACKEND" --global -- \
  "${GC[@]}" compute backend-services delete "$BACKEND" --global
remove "health check" "${GC[@]}" compute health-checks describe "$HEALTH_CHECK" --global -- \
  "${GC[@]}" compute health-checks delete "$HEALTH_CHECK" --global
remove "instance group" "${GC[@]}" compute instance-groups unmanaged describe "$INSTANCE_GROUP" --zone "$KRONOS_ZONE" -- \
  "${GC[@]}" compute instance-groups unmanaged delete "$INSTANCE_GROUP" --zone "$KRONOS_ZONE"
remove "load balancer address" "${GC[@]}" compute addresses describe "$LB_IP" --global -- \
  "${GC[@]}" compute addresses delete "$LB_IP" --global

if exists "${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE"; then
  log "Removing the VM (the data disk is not deleted with it)"
  "${GC[@]}" compute instances update "$VM" --zone "$KRONOS_ZONE" --no-deletion-protection
  "${GC[@]}" compute instances delete "$VM" --zone "$KRONOS_ZONE" --keep-disks data
fi

if [[ "$delete_data" == true && -z "${KRONOS_EXISTING_DATA_DISK:-}" ]]; then
  final="final-$(date -u +%Y%m%d-%H%M%S)"
  confirm_typed delete "Delete the data disk $DATA_DISK, after a final snapshot $final? All run results and keys are on it."
  "${GC[@]}" compute disks snapshot "$DATA_DISK" --zone "$KRONOS_ZONE" --snapshot-names "$final" \
    --storage-location "$KRONOS_REGION" --labels app=kronos,reason=final
  "${GC[@]}" compute disks delete "$DATA_DISK" --zone "$KRONOS_ZONE"
  remove "snapshot schedule" "${GC[@]}" compute resource-policies describe "$SNAPSHOT_POLICY" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute resource-policies delete "$SNAPSHOT_POLICY" --region "$KRONOS_REGION"
  log "Snapshots are kept (they cost a little); delete them by hand when no longer needed: operations/backup.sh list"
else
  log "Data disk $DATA_DISK and its daily snapshots are kept"
fi

if [[ -z "${KRONOS_EXISTING_ROUTER:-}" ]]; then
  remove "Cloud NAT" "${GC[@]}" compute routers nats describe "$NAT" --router "$ROUTER" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute routers nats delete "$NAT" --router "$ROUTER" --region "$KRONOS_REGION"
  remove "Cloud Router" "${GC[@]}" compute routers describe "$ROUTER" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute routers delete "$ROUTER" --region "$KRONOS_REGION"
  remove "NAT address" "${GC[@]}" compute addresses describe "$NAT_IP" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute addresses delete "$NAT_IP" --region "$KRONOS_REGION"
fi
if [[ "${KRONOS_MANAGE_FIREWALL:-true}" == true ]]; then
  for rule in "$FW_HEALTH" "$FW_SSH" "$FW_EGRESS"; do
    remove "firewall rule $rule" "${GC_NET[@]}" compute firewall-rules describe "$rule" -- \
      "${GC_NET[@]}" compute firewall-rules delete "$rule"
  done
fi
if [[ -z "${KRONOS_EXISTING_SUBNET:-}" ]]; then
  remove "subnet" "${GC_NET[@]}" compute networks subnets describe "$SUBNET" --region "$KRONOS_REGION" -- \
    "${GC_NET[@]}" compute networks subnets delete "$SUBNET" --region "$KRONOS_REGION"
fi
if [[ -z "${KRONOS_EXISTING_NETWORK:-}" ]]; then
  remove "network" "${GC_NET[@]}" compute networks describe "$NETWORK" -- \
    "${GC_NET[@]}" compute networks delete "$NETWORK"
fi
if [[ -z "${KRONOS_EXISTING_REPOSITORY:-}" ]]; then
  remove "image repository" "${GC[@]}" artifacts repositories describe "$REPO_NAME" --location "$REPO_LOCATION" -- \
    "${GC[@]}" artifacts repositories delete "$REPO_NAME" --location "$REPO_LOCATION"
fi
"${GC[@]}" projects remove-iam-policy-binding "$KRONOS_PROJECT" --member "serviceAccount:$LAUNCHER_SA" \
  --role "projects/$KRONOS_PROJECT/roles/$LAUNCHER_GROUP_ROLE" --condition=None --format=none 2>/dev/null \
  || log "Launcher's role $LAUNCHER_GROUP_ROLE: not granted"
remove "launcher's service account" "${GC[@]}" iam service-accounts describe "$LAUNCHER_SA" -- \
  "${GC[@]}" iam service-accounts delete "$LAUNCHER_SA"
if [[ -z "${KRONOS_EXISTING_SERVICE_ACCOUNT:-}" ]]; then
  "${GC[@]}" projects remove-iam-policy-binding "$KRONOS_PROJECT" --member "serviceAccount:$SA_EMAIL" \
    --role roles/monitoring.viewer --condition=None --format=none 2>/dev/null \
    || log "Service account role roles/monitoring.viewer: not granted"
  remove "service account" "${GC[@]}" iam service-accounts describe "$SA_EMAIL" -- \
    "${GC[@]}" iam service-accounts delete "$SA_EMAIL"
fi
if exists "${GC[@]}" storage buckets describe "gs://$EVIDENCE_BUCKET"; then
  warn "The bucket gs://$EVIDENCE_BUCKET with raw evidence is kept. Some of it may be nowhere else. Delete it by hand when no" \
    "snapshot and no report needs it any more"
fi
log "Teardown done. The project itself and administrator IAM bindings are unchanged"
log "Custom roles such as $LAUNCHER_ROLE stay. Nobody holds them any more, and Google blocks the name of a deleted role for weeks"
log "Participants may take back the read access in their projects: monitoring/participant-access.sh revoke <project>"
