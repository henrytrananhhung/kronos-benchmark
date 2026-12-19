#!/usr/bin/env bash
# Step 2. Network and subnet, Cloud Router and Cloud NAT with a reserved address and static ports, firewall rules.
# The VM gets no public address: it leaves through NAT, and only the load balancer and IAP reach it. Safe to run again.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

ensure_or_reuse "Network" "${KRONOS_EXISTING_NETWORK:-}" \
  "${GC_NET[@]}" compute networks describe "$NETWORK" -- \
  "${GC_NET[@]}" compute networks create "$NETWORK" --subnet-mode custom

# Private Google Access stays off: every connection leaves through the NAT address, which participants can allow,
# including to Google-hosted targets such as *.run.app.
ensure_or_reuse "Subnet" "${KRONOS_EXISTING_SUBNET:-}" \
  "${GC_NET[@]}" compute networks subnets describe "$SUBNET" --region "$KRONOS_REGION" -- \
  "${GC_NET[@]}" compute networks subnets create "$SUBNET" --network "$NETWORK" --region "$KRONOS_REGION" \
  --range "$KRONOS_SUBNET_RANGE" --no-enable-private-ip-google-access

if [[ -n "${KRONOS_EXISTING_ROUTER:-}" ]]; then
  exists "${GC_NET[@]}" compute routers describe "$ROUTER" --region "$KRONOS_REGION" \
    || die "Router $ROUTER is named as existing but was not found"
  log "Cloud Router and NAT: reusing $ROUTER. Check its NAT: static allocation, at least $KRONOS_NAT_PORTS_PER_VM ports per VM"
  "${GC_NET[@]}" compute routers nats list --router "$ROUTER" --region "$KRONOS_REGION" \
    --format="table(name,enableDynamicPortAllocation,minPortsPerVm,natIps.list())"
else
  ensure_or_reuse "NAT address" "" \
    "${GC[@]}" compute addresses describe "$NAT_IP" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute addresses create "$NAT_IP" --region "$KRONOS_REGION" \
    --description "Kronos egress: participants may allow this address"
  ensure_or_reuse "Cloud Router" "" \
    "${GC[@]}" compute routers describe "$ROUTER" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute routers create "$ROUTER" --network "$NETWORK" --region "$KRONOS_REGION"
  # Static ports: dynamic allocation grows too slowly for 1,000 connections opened at once.
  ensure_or_reuse "Cloud NAT" "" \
    "${GC[@]}" compute routers nats describe "$NAT" --router "$ROUTER" --region "$KRONOS_REGION" -- \
    "${GC[@]}" compute routers nats create "$NAT" --router "$ROUTER" --region "$KRONOS_REGION" \
    --nat-custom-subnet-ip-ranges "$SUBNET" --nat-external-ip-pool "$NAT_IP" \
    --no-enable-dynamic-port-allocation --min-ports-per-vm "$KRONOS_NAT_PORTS_PER_VM" \
    --no-enable-endpoint-independent-mapping --enable-logging --log-filter ERRORS_ONLY
fi

firewall_rules=(
  "$FW_HEALTH|--direction INGRESS --action ALLOW --rules tcp:$PORTAL_PORT --source-ranges $LB_RANGES --target-tags $TAG_VM --priority 1000|Load balancer and health checks to the portal"
  "$FW_SSH|--direction INGRESS --action ALLOW --rules tcp:22 --source-ranges $IAP_RANGE --target-tags $TAG_VM --priority 1000|Administrator SSH through IAP only"
  "$FW_EGRESS|--direction EGRESS --action DENY --rules all --destination-ranges $PRIVATE_RANGES --target-tags $TAG_VM --priority 900|No benchmark traffic into private networks"
)
for entry in "${firewall_rules[@]}"; do
  IFS='|' read -r name flags description <<<"$entry"
  if [[ "${KRONOS_MANAGE_FIREWALL:-true}" != "true" ]]; then
    printf 'Firewall rule for the network team (%s):\n  gcloud compute firewall-rules create %s --project %s --network %s %s\n' \
      "$description" "$name" "$NETWORK_PROJECT" "$NETWORK" "$flags"
    continue
  fi
  # shellcheck disable=SC2086
  ensure_or_reuse "Firewall rule $name" "" \
    "${GC_NET[@]}" compute firewall-rules describe "$name" -- \
    "${GC_NET[@]}" compute firewall-rules create "$name" --network "$NETWORK" --description "$description" $flags
done

log "Network done. NAT address (for participants' allowlists): $("${GC[@]}" compute addresses describe "$NAT_IP" --region "$KRONOS_REGION" --format='value(address)' 2>/dev/null || echo 'see the reused router')"
log "Next: provision/vm.sh"
