#!/usr/bin/env bash
# Startup script of the Kronos VM (instance metadata 'startup-script'); runs as root on every boot and is safe to repeat.
# Installs Docker, mounts the data disk, sets kernel limits, installs kronosctl, the host firewall, kronos.service and the
# units that wait for Stop and that move raw evidence.
# Kronos itself starts only through kronos.service, after the data disk and the firewall are in place.
set -euo pipefail

ROOT=/srv/kronos
DEVICE=/dev/disk/by-id/google-kronos-data
MARKER=$ROOT/.kronos-data-disk
METADATA=http://metadata.google.internal/computeMetadata/v1/instance/attributes

attribute() { curl -fsS -H "Metadata-Flavor: Google" "$METADATA/$1" 2>/dev/null || true; }
log() { echo "kronos-startup: $*"; }

# --- kronosctl and the host firewall, before Docker can start any container --------------------------------------------
attribute kronosctl >/usr/local/sbin/kronosctl.new
[[ -s /usr/local/sbin/kronosctl.new ]] || { log "metadata 'kronosctl' is missing"; exit 1; }
install -o root -g root -m 0755 /usr/local/sbin/kronosctl.new /usr/local/sbin/kronosctl
rm -f /usr/local/sbin/kronosctl.new
# Only for raw evidence in Cloud Storage (decision 120). Kronos starts without it.
install -d -o root -g root -m 0755 /usr/local/lib/kronos
attribute kronos-evidence >/usr/local/lib/kronos/evidence.new
if [[ -s /usr/local/lib/kronos/evidence.new ]]; then
  install -o root -g root -m 0644 /usr/local/lib/kronos/evidence.new /usr/local/lib/kronos/evidence.py
fi
rm -f /usr/local/lib/kronos/evidence.new

cat >/etc/systemd/system/kronos-firewall.service <<'UNIT'
[Unit]
Description=Kronos host firewall for containers (before Docker)
Before=docker.service
After=network-pre.target
Wants=network-pre.target

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/usr/local/sbin/kronosctl firewall

