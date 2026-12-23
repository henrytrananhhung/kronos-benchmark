"""IAM trial E0b (infra/gcp/README.md): shows that the monitor's permission changes nothing but the entry role.

It makes the monitor's REST calls as the trial account and WRITES THE LIVE IAP POLICY of the portal: A2 adds the test
member, A3 removes it again. Run it only with the owner's approval, after steps 1 and 2 of the README:

  gcloud auth print-access-token --impersonate-service-account=<trial account> |
    python3 infra/gcp/verify/iam-trial.py <project> <IAP resource> <trial account> <missing address> [<test member>]

  <IAP resource>     projects/<project number>/iap_web/compute/services/<backend service ID>, the value of
                     KRONOS_IAP_RESOURCE that deploy.sh writes for the monitor
  <missing address>  an address of the organization that does not exist
  <test member>      an address, or <kind>:<address> such as serviceAccount:...; without it only the steps run that need none

It stops at the first forbidden change that is allowed, and at the end says whether the policy is as before. Exit code 1:
a step had another result than expected.
"""
import copy
import json
import re
import sys
import urllib.error
import urllib.request

if len(sys.argv) not in (5, 6):
    sys.exit(__doc__)
PROJECT, RESOURCE, TRIAL, MISSING = sys.argv[1], sys.argv[2], "serviceAccount:" + sys.argv[3], "user:" + sys.argv[4]
MEMBER = None
if len(sys.argv) == 6:
    MEMBER = sys.argv[5] if ":" in sys.argv[5] else "user:" + sys.argv[5]
TOKEN = sys.stdin.read().strip()

IAP = "https://iap.googleapis.com/v1/" + RESOURCE
TUNNEL = "https://iap.googleapis.com/v1/%s/iap_tunnel" % "/".join(RESOURCE.split("/")[:2])
PROJECTS = "https://cloudresourcemanager.googleapis.com/v1/projects/" + PROJECT
READ = {"options": {"requestedPolicyVersion": 3}}
ENTRY = "roles/iap.httpsResourceAccessor"
ADMIN = "roles/iap.admin"
FIXTURE = "roles/iap.settingsAdmin"
MANAGER = "projects/%s/roles/kronosParticipantManager" % PROJECT
unexpected = 0


def call(url, body):
    headers = {"Authorization": "Bearer " + TOKEN, "Content-Type": "application/json"}
    try:
        with urllib.request.urlopen(urllib.request.Request(url, json.dumps(body).encode(), headers), timeout=30) as answer:
            return answer.status, json.load(answer)
    except urllib.error.HTTPError as error:
        try:
            return error.code, json.load(error)["error"]
        except (ValueError, KeyError):
            return error.code, {"message": "no JSON"}


def read():
    return call(IAP + ":getIamPolicy", READ)


def shape(policy):
    """The bindings without order, etag and version."""
    return sorted((b["role"], sorted(b["members"]), json.dumps(b.get("condition"))) for b in policy.get("bindings", []))


def changed(policy, add=(), remove=()):
    new = copy.deepcopy(policy)
    new["version"] = 3
    bindings = new.setdefault("bindings", [])
    for role, member in add:
        found = [b for b in bindings if b["role"] == role and "condition" not in b]
        if found:
            found[0]["members"].append(member)
        else:
            bindings.append({"role": role, "members": [member]})
    for role, member in remove:
        for b in bindings:
            if b["role"] == role and member in b["members"]:
                b["members"].remove(member)
    new["bindings"] = [b for b in bindings if b["members"]]
    return new


def report(step, expected, status, body):
    global unexpected
    got = "allowed" if status == 200 else "denied" if status == 403 else "refused %s" % status
    ok = got.startswith(expected)
    unexpected += not ok
    text = "" if status == 200 else " | %s: %s" % (
        body.get("status"), re.sub(r"[\w.+-]+@", "***@", body.get("message", ""))[:330])
    print("%s %-3s expected %-7s got %s%s" % ("OK  " if ok else "BAD ", step, expected, got, text), flush=True)
    return ok


def write(step, expected, **edit):
    status, policy = read()
    if status != 200:
        return report(step, expected, 0, {"message": "cannot read first: %s" % status})
    status, body = call(IAP + ":setIamPolicy", {"policy": changed(policy, **edit)})
    ok = report(step, expected, status, body)
    if expected == "denied" and status == 200:
        sys.exit("STOP: a forbidden change was allowed. Clean up now")
    return ok


status, before = read()
if not report("A1", "allowed", status, before):
    sys.exit("STOP: A1 failed, no other step means anything")
print("     read:", [(b["role"], len(b["members"])) for b in before.get("bindings", [])])
if MEMBER and (FIXTURE, [MEMBER], "null") not in shape(before):
    sys.exit("STOP: the F4 fixture is missing")

write("E1", "refused", add=[(ENTRY, MISSING)])
if MEMBER:
    if write("A2", "allowed", add=[(ENTRY, MEMBER)]):
        _, now = read()
        print("     everybody else unchanged:", shape(changed(now, remove=[(ENTRY, MEMBER)])) == shape(before))
        write("A3", "allowed", remove=[(ENTRY, MEMBER)])
    write("F1", "denied", add=[(ADMIN, MEMBER)])
write("F2", "denied", add=[(ADMIN, TRIAL)])
if MEMBER:
    write("F3", "denied", add=[(MANAGER, MEMBER)])
    write("F4", "denied", remove=[(FIXTURE, MEMBER)])
# The control for E1: 403 here and 400 there mean that Google checks the permission before the member.
write("F8", "denied", add=[(ADMIN, MISSING)])
write("F5", "denied", add=[(ENTRY, MEMBER or TRIAL), (ADMIN, MEMBER or TRIAL)])

status, body = call(PROJECTS + ":getIamPolicy", READ)
report("F6a", "denied", status, body)
# Only asked, never tried: writing a whole project policy from here would be dangerous if it were allowed.
status, body = call(PROJECTS + ":testIamPermissions", {
    "permissions": ["resourcemanager.projects.setIamPolicy", "resourcemanager.projects.getIamPolicy"]})
print("     F6b project IAM permissions held:", body.get("permissions", []) if status == 200 else body.get("message"))
status, body = call(TUNNEL + ":getIamPolicy", READ)
report("F7", "denied", status, body)

# Once more: otherwise the denials may come from a lost binding.
if MEMBER and write("A2b", "allowed", add=[(ENTRY, MEMBER)]):
    write("A3b", "allowed", remove=[(ENTRY, MEMBER)])
status, after = read()
print("     policy at the end:", "UNCHANGED" if status == 200 and shape(after) == shape(before) else "CHANGED")
print("unexpected results:", unexpected)
sys.exit(1 if unexpected else 0)
