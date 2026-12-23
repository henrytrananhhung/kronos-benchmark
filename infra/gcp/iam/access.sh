#!/usr/bin/env bash
# Who may use Kronos (decision 107). Administrators: KRONOS_ADMINS in config/kronos.env, written to access.json on the VM,
# plus the IAP entry role on the portal. Participants: holders of the entry role in the IAP policy, managed in the Admin UI
# (Admin → Access) through the monitor; this script only lists them.
#   access.sh list    administrators, the entry role as Google Cloud has it, and where the portal takes participants from
#                     now. Changes nothing
#   access.sh apply   shows what is missing, asks, then writes the administrators to access.json and gives them the entry
#                     role. Never revokes anybody: participants are removed in the Admin UI, an administrator's entry
#                     role in the Google Cloud console
#   access.sh switch  once: participants come from the IAP policy instead of access.json. Refused unless the monitor read
#                     exactly the participants of access.json in the last 5 minutes (infra/gcp/README.md, migration)
# Applications and reports of somebody who loses access stay, and administrators can manage them.
source "$(dirname "$0")/../config/common.sh"

IAP_ROLE=roles/iap.httpsResourceAccessor

# Users with the entry role on the portal. Groups and other members are never touched.
granted() {
  "${GC[@]}" iap web get-iam-policy --resource-type backend-services --service "$BACKEND" \
    --flatten='bindings[].members' --filter="bindings.role=$IAP_ROLE" --format='value(bindings.members)' \
    | tr -d '\r' | sed -n 's/^user://p' | tr '[:upper:]' '[:lower:]' | sort -u
}

[[ "${1:-}" =~ ^(list|apply|switch)$ ]] || die "usage: access.sh list|apply|switch"
load_config
load_access
require_tools gcloud
require_login

# First into a variable, so that a failed question stops the script instead of looking like an empty list.
present="$(granted)"
admins="$(tr , '\n' <<<"$ADMINS" | sed '/^$/d' | sort -u)"
mapfile -t missing < <(comm -23 <(printf '%s\n' "$admins") <(printf '%s\n' "$present") | sed '/^$/d')
mapfile -t others < <(comm -13 <(printf '%s\n' "$admins") <(printf '%s\n' "$present") | sed '/^$/d')
printf 'Administrators:       %s\n' "$ADMINS"
for email in "${missing[@]}"; do printf '  + %s: gets the entry role\n' "$email"; done
printf 'Entry role, others:   %s\n' "$(IFS=,; printf '%s' "${others[*]:-none}")"
printf 'Participant domains:  %s; changes in the Admin UI: %s\n' "$PARTICIPANT_DOMAINS" "$ACCESS_CHANGES"
printf 'Limit:                %s\n' "${KRONOS_MAX_RUNS_PER_DAY:-none}${KRONOS_MAX_RUNS_PER_DAY:+ benchmarks in 24 hours per participant}"

state="$("${GC[@]}" compute instances describe "$VM" --zone "$KRONOS_ZONE" --format='value(status)')"
if [[ "$state" == RUNNING ]]; then
  echo "On the VM:"
  kronosctl access-state | sed 's/^/  /'
else
  echo "The VM is $state; where the portal takes participants from is not shown"
fi

if [[ "$1" == switch ]]; then
  [[ "$state" == RUNNING ]] || die "The VM is $state. Run operations/platform.sh reactivate first"
  confirm_typed switch "From now on participants come from the IAP policy, as the monitor reads it."
  kronosctl participants-from-iam
fi

if [[ "$1" == apply ]]; then
  [[ "$state" == RUNNING ]] || die "The VM is $state, and access.json is on it. Run operations/platform.sh reactivate first"
  confirm_typed apply "This changes who administers Kronos."
  # access.json first: it takes effect at the next request, while IAP may need a few minutes.
  kronosctl admins "${ACCESS_ARGS[@]}"
  for email in "${missing[@]}"; do
    log "Granting the entry role: $email"
    "${GC[@]}" iap web add-iam-policy-binding --resource-type backend-services --service "$BACKEND" \
      --member "user:$email" --role "$IAP_ROLE" --condition=None --format=none
  done
  log "Done"
fi
