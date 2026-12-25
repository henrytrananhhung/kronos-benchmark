#!/usr/bin/env bash
# The page with Wake Up, step 1 of 2 (decision 113): its service account, which has no keys, and what that account may do:
# read and start the Kronos VM, see whether the load balancer reaches the portal, and read who has access to the portal.
# Each on that one resource. It cannot stop the VM. Safe to run again. Step 2: deploy/deploy.sh launcher
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

permissions=compute.instances.get,compute.instances.start,compute.backendServices.get,iap.webServices.getIamPolicy
member="serviceAccount:$LAUNCHER_SA"
role="projects/$KRONOS_PROJECT/roles/$LAUNCHER_ROLE"

ensure_or_reuse "Launcher's service account" "" \
  "${GC[@]}" iam service-accounts describe "$LAUNCHER_SA" -- \
  "${GC[@]}" iam service-accounts create "${LAUNCHER_SA%%@*}" --display-name "Kronos launcher (Cloud Run; no keys)"
ensure_or_reuse "Launcher's role" "" \
  gcloud --quiet iam roles describe "$LAUNCHER_ROLE" --project "$KRONOS_PROJECT" -- \
  gcloud --quiet iam roles create "$LAUNCHER_ROLE" --project "$KRONOS_PROJECT" --title "Kronos launcher" --stage GA \
  --permissions "$permissions" --format=none

log "On the VM: read its state and start it"
"${GC[@]}" compute instances add-iam-policy-binding "$VM" --zone "$KRONOS_ZONE" --member "$member" --role "$role" \
  --condition=None --format=none
log "On the portal's backend service: see whether the portal answers"
"${GC[@]}" compute backend-services add-iam-policy-binding "$BACKEND" --global --member "$member" --role "$role" \
  --format=none
log "On the portal's IAP policy: read who has access"
"${GC[@]}" iap web add-iam-policy-binding --resource-type backend-services --service "$BACKEND" --member "$member" \
  --role "$role" --condition=None --format=none

[[ "$REPO_PROJECT" == "$KRONOS_PROJECT" ]] \
  || warn "The images are in another project. Give Google's Cloud Run account roles/artifactregistry.reader on $REGISTRY:" \
    "service-$(project_number)@serverless-robot-prod.iam.gserviceaccount.com"
log "Next: deploy/deploy.sh launcher"
