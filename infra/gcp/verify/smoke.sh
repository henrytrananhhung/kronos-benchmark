#!/usr/bin/env bash
# Checks report the result of [[ ]] tests through $? on purpose.
# shellcheck disable=SC2319
# Checks a deployment. Changes nothing.
#   smoke.sh outside   from this computer: no public VM address, only HTTPS 443 behind IAP, certificate, backend health
#   smoke.sh inside    on the VM: kronosctl check (metadata and private ranges blocked, tokens refused, NAT, files)
#   smoke.sh           both
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud curl

failed=0
result() { if [[ "$1" == 0 ]]; then echo "PASS $2"; else echo "FAIL $2"; failed=1; fi; }

outside() {
  set +e
  local domain_name code
  domain_name="$(domain)"
  echo "Portal: https://$domain_name"

  [[ -z "$("${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" \
    --format='value(networkInterfaces[0].accessConfigs[0].natIP)')" ]]
  result $? "VM has no public address"

  local rules open
  if rules="$("${GC_NET[@]}" compute firewall-rules list --filter="direction=INGRESS" \
    --format='csv[no-heading,separator=" "](name,network.basename(),disabled,sourceRanges.list(separator=";"),targetTags.list(separator=";"))')"; then
    open="$(awk -v net="$NETWORK" -v tag="$TAG_VM" \
      '$2 == net && $3 != "True" && $4 ~ /0\.0\.0\.0\/0/ && ($5 == "" || $5 ~ tag) { print $1 }' <<<"$rules")"
    [[ -z "$open" ]]
    result $? "no ingress rule opens the VM to the internet ${open:+(found: $open)}"
  else
    result 1 "firewall rules could not be read"
  fi

  [[ "$("${GC[@]}" compute ssl-certificates describe "$CERT" --global --format='value(managed.status)')" == ACTIVE ]]
  result $? "managed certificate ACTIVE"

  "${GC[@]}" compute backend-services get-health "$BACKEND" --global --format='value(status.healthStatus[].healthState)' \
    | grep -q HEALTHY
  result $? "load balancer sees the portal as healthy"

  [[ "$("${GC[@]}" iap web get-iam-policy --resource-type backend-services --service "$BACKEND" --format=json \
    | grep -c allUsers)" == 0 ]]
  result $? "IAP grants no access to allUsers"

  code="$(curl -sS -o /dev/null -w '%{http_code} %{redirect_url}' "https://$domain_name/")"
  [[ "$code" == 302* && "$code" == *accounts.google.com* ]]
  result $? "a browser without sign-in is sent to Google sign-in ($code)"

  code="$(curl -sS -o /dev/null -w '%{http_code}' -H 'X-Requested-With: XMLHttpRequest' "https://$domain_name/api/me")"
  [[ "$code" == 401 ]]
  result $? "the API without sign-in answers 401 ($code)"

  ! curl -sS -o /dev/null -m 8 "http://$domain_name/" 2>/dev/null
  result $? "no plain HTTP on port 80"

  ! curl -sS -o /dev/null -m 8 --tlsv1.1 --tls-max 1.1 "https://$domain_name/" 2>/dev/null
  result $? "TLS 1.1 refused"

  # The page with Wake Up, where it is deployed. It answers also while the VM is off.
  if exists "${GC[@]}" run services describe "$LAUNCHER" --region "$KRONOS_REGION"; then
    local launcher members
    launcher="$("${GC[@]}" run services describe "$LAUNCHER" --region "$KRONOS_REGION" --format='value(status.url)')"
    echo "Wake Up: $launcher"

    code="$(curl -sS -o /dev/null -w '%{http_code} %{redirect_url}' "$launcher/")"
    [[ "$code" == 302* && "$code" == *accounts.google.com* ]]
    result $? "Wake Up: a browser without sign-in is sent to Google sign-in ($code)"

    # A start would answer 303.
    code="$(curl -sS -o /dev/null -w '%{http_code}' -H 'Sec-Fetch-Site: same-origin' --data '' "$launcher/start")"
    [[ "$code" =~ ^(302|401|403)$ ]]
    result $? "Wake Up: nobody starts Kronos without sign-in ($code)"

    members="$("${GC[@]}" run services get-iam-policy "$LAUNCHER" --region "$KRONOS_REGION" \
      --flatten='bindings[].members' --format='value(bindings.members)' | tr -d '\r')"
    [[ "$members" == "serviceAccount:service-$(project_number)@gcp-sa-iap.iam.gserviceaccount.com" ]]
    result $? "Wake Up: only IAP may call it"

    ! "${GC[@]}" run services describe "$LAUNCHER" --region "$KRONOS_REGION" --format=json | grep -q KRONOS_GOOGLE_STAND_IN
    result $? "Wake Up: asks the real Google"
  fi
}

inside() {
  kronosctl check || failed=1
}

case "${1:-all}" in
  outside) outside ;;
  inside) inside ;;
  all) outside; inside ;;
  *) die "usage: smoke.sh [outside|inside|all]" ;;
esac
exit "$failed"
