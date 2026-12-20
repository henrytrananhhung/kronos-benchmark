#!/usr/bin/env bash
# The whole Kronos platform, on demand, with one command each. Safe to run again; recreates nothing, rebuilds nothing.
# On Windows, platform.cmd next to this file runs it in Git Bash. Commands: see usage below.
# Disks, configuration, reports, keys, network, IAM, certificate, load balancer and kept test data are never touched.
source "$(dirname "$0")/../config/common.sh"

# How the user runs this from the repository root: platform.cmd sets its own name, so that hints work in their shell.
ME="${KRONOS_COMMAND_NAME:-infra/gcp/operations/platform.sh}"

usage() {
  cat <<EOF
Kronos on Google Cloud. From the repository root:  $ME <command>
Each command is safe to repeat.

Daily:
  reactivate   start the VM and Kronos, check the data disk, portal and worker,
               then allow benchmarks again and print the portal address
  deactivate   pause new benchmarks and cleanups, wait until none runs (never
               interrupts one), stop Kronos and the VM; data and settings stay
  status       ACTIVE, INACTIVE or DEGRADED, with the VM, portal, worker, load
               balancer, Cloud Run scaling, benchmarks and kept test data

Maintenance:
  logs [n] [service]   the last n lines (default 200) of the containers' logs
  ssh                  a shell on the VM through IAP
  drain | undrain      pause or allow new benchmarks and cleanups; nothing stops
  refresh              apply the current startup script and kronosctl (after provision/vm.sh)
  boot-log             the startup script's output from the serial console
  help                 this list

Settings: infra/gcp/config/kronos.env. Details: infra/gcp/README.md.
EOF
}

case "${1:-}" in
  help | -h | --help) usage; exit 0 ;;
  deactivate | reactivate | status | logs | ssh | drain | undrain | refresh | boot-log) ;;
  *)
    [[ -z "${1:-}" ]] || printf 'ERROR: unknown command: %s\n\n' "$1" >&2
    usage >&2
    exit 2
    ;;
esac

load_config
require_tools gcloud
require_login

# The previous minimum instances of a Cloud Run service, kept on the service itself while deactivated.
SAVED_LABEL=kronos-saved-min-instances

# A failed deactivate or reactivate says at which step it stopped. Every step is safe to run again.
OPERATION=""
STEP=""
step() { STEP="$*"; log "$*"; }
report_failure() {
  local code=$?
  [[ -n "$OPERATION" && $code -ne 0 ]] || return 0
  printf '\nResult: %s did NOT complete (exit %s), at step: %s\n' "$OPERATION" "$code" "$STEP" >&2
  printf 'See the current state: %s status   Running %s %s again is safe.\n' "$ME" "$ME" "$OPERATION" >&2
}
trap report_failure EXIT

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

# Prints each service; counts them in RUN_TOTAL and the deactivated ones in RUN_DEACTIVATED.
cloud_run_status() {
  local region name saved
  RUN_TOTAL=0 RUN_DEACTIVATED=0
  while read -r region name; do
    RUN_TOTAL=$((RUN_TOTAL + 1))
    saved="$(saved_min "$region" "$name" 2>/dev/null || echo '?')"
    [[ -z "$saved" ]] || RUN_DEACTIVATED=$((RUN_DEACTIVATED + 1))
    echo "Cloud Run $name ($region): minimum instances $(min_instances "$region" "$name" 2>/dev/null || echo '?')${saved:+, deactivated (restores $saved)}"
  done < <(cloud_run_services)
}

drained() { kronosctl drained >/dev/null 2>&1; }

lb_healthy() {
  "${GC[@]}" compute backend-services get-health "$BACKEND" --global \
    --format='value(status.healthStatus[].healthState)' 2>/dev/null | grep -q HEALTHY
}

