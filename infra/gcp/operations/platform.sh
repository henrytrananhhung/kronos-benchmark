#!/usr/bin/env bash
# The whole Kronos platform, on demand, with one command each. Safe to run again; recreates nothing, rebuilds nothing.
#   deactivate   pause new benchmarks and cleanups, wait until none runs (never interrupts one; aborts and allows them
#                again when the platform does not become idle), stop Kronos and the VM, scale the Kronos-owned Cloud Run
#                services in KRONOS_CLOUD_RUN_SERVICES to zero (their scaling is kept), verify
#   reactivate   restore that scaling, start the VM and Kronos, verify the data disk, portal and worker, then allow
#                benchmarks again and print the portal address
#   status       VM, portal and worker health, Cloud Run scaling, active benchmark, kept test data, availability
#   logs [n] [service]   the last n lines of the containers' logs
#   ssh          a shell on the VM through IAP
#   drain | undrain      pause or allow new benchmarks and cleanups, without stopping anything
#   refresh      apply the current startup script and kronosctl without a reboot (after provision/vm.sh)
#   boot-log     the startup script's output from the serial console
# Disks, configuration, reports, keys, network, IAM, certificate, load balancer and kept test data are never touched.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

# The previous minimum instances of a Cloud Run service, kept on the service itself while deactivated.
SAVED_LABEL=kronos-saved-min-instances

vm_state() { "${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" --format='value(status)'; }

wait_vm_state() {
  local wanted="$1" state
  for _ in $(seq 1 40); do
    state="$(vm_state)"
    [[ "$state" == "$wanted" ]] && return 0
    sleep 6
  done
  die "The VM is $state, not $wanted, after 4 minutes"
}

