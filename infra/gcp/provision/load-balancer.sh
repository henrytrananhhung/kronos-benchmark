#!/usr/bin/env bash
# Step 4. The only public entry: a global external Application Load Balancer on HTTPS 443 with a Google-managed
# certificate, TLS 1.2+, and Identity-Aware Proxy in front of the portal. No port 80, no public backend. Safe to run again.
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

ensure_or_reuse "Load balancer address" "" \
  "${GC[@]}" compute addresses describe "$LB_IP" --global -- \
  "${GC[@]}" compute addresses create "$LB_IP" --global --ip-version IPV4
DOMAIN="$(domain)"
log "Portal address: https://$DOMAIN"

ensure_or_reuse "Instance group" "" \
  "${GC[@]}" compute instance-groups unmanaged describe "$INSTANCE_GROUP" --zone "$KRONOS_ZONE" -- \
  "${GC[@]}" compute instance-groups unmanaged create "$INSTANCE_GROUP" --zone "$KRONOS_ZONE"
if ! "${GC[@]}" compute instance-groups unmanaged list-instances "$INSTANCE_GROUP" --zone "$KRONOS_ZONE" \
  --format='value(instance)' | grep -q "/$VM$\|^$VM$"; then
  "${GC[@]}" compute instance-groups unmanaged add-instances "$INSTANCE_GROUP" --zone "$KRONOS_ZONE" --instances "$VM"
fi
"${GC[@]}" compute instance-groups unmanaged set-named-ports "$INSTANCE_GROUP" --zone "$KRONOS_ZONE" \
  --named-ports "http:$PORTAL_PORT" --format=none

# The portal accepts the host name localhost besides its domain, so a new domain needs no change here.
ensure_or_reuse "Health check" "" \
  "${GC[@]}" compute health-checks describe "$HEALTH_CHECK" --global -- \
  "${GC[@]}" compute health-checks create http "$HEALTH_CHECK" --global --port "$PORTAL_PORT" \
  --request-path /actuator/health --host localhost --check-interval 10s --timeout 5s \
  --healthy-threshold 2 --unhealthy-threshold 3

# 300 s: an evidence download of a large run may take a while.
ensure_or_reuse "Backend service" "" \
  "${GC[@]}" compute backend-services describe "$BACKEND" --global -- \
  "${GC[@]}" compute backend-services create "$BACKEND" --global --load-balancing-scheme EXTERNAL_MANAGED \
  --protocol HTTP --port-name http --health-checks "$HEALTH_CHECK" --timeout 300s
if ! "${GC[@]}" compute backend-services describe "$BACKEND" --global --format='value(backends[].group)' \
  | grep -q "instanceGroups/$INSTANCE_GROUP"; then
  "${GC[@]}" compute backend-services add-backend "$BACKEND" --global --instance-group "$INSTANCE_GROUP" \
    --instance-group-zone "$KRONOS_ZONE" --balancing-mode UTILIZATION --max-utilization 0.8
fi

ensure_or_reuse "URL map" "" \
  "${GC[@]}" compute url-maps describe "$URL_MAP" --global -- \
  "${GC[@]}" compute url-maps create "$URL_MAP" --global --default-service "$BACKEND"
ensure_or_reuse "Managed certificate" "" \
  "${GC[@]}" compute ssl-certificates describe "$CERT" --global -- \
  "${GC[@]}" compute ssl-certificates create "$CERT" --global --domains "$DOMAIN"
ensure_or_reuse "SSL policy" "" \
  "${GC[@]}" compute ssl-policies describe "$SSL_POLICY" --global -- \
  "${GC[@]}" compute ssl-policies create "$SSL_POLICY" --global --profile MODERN --min-tls-version 1.2
ensure_or_reuse "HTTPS proxy" "" \
  "${GC[@]}" compute target-https-proxies describe "$HTTPS_PROXY" --global -- \
  "${GC[@]}" compute target-https-proxies create "$HTTPS_PROXY" --global --url-map "$URL_MAP" \
  --ssl-certificates "$CERT" --ssl-policy "$SSL_POLICY"
ensure_or_reuse "Forwarding rule (HTTPS 443)" "" \
  "${GC[@]}" compute forwarding-rules describe "$FORWARDING_RULE" --global -- \
  "${GC[@]}" compute forwarding-rules create "$FORWARDING_RULE" --global --load-balancing-scheme EXTERNAL_MANAGED \
  --address "$LB_IP" --target-https-proxy "$HTTPS_PROXY" --ports 443

# Google-managed OAuth client: accounts of this organization only. External accounts need a custom client (README).
log "IAP on the backend service"
"${GC[@]}" iap web enable --resource-type backend-services --service "$BACKEND" --format=none
IFS=, read -r -a admins <<<"${KRONOS_ADMINS:-}"
for admin in "${admins[@]}"; do
  admin="$(tr -d ' ' <<<"$admin")"
  [[ -n "$admin" ]] || continue
  log "IAP web access: $admin"
  "${GC[@]}" iap web add-iam-policy-binding --resource-type backend-services --service "$BACKEND" \
    --member "user:$admin" --role roles/iap.httpsResourceAccessor --condition=None --format=none
done

log "Certificate status (ACTIVE after DNS and up to 60 minutes): $("${GC[@]}" compute ssl-certificates describe "$CERT" --global --format='value(managed.status)')"
log "IAP audience: /projects/$(project_number)/global/backendServices/$("${GC[@]}" compute backend-services describe "$BACKEND" --global --format='value(id)')"
log "Next: deploy/deploy.sh up"
