#!/usr/bin/env bash
# Step 1. Project (optional), APIs, Artifact Registry repository, the platform service account and its roles, and
# administrator access for SSH. Safe to run again. Usage: foundation.sh [--create-project]
source "$(dirname "$0")/../config/common.sh"
load_config
require_tools gcloud

if [[ "${1:-}" == "--create-project" ]]; then
  : "${KRONOS_ORGANIZATION:?Set KRONOS_ORGANIZATION}" "${KRONOS_BILLING_ACCOUNT:?Set KRONOS_BILLING_ACCOUNT}"
  if gcloud projects describe "$KRONOS_PROJECT" >/dev/null 2>&1; then
    log "Project $KRONOS_PROJECT: already there"
  else
    confirm_typed "$KRONOS_PROJECT" "Create project $KRONOS_PROJECT in organization $KRONOS_ORGANIZATION and charge it to billing account $KRONOS_BILLING_ACCOUNT?"
    gcloud projects create "$KRONOS_PROJECT" --organization "$KRONOS_ORGANIZATION" --name "Kronos Benchmark"
  fi
  if [[ "$(gcloud billing projects describe "$KRONOS_PROJECT" --format='value(billingEnabled)')" != "True" ]]; then
    gcloud billing projects link "$KRONOS_PROJECT" --billing-account "$KRONOS_BILLING_ACCOUNT"
  fi
fi

log "APIs"
"${GC[@]}" services enable compute.googleapis.com iap.googleapis.com artifactregistry.googleapis.com \
  oslogin.googleapis.com iam.googleapis.com cloudresourcemanager.googleapis.com \
  monitoring.googleapis.com run.googleapis.com sqladmin.googleapis.com redis.googleapis.com

ensure_or_reuse "Artifact Registry repository" "${KRONOS_EXISTING_REPOSITORY:-}" \
  gcloud --project "$REPO_PROJECT" artifacts repositories describe "$REPO_NAME" --location "$REPO_LOCATION" -- \
  "${GC[@]}" artifacts repositories create "$REPO_NAME" --location "$REPO_LOCATION" --repository-format docker \
  --description "Kronos portal and worker images"

ensure_or_reuse "Service account" "${KRONOS_EXISTING_SERVICE_ACCOUNT:-}" \
  "${GC[@]}" iam service-accounts describe "$SA_EMAIL" -- \
  "${GC[@]}" iam service-accounts create "${SA_EMAIL%%@*}" --display-name "Kronos platform (VM; no keys)"

if [[ -z "${KRONOS_EXISTING_SERVICE_ACCOUNT:-}" ]]; then
  # The account never gets keys. Participants give it read access in their own projects, see monitoring/.
  log "Service account role: read images"
  gcloud --project "$REPO_PROJECT" --quiet artifacts repositories add-iam-policy-binding "$REPO_NAME" \
    --location "$REPO_LOCATION" --member "serviceAccount:$SA_EMAIL" --role roles/artifactregistry.reader \
    --format=none
  log "Service account role: read the measurements of the Kronos VM"
  "${GC[@]}" projects add-iam-policy-binding "$KRONOS_PROJECT" --member "serviceAccount:$SA_EMAIL" \
    --role roles/monitoring.viewer --condition=None --format=none
else
  warn "Reused service account: make sure it can read $REGISTRY, has roles/monitoring.viewer in $KRONOS_PROJECT and has no keys"
fi

IFS=, read -r -a admins <<<"${KRONOS_ADMINS:-}"
for admin in "${admins[@]}"; do
  admin="$(tr -d ' ' <<<"$admin")"
  [[ -n "$admin" ]] || continue
  # SSH through IAP with OS Login, as root through sudo. Portal access (IAP web) is granted by load-balancer.sh.
  log "Administrator $admin: SSH through IAP"
  for role in roles/iap.tunnelResourceAccessor roles/compute.osAdminLogin; do
    "${GC[@]}" projects add-iam-policy-binding "$KRONOS_PROJECT" --member "user:$admin" --role "$role" \
      --condition=None --format=none
  done
  "${GC[@]}" iam service-accounts add-iam-policy-binding "$SA_EMAIL" --member "user:$admin" \
    --role roles/iam.serviceAccountUser --format=none
done

log "Foundation done. Next: provision/network.sh"