deactivate() {
  OPERATION=deactivate
  step "Checking $VM"
  [[ "$(vm_state)" != STOPPING ]] || wait_vm_state TERMINATED
  local state
  state="$(vm_state)"
  if [[ "$state" == RUNNING ]]; then
    local was_drained=false
    drained && was_drained=true
    step "Pausing new benchmarks and cleanups"
    kronosctl drain
    step "Waiting until no benchmark and no cleanup runs (at most ${KRONOS_DRAIN_TIMEOUT_MINUTES:-45} minutes)"
    if ! kronosctl wait-idle "${KRONOS_DRAIN_TIMEOUT_MINUTES:-45}"; then
      [[ "$was_drained" == true ]] || kronosctl undrain
      die "Not deactivated: the platform did not become idle. Nothing was stopped; benchmarks are accepted as before"
    fi
    # They are on the data disk and go on after the next reactivate, so nothing waits for them.
    local collections
    collections="$(kronosctl open-collections 2>/dev/null | tr -dc '0-9' || true)"
    [[ "${collections:-0}" == 0 ]] \
      || log "Infrastructure measurements of $collections run(s) are not finished; they go on after the next reactivate"
    # The drain stays on the data disk until reactivate has seen Kronos healthy again.
    step "Stopping the Kronos containers"
    kronosctl stop || die "Stopping the containers failed; the VM keeps running and stays drained. Run deactivate again"
    step "Stopping $VM"
    "${GC[@]}" compute instances stop "$VM" --zone "$KRONOS_ZONE" \
      || die "Stopping the VM failed; Kronos is stopped and drained on a running VM. Run deactivate again"
  elif [[ "$state" == TERMINATED ]]; then
    log "$VM is already stopped"
  else
    die "The VM is $state; deactivate handles RUNNING and TERMINATED only. Wait a minute"
  fi
  step "Scaling Kronos-owned Cloud Run services to zero (${KRONOS_CLOUD_RUN_SERVICES:-none configured})"
  cloud_run_to_zero

  step "Verifying"
  local problems=0 region name
  [[ "$(vm_state)" == TERMINATED ]] || { warn "The VM is $(vm_state)"; problems=1; }
  while read -r region name; do
    [[ "$(min_instances "$region" "$name")" =~ ^0?$ ]] || { warn "Cloud Run $name keeps minimum instances"; problems=1; }
  done < <(cloud_run_services)
  ((problems == 0)) || die "Deactivation incomplete"
  echo "Result: INACTIVE. Data, settings and reports are kept; $ME reactivate brings Kronos back."
  echo "Still billed while inactive: load balancer forwarding rule, NAT and load balancer addresses, disks, snapshots, images."
}

reactivate() {
  OPERATION=reactivate
  step "Restoring Kronos-owned Cloud Run scaling (${KRONOS_CLOUD_RUN_SERVICES:-none configured})"
  cloud_run_restore
  step "Starting $VM"
  [[ "$(vm_state)" != STOPPING ]] || wait_vm_state TERMINATED
  if [[ "$(vm_state)" != RUNNING ]]; then
    "${GC[@]}" compute instances start "$VM" --zone "$KRONOS_ZONE"
  else
    log "$VM is already running"
  fi
  wait_vm_state RUNNING

  # Starting kronos.service again is harmless when the boot already started it; it returns once the stack is up.
  step "Starting Kronos: data disk, firewall, containers"
  local started=false
  for _ in $(seq 1 30); do
    if on_vm "sudo systemctl start kronos.service" >/dev/null 2>&1; then started=true; break; fi
    sleep 10
  done
  [[ "$started" == true ]] || die "Kronos did not start; benchmarks stay paused. See: $ME boot-log, $ME logs"

  step "Checking data disk, portal and worker"
  local healthy=false
  for _ in $(seq 1 20); do
    if kronosctl preflight >/dev/null 2>&1 && kronosctl healthy >/dev/null 2>&1; then healthy=true; break; fi
    sleep 6
  done
  [[ "$healthy" == true ]] || die "Kronos is not healthy; benchmarks stay paused. See: $ME logs"
  step "Allowing benchmarks and cleanups again"
  kronosctl undrain

  step "Waiting for the load balancer to see the portal"
  for _ in $(seq 1 18); do
    if lb_healthy; then
      echo "Result: ACTIVE"
      echo "Portal: https://$(domain)"
      return 0
    fi
    sleep 10
  done
  die "Kronos is healthy on the VM, but the load balancer does not see it yet"
}

status() {
  local state overall ok=true
  state="$(vm_state)"
  echo "VM $VM: $state"
  cloud_run_status
  if [[ "$state" == TERMINATED ]]; then
    echo "Benchmarks and kept test data: on the data disk, shown once reactivated"
    if ((RUN_DEACTIVATED < RUN_TOTAL)); then
      overall="DEGRADED (the VM is stopped, but not every Cloud Run service is scaled to zero: run $ME deactivate)"
    else
      overall=INACTIVE
    fi
  elif [[ "$state" != RUNNING ]]; then
    overall="CHANGING (the VM is $state; ask again in a minute)"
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
      overall="DEGRADED (see above; $ME logs shows the containers' logs)"
    elif drained; then
      overall="DEGRADED (running, but new benchmarks and cleanups are paused: run $ME reactivate)"
    elif ((RUN_DEACTIVATED > 0)); then
      overall="DEGRADED (a Cloud Run service is still scaled to zero: run $ME reactivate)"
    else
      overall=ACTIVE
    fi
  fi
  echo "Overall: $overall"
  echo "Portal: https://$(domain)"
}

case "$1" in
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
esac