# KRONOS_CLOUD_RUN_SERVICES: "name" or "region/name", space-separated, services in KRONOS_PROJECT that Kronos owns.
# Empty by default: nothing else is ever scaled.
cloud_run_services() {
  local entry
  for entry in ${KRONOS_CLOUD_RUN_SERVICES:-}; do
    if [[ "$entry" == */* ]]; then
      printf '%s %s\n' "${entry%%/*}" "${entry#*/}"
    else
      printf '%s %s\n' "$KRONOS_REGION" "$entry"
    fi
  done
}

run_value() {
  "${GC[@]}" run services describe "$2" --region "$1" --format="value($3)"
}
min_instances() { run_value "$1" "$2" 'spec.template.metadata.annotations."autoscaling.knative.dev/minScale"'; }
saved_min() { run_value "$1" "$2" "metadata.labels.$SAVED_LABEL"; }

cloud_run_to_zero() {
  local region name current
  while read -r region name; do
    if [[ -n "$(saved_min "$region" "$name")" ]]; then
      log "Cloud Run $name: already scaled to zero"
      continue
    fi
    current="$(min_instances "$region" "$name")"
    log "Cloud Run $name: minimum instances ${current:-0} -> 0 (kept as label $SAVED_LABEL)"
    "${GC[@]}" run services update "$name" --region "$region" --min-instances 0 \
      --update-labels "$SAVED_LABEL=${current:-0}" --format=none
  done < <(cloud_run_services)
}

cloud_run_restore() {
  local region name saved
  while read -r region name; do
    saved="$(saved_min "$region" "$name")"
    if [[ -z "$saved" ]]; then
      log "Cloud Run $name: active, nothing to restore"
      continue
    fi
    log "Cloud Run $name: minimum instances 0 -> $saved"
    "${GC[@]}" run services update "$name" --region "$region" --min-instances "$saved" \
      --remove-labels "$SAVED_LABEL" --format=none
  done < <(cloud_run_services)
}

cloud_run_status() {
  local region name saved
  while read -r region name; do
    saved="$(saved_min "$region" "$name" 2>/dev/null || echo '?')"
    echo "Cloud Run $name ($region): minimum instances $(min_instances "$region" "$name" 2>/dev/null || echo '?')${saved:+, deactivated (restores $saved)}"
  done < <(cloud_run_services)
}

drained() { kronosctl drained >/dev/null 2>&1; }

lb_healthy() {
  "${GC[@]}" compute backend-services get-health "$BACKEND" --global \
    --format='value(status.healthStatus[].healthState)' 2>/dev/null | grep -q HEALTHY
}

deactivate() {
  [[ "$(vm_state)" != STOPPING ]] || wait_vm_state TERMINATED
  local state
  state="$(vm_state)"
  if [[ "$state" == RUNNING ]]; then
    local was_drained=false
    drained && was_drained=true
    kronosctl drain
    log "Waiting until no benchmark and no cleanup runs (at most ${KRONOS_DRAIN_TIMEOUT_MINUTES:-45} minutes)"
    if ! kronosctl wait-idle "${KRONOS_DRAIN_TIMEOUT_MINUTES:-45}"; then
      [[ "$was_drained" == true ]] || kronosctl undrain
      die "Not deactivated: the platform did not become idle. Nothing was stopped; benchmarks are accepted as before"
    fi
    # The drain stays on the data disk until reactivate has seen Kronos healthy again.
    kronosctl stop || die "Stopping the containers failed; the VM keeps running and stays drained. Run deactivate again"
    log "Stopping $VM"
    "${GC[@]}" compute instances stop "$VM" --zone "$KRONOS_ZONE" \
      || die "Stopping the VM failed; Kronos is stopped and drained on a running VM. Run deactivate again"
  elif [[ "$state" == TERMINATED ]]; then
    log "$VM is already stopped"
  else
    die "The VM is $state; deactivate handles RUNNING and TERMINATED only"
  fi
  cloud_run_to_zero

  local problems=0 region name
  [[ "$(vm_state)" == TERMINATED ]] || { warn "The VM is $(vm_state)"; problems=1; }
  while read -r region name; do
    [[ "$(min_instances "$region" "$name")" =~ ^0?$ ]] || { warn "Cloud Run $name keeps minimum instances"; problems=1; }
  done < <(cloud_run_services)
  ((problems == 0)) || die "Deactivation incomplete; run deactivate again"
  log "Deactivated. Still billed: load balancer forwarding rule, NAT and load balancer addresses, disks, snapshots, images"
}

reactivate() {
  cloud_run_restore
  [[ "$(vm_state)" != STOPPING ]] || wait_vm_state TERMINATED
  if [[ "$(vm_state)" != RUNNING ]]; then
    log "Starting $VM"
    "${GC[@]}" compute instances start "$VM" --zone "$KRONOS_ZONE"
  fi
  wait_vm_state RUNNING

  # Starting kronos.service again is harmless when the boot already started it; it returns once the stack is up.
  log "Starting Kronos: data disk, firewall, containers"
  local started=false
  for _ in $(seq 1 30); do
    if on_vm "sudo systemctl start kronos.service" >/dev/null 2>&1; then started=true; break; fi
    sleep 10
  done
  [[ "$started" == true ]] || die "Kronos did not start; benchmarks stay paused. See: platform.sh boot-log, platform.sh logs"

  log "Checking data disk, portal and worker"
  local healthy=false
  for _ in $(seq 1 20); do
    if kronosctl preflight >/dev/null 2>&1 && kronosctl healthy >/dev/null 2>&1; then healthy=true; break; fi
    sleep 6
  done
  [[ "$healthy" == true ]] || die "Kronos is not healthy; benchmarks stay paused. See: platform.sh status, platform.sh logs"
  kronosctl undrain

  log "Waiting for the load balancer to see the portal"
  for _ in $(seq 1 18); do
    if lb_healthy; then
      log "Kronos is available: https://$(domain)"
      return 0
    fi
    sleep 10
  done
  die "Kronos is healthy on the VM, but the load balancer does not see it yet; see: platform.sh status"
}

status() {
  local state overall ok=true
  state="$(vm_state)"
  echo "VM $VM: $state"
  cloud_run_status
  if [[ "$state" == TERMINATED ]]; then
    echo "Benchmarks and kept test data: on the data disk, shown once reactivated"
    overall=DEACTIVATED
  elif [[ "$state" != RUNNING ]]; then
    overall="CHANGING ($state)"
  else
    kronosctl status || ok=false
    if [[ "$ok" == true ]] && kronosctl healthy >/dev/null 2>&1; then
      echo "Portal and worker: healthy"
    else
      echo "Portal and worker: NOT healthy"
      ok=false
    fi
    if lb_healthy; then echo "Load balancer: portal healthy"; else echo "Load balancer: portal NOT healthy"; ok=false; fi
    if [[ "$ok" != true ]]; then
      overall=DEGRADED
    elif drained; then
      overall="PAUSED (new benchmarks and cleanups are not accepted)"
    else
      overall=AVAILABLE
    fi
  fi
  echo "Overall: $overall"
  echo "Portal: https://$(domain)"
}

case "${1:-}" in
  deactivate) deactivate ;;
  reactivate) reactivate ;;
  status) status ;;
  logs) kronosctl logs "${2:-200}" "${3:-}" ;;
  ssh) "${GC[@]}" compute ssh "$VM" --zone "$KRONOS_ZONE" --tunnel-through-iap ;;
  drain) kronosctl drain ;;
  undrain) kronosctl undrain ;;
  refresh) on_vm "sudo google_metadata_script_runner startup" ;;
  boot-log)
    "${GC[@]}" compute instances get-serial-port-output "$VM" --zone "$KRONOS_ZONE" | grep -E "kronos-startup|startup-script" | tail -60
    ;;
  *) die "usage: platform.sh deactivate|reactivate|status|logs [n] [service]|ssh|drain|undrain|refresh|boot-log" ;;
esac