[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable --now kronos-firewall.service

# --- Docker Engine and Compose from Docker's Debian repository ----------------------------------------------------------
if ! command -v docker >/dev/null; then
  log "installing Docker"
  apt-get update -q
  apt-get install -y -q ca-certificates curl gnupg
  install -m 0755 -d /etc/apt/keyrings
  curl -fsSL https://download.docker.com/linux/debian/gpg -o /etc/apt/keyrings/docker.asc
  chmod a+r /etc/apt/keyrings/docker.asc
  echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/debian bookworm stable" \
    >/etc/apt/sources.list.d/docker.list
  apt-get update -q
  version="$(attribute kronos-docker-version)"
  if [[ -n "$version" ]]; then
    apt-get install -y -q "docker-ce=$version" "docker-ce-cli=$version" containerd.io docker-compose-plugin
  else
    apt-get install -y -q docker-ce docker-ce-cli containerd.io docker-compose-plugin
  fi
  apt-mark hold docker-ce docker-ce-cli
fi
command -v python3 >/dev/null || apt-get install -y -q python3-minimal
log "Docker $(dpkg-query -W -f='${Version}' docker-ce), pin it with KRONOS_DOCKER_VERSION"

install -d -m 0755 /etc/docker
cat >/etc/docker/daemon.json.new <<'JSON'
{
  "log-driver": "json-file",
  "log-opts": { "max-size": "20m", "max-file": "5" }
}
JSON
if cmp -s /etc/docker/daemon.json.new /etc/docker/daemon.json; then
  rm /etc/docker/daemon.json.new
else
  mv /etc/docker/daemon.json.new /etc/docker/daemon.json
  docker_changed=1
fi

# Image pulls with the VM's service account, through the metadata server. No key file exists.
registry_host="$(attribute kronos-registry-host)"
if [[ -n "$registry_host" ]]; then
  gcloud auth configure-docker "$registry_host" --quiet >/dev/null 2>&1 || log "gcloud could not configure $registry_host"
fi

# --- Data disk: formatted only when it is completely blank; never reformatted --------------------------------------------
[[ -e "$DEVICE" ]] || { log "data disk $DEVICE is not attached; Kronos will not start"; exit 1; }
if [[ -z "$(blkid -o value -s TYPE "$DEVICE" || true)" ]]; then
  log "blank data disk: formatting ext4"
  mkfs.ext4 -q -m 0 -E lazy_itable_init=0,lazy_journal_init=0,discard -L kronos-data "$DEVICE"
  fresh=1
fi
uuid="$(blkid -o value -s UUID "$DEVICE")"
install -d -m 0755 "$ROOT"
if ! grep -q "$uuid" /etc/fstab; then
  echo "UUID=$uuid $ROOT ext4 defaults,discard,nofail 0 2" >>/etc/fstab
  systemctl daemon-reload
fi
mountpoint -q "$ROOT" || mount "$ROOT"
if [[ "${fresh:-0}" == 1 ]]; then
  date -u +%Y-%m-%dT%H:%M:%SZ >"$MARKER"
fi
[[ -f "$MARKER" ]] || { log "$ROOT has a file system but no $MARKER: not a Kronos data disk, nothing starts"; exit 1; }

# Portal and runner run as 10001. kronosctl makes the folders of the monitor (10002) before it starts. Keys only in secrets/. Config and deploy belong to root.
install -d -o 10001 -g 10001 -m 0750 "$ROOT/data"
install -d -o 10001 -g 10001 -m 0700 "$ROOT/secrets"
install -d -o root -g root -m 0755 "$ROOT/config"
# Only access.json, mounted into the portal as a folder. Earlier versions kept it in config/.
install -d -o root -g root -m 0755 "$ROOT/access"
if [[ -f "$ROOT/config/access.json" && ! -e "$ROOT/access/access.json" ]]; then
  mv "$ROOT/config/access.json" "$ROOT/access/access.json"
fi
install -d -o root -g root -m 0700 "$ROOT/deploy"

# --- Kernel limits for 4,000 connections from one generator ---------------------------------------------------------
cat >/etc/sysctl.d/90-kronos.conf <<'SYSCTL'
net.ipv4.ip_local_port_range = 1024 65535
net.ipv4.tcp_tw_reuse = 1
net.core.somaxconn = 4096
net.ipv4.tcp_max_syn_backlog = 8192
fs.file-max = 1048576
# Docker's published portal port needs forwarding. The image's 60-gce-network-security.conf switches it off, and would
# cut the load balancer off whenever it is applied again while Docker runs.
net.ipv4.ip_forward = 1
SYSCTL
# Only this file: applying all of them again (--system) would switch forwarding off under a running Docker.
sysctl -q -p /etc/sysctl.d/90-kronos.conf

# --- Kronos service -------------------------------------------------------------------------------------------------
cat >/etc/systemd/system/kronos.service <<'UNIT'
[Unit]
Description=Kronos portal, runner and monitor
Requires=docker.service kronos-firewall.service
After=docker.service kronos-firewall.service network-online.target
Wants=network-online.target
RequiresMountsFor=/srv/kronos

[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/usr/local/sbin/kronosctl up
ExecStop=/usr/local/sbin/kronosctl stop
TimeoutStartSec=600
TimeoutStopSec=150

[Install]
WantedBy=multi-user.target
UNIT

# Stop in the portal (decision 112): systemd sees the file that the portal leaves, and kronosctl decides. Not enabled:
# kronosctl up starts the watching, after it has removed a request from before the boot.
cat >/etc/systemd/system/kronos-stop.path <<'UNIT'
[Unit]
Description=Waits for an administrator who stops Kronos in the portal

[Path]
PathExists=/srv/kronos/data/platform/stop-request
UNIT
cat >/etc/systemd/system/kronos-stop.service <<'UNIT'
[Unit]
Description=Stops Kronos and the VM, unless something is unfinished
# Several refusals in a row are normal. With the usual limit they would end the watching.
StartLimitIntervalSec=0

[Service]
Type=oneshot
ExecStart=/usr/local/sbin/kronosctl stop-idle
# After a failure something may be stopped while the VM still runs. up starts it, and leaves alone what runs.
ExecStopPost=/bin/sh -c '[ "$$SERVICE_RESULT" = success ] || exec /usr/local/sbin/kronosctl up'
TimeoutStartSec=180
TimeoutStopSec=600
UNIT

# Raw evidence in Cloud Storage (decision 120). With KRONOS_EVIDENCE=disk, the default, both end at once. Only on the processors
# of the portal, because k6 has the others. No container sees the private /tmp, where gcloud keeps its token.
for work in archive fetch; do
  cat >"/etc/systemd/system/kronos-evidence-$work.service" <<UNIT
[Unit]
Description=Raw evidence of finished runs in Cloud Storage: $work
RequiresMountsFor=/srv/kronos
# The portal may ask many times in a row.
StartLimitIntervalSec=0

[Service]
Type=oneshot
ExecStart=/usr/local/sbin/kronosctl evidence-$work
CPUAffinity=0 1
Nice=10
PrivateTmp=yes
TimeoutStopSec=30
UNIT
done
cat >/etc/systemd/system/kronos-evidence-archive.timer <<'UNIT'
[Unit]
Description=Copies raw evidence of finished runs, 15 minutes after the last time

[Timer]
OnActiveSec=5min
OnUnitInactiveSec=15min
UNIT
cat >/etc/systemd/system/kronos-evidence-fetch.path <<'UNIT'
[Unit]
Description=Waits for a download of evidence that is in Cloud Storage

[Path]
DirectoryNotEmpty=/srv/kronos/data/evidence/requests
UNIT
systemctl daemon-reload
systemctl enable docker.service kronos.service
if [[ "${docker_changed:-0}" == 1 ]]; then
  # Only after an installation or a change of its settings; never on an ordinary boot, where a run may be recovering.
  systemctl restart docker.service
fi
/usr/local/sbin/kronosctl firewall
systemctl start kronos.service
systemctl start kronos-evidence-archive.timer kronos-evidence-fetch.path \
  || log "WARNING: raw evidence is not copied and not brought back; everything else works"
log "ready"
