#!/usr/bin/env bash
# Prints the commands that let Kronos read the infrastructure measurements of a participant's project, or that take it
# back. It changes nothing: the owner of that project runs them. The portal shows the same commands in My App.
#   participant-access.sh grant  <project> [--custom-role] [--with-redis]
#   participant-access.sh revoke <project> [--custom-role]
# --custom-role uses one role with exactly the needed permissions instead of Google's viewer roles. Cloud Run and Cloud
# SQL are what an official benchmark needs (decision 108); --with-redis adds the optional monitoring of Memorystore for
# Redis. "revoke" names the Redis role too, so that none stays: without it, Google answers that there is no such binding.
source "$(dirname "$0")/../config/common.sh"

usage="usage: participant-access.sh grant|revoke <project> [--custom-role] [--with-redis]"
[[ "${1:-}" == grant || "${1:-}" == revoke ]] || die "$usage"
[[ "${2:-}" =~ ^[a-z][a-z0-9-]{4,28}[a-z0-9]$ ]] || die "$usage"
action="$1" project="$2" custom="" redis=""
for option in "${@:3}"; do
  case "$option" in
    --custom-role) custom=yes ;;
    --with-redis) redis=yes ;;
    *) die "$usage" ;;
  esac
done
load_config

role_id=kronosInfrastructureViewer
permissions=monitoring.timeSeries.list,run.services.list,run.services.get,cloudsql.instances.list,cloudsql.instances.get
[[ -z "$redis" ]] || permissions+=,redis.instances.get

bind() {
  printf 'gcloud projects %s-iam-policy-binding %s --member=serviceAccount:%s --role=%s --condition=None\n' \
    "$1" "$project" "$SA_EMAIL" "$2"
}

if [[ -n "$custom" ]]; then
  roles=("projects/$project/roles/$role_id")
else
  roles=(roles/monitoring.viewer roles/run.viewer roles/cloudsql.viewer)
  [[ -z "$redis" && "$action" == grant ]] || roles+=(roles/redis.viewer)
fi

if [[ "$action" == grant ]]; then
  [[ -z "$custom" ]] || printf 'gcloud iam roles create %s --project=%s --title="Kronos infrastructure viewer" --permissions=%s\n' \
    "$role_id" "$project" "$permissions"
  for role in "${roles[@]}"; do bind add "$role"; done
else
  for role in "${roles[@]}"; do bind remove "$role"; done
  [[ -z "$custom" ]] || printf 'gcloud iam roles delete %s --project=%s\n' "$role_id" "$project"
fi
