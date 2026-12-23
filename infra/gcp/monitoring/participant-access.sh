#!/usr/bin/env bash
# Prints the commands that let Kronos read the infrastructure measurements of a participant's project, or that take it
# back. It changes nothing: the owner of that project runs them. The portal shows the same commands in My App.
#   participant-access.sh grant  <project> [--custom-role]
#   participant-access.sh revoke <project> [--custom-role]
# --custom-role uses one role with exactly the needed permissions instead of Google's four viewer roles. Every kind is
# granted, also one the application does not use, because the access check lists what the project holds (decision 108).
source "$(dirname "$0")/../config/common.sh"

usage="usage: participant-access.sh grant|revoke <project> [--custom-role]"
[[ "${1:-}" == grant || "${1:-}" == revoke ]] || die "$usage"
[[ "${2:-}" =~ ^[a-z][a-z0-9-]{4,28}[a-z0-9]$ ]] || die "$usage"
[[ -z "${3:-}" || "$3" == --custom-role ]] || die "$usage"
load_config

action="$1" project="$2" custom="${3:-}"
role_id=kronosInfrastructureViewer
permissions=monitoring.timeSeries.list,run.services.list,run.services.get,cloudsql.instances.list,cloudsql.instances.get,redis.instances.list,redis.instances.get

bind() {
  printf 'gcloud projects %s-iam-policy-binding %s --member=serviceAccount:%s --role=%s --condition=None\n' \
    "$1" "$project" "$SA_EMAIL" "$2"
}

if [[ -n "$custom" ]]; then
  roles=("projects/$project/roles/$role_id")
else
  roles=(roles/monitoring.viewer roles/run.viewer roles/cloudsql.viewer roles/redis.viewer)
fi

if [[ "$action" == grant ]]; then
  [[ -z "$custom" ]] || printf 'gcloud iam roles create %s --project=%s --title="Kronos infrastructure viewer" --permissions=%s\n' \
    "$role_id" "$project" "$permissions"
  for role in "${roles[@]}"; do bind add "$role"; done
else
  for role in "${roles[@]}"; do bind remove "$role"; done
  [[ -z "$custom" ]] || printf 'gcloud iam roles delete %s --project=%s\n' "$role_id" "$project"
fi
