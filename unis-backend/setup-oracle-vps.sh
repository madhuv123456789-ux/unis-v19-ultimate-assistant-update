#!/usr/bin/env bash
set -Eeuo pipefail

usage() {
  cat <<'EOF'
Usage: sudo bash setup-oracle-vps.sh <backend-domain> [deploy-user] [deploy-public-key-file]

Example:
  sudo bash setup-oracle-vps.sh unis.example.com unis-deploy /tmp/unis-actions.pub

Run on a fresh Ubuntu 22.04/24.04 ARM64 Oracle Cloud VM. Open TCP ports 22,
80, and 443 in the OCI network security list before running this script.
EOF
}

if [[ ${EUID} -ne 0 ]]; then
  echo "Run this script as root, for example: sudo bash $0 <backend-domain>" >&2
  exit 1
fi

if [[ $# -lt 1 || $# -gt 3 ]]; then
  usage >&2
  exit 2
fi

domain="${1,,}"
deploy_user="${2:-unis-deploy}"
deploy_public_key_file="${3:-}"

if (( ${#domain} > 253 )) || [[ "$domain" != *.* ]]; then
  echo "Provide a valid DNS hostname, without a URL scheme or path." >&2
  exit 2
fi
IFS='.' read -r -a domain_labels <<< "$domain"
for label in "${domain_labels[@]}"; do
  if [[ ! "$label" =~ ^([a-z0-9]|[a-z0-9][a-z0-9-]{0,61}[a-z0-9])$ ]]; then
    echo "Provide a valid DNS hostname, without a URL scheme or path." >&2
    exit 2
  fi
done
if (( ${#deploy_user} > 32 )) || [[ ! "$deploy_user" =~ ^[a-z_][a-z0-9_-]*\$?$ ]]; then
  echo "Invalid Linux deployment username: $deploy_user" >&2
  exit 2
fi
if [[ "$(dpkg --print-architecture)" != "arm64" ]]; then
  echo "Expected an ARM64/aarch64 VM. Create the Oracle Ampere A1 instance first." >&2
  exit 1
fi
if ! grep -qE '^ID=ubuntu$' /etc/os-release ||
    ! grep -qE '^VERSION_ID="?(22\.04|24\.04)"?$' /etc/os-release; then
  echo "This setup script supports Ubuntu 22.04 or 24.04 only." >&2
  exit 1
fi

export DEBIAN_FRONTEND=noninteractive
apt-get update
apt-get install -y ca-certificates curl gnupg openssl rsync ufw

install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg |
  gpg --dearmor --yes -o /etc/apt/keyrings/docker.gpg
chmod a+r /etc/apt/keyrings/docker.gpg

ubuntu_codename="$(. /etc/os-release && printf '%s' "$VERSION_CODENAME")"
printf '%s\n' \
  "deb [arch=arm64 signed-by=/etc/apt/keyrings/docker.gpg] https://download.docker.com/linux/ubuntu ${ubuntu_codename} stable" \
  > /etc/apt/sources.list.d/docker.list
apt-get update
apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
systemctl enable --now docker

if ! id "$deploy_user" >/dev/null 2>&1; then
  useradd --create-home --shell /bin/bash "$deploy_user"
fi
usermod -aG docker "$deploy_user"
install -d -o "$deploy_user" -g "$deploy_user" -m 0750 \
  /opt/unis-backend \
  /opt/unis-backend/app \
  /opt/unis-backend/data
chown 1000:1000 /opt/unis-backend/data

if ! command -v sshd >/dev/null 2>&1; then
  apt-get install -y openssh-server
fi
sshd -t
systemctl enable --now ssh
ufw allow 22/tcp comment "SSH for VPS administration"
ufw allow 80/tcp comment "HTTP for Caddy ACME redirects"
ufw allow 443/tcp comment "HTTPS for UNIS backend"
ufw allow 443/udp comment "HTTP/3 for Caddy"
ufw default deny incoming
ufw default allow outgoing
ufw --force enable

env_file=/opt/unis-backend/.env
if [[ ! -e "$env_file" ]]; then
  backend_token="$(openssl rand -hex 32)"
  umask 077
  cat > "$env_file" <<EOF
UNIS_DOMAIN=${domain}
NODE_ENV=production
PORT=8080
BIND_HOST=0.0.0.0
PUBLIC_BASE_URL=https://${domain}
BACKEND_TOKEN=${backend_token}
VOIP_ENABLED=false
CORS_ORIGINS=https://${domain}
AI_AUDIT_DB_PATH=/app/data/ai_audit.sqlite
AI_PRIMARY_PROVIDER=
CLOUDFLARE_AI_ACCOUNT_ID=
CLOUDFLARE_AI_API_TOKEN=
CLOUDFLARE_AI_MODEL=@cf/meta/llama-3.3-70b-instruct-fp8-fast
AZURE_AI_ENDPOINT=
AZURE_AI_DEPLOYMENT=
AZURE_AI_API_KEY=
GEMINI_API_KEY=
GEMINI_FALLBACK_ON_PROVIDER_FAILURE=false
LOCAL_AI_PROVIDER=none
EOF
  chown "$deploy_user:$deploy_user" "$env_file"
  chmod 0600 "$env_file"
  unset backend_token
else
  echo "Preserved existing $env_file; review UNIS_DOMAIN and PUBLIC_BASE_URL before deploying."
fi

if [[ -n "$deploy_public_key_file" ]]; then
  if [[ ! -r "$deploy_public_key_file" ]] ||
      [[ "$(awk 'END { print NR }' "$deploy_public_key_file")" -ne 1 ]]; then
    echo "Deployment public key must be a readable, single-line SSH public-key file." >&2
    exit 1
  fi
  ssh-keygen -lf "$deploy_public_key_file" >/dev/null
  deploy_home="$(getent passwd "$deploy_user" | cut -d: -f6)"
  if [[ -z "$deploy_home" || "$deploy_home" != /* ]]; then
    echo "Could not resolve the deployment user's home directory." >&2
    exit 1
  fi
  install -d -o "$deploy_user" -g "$deploy_user" -m 0700 "$deploy_home/.ssh"
  authorized_keys="$deploy_home/.ssh/authorized_keys"
  touch "$authorized_keys"
  public_key="$(cat "$deploy_public_key_file")"
  if ! grep -Fqx -- "$public_key" "$authorized_keys"; then
    printf '%s\n' "$public_key" >> "$authorized_keys"
  fi
  chown "$deploy_user:$deploy_user" "$authorized_keys"
  chmod 0600 "$authorized_keys"
fi

echo
echo "Oracle VPS setup is complete."
echo "Deployment account: $deploy_user"
echo "Application directory: /opt/unis-backend/app"
echo "Environment file: $env_file (kept private; existing files are never overwritten)"
echo
if [[ -z "$deploy_public_key_file" ]]; then
  echo "Next: add a trusted SSH public key to the deployment user's authorized_keys."
fi
echo "Then configure the GitHub Actions variables and secrets in ORACLE_CLOUD.md."
echo "Set up your AI provider in $env_file before relying on AI responses."
echo "Do not print or commit the BACKEND_TOKEN or provider credentials."
