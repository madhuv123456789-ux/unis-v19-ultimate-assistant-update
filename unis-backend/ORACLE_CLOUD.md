# Deploy the UNIS backend to an Oracle Cloud VPS

This guide deploys the Node.js AI backend to an Oracle Cloud Infrastructure
(OCI) Ampere A1 VM. The intended Always Free shape is **4 OCPUs and 24 GB RAM**.
OCI capacity, account eligibility, quotas, and Always Free terms can change;
confirm availability and charges in your OCI account before creating resources.
The VM runs ARM64 containers, persists backend data, and serves HTTPS through
Caddy. GitHub Actions tests the backend and deploys updates over pinned SSH.

The VPS hosts the backend; it does not run a local language model by default.
Configure an AI provider (such as Workers AI, Azure AI Foundry, or Gemini) in
the server's private `.env` file. Never put provider keys in GitHub workflow
files, the container image, or the Android app.

## 1. Create the OCI instance and DNS

1. In OCI, create an Ubuntu 24.04 ARM64 Compute instance using the Ampere A1
   Always Free eligible shape. Choose **4 OCPUs** and **24 GB memory** if the
   console confirms the free-tier allocation is available for your tenancy.
2. Use a public IPv4 address and a boot volume with enough room for Docker
   images, logs, and the persistent AI audit database. Configure backups for
   important data.
3. In the VCN subnet's security list or attached network security group, allow
   inbound TCP **22**, **80**, and **443** from the sources you need. Port 80
   and TCP 443 must be reachable publicly for Caddy's automatic HTTPS
   certificates. UDP 443 is optional for HTTP/3. Do not open backend port 8080,
   database ports, or Ollama/LM Studio ports.
4. Create an A record for a hostname you control (for example,
   `unis.example.com`) pointing to the instance's public IPv4. Wait until DNS
   resolves to that address before deployment.
5. Keep the OCI console or serial console available while configuring SSH and
   the host firewall. Use a restricted source CIDR for SSH where practical.

## 2. Bootstrap Docker and the deployment account

Copy `setup-oracle-vps.sh` to the VM, then run it over SSH as an administrator:

```bash
sudo bash setup-oracle-vps.sh unis.example.com unis-deploy
```

The script supports fresh Ubuntu 22.04/24.04 ARM64 VMs. It installs Docker
Engine and Compose, creates the `unis-deploy` account, configures UFW to allow
SSH, HTTP, HTTPS, and HTTP/3, generates a random backend token, and creates
`/opt/unis-backend/.env` with mode `0600`. Existing environment files are
preserved. It does not create OCI networking rules or change DNS; those steps
must be completed in OCI and at your DNS provider.

The deployment account belongs to the Docker group, which is effectively
root-level access. Only use it with a trusted repository and protected
`main` branch. Supply a dedicated SSH public key to the setup script as shown
below, or install it manually at
`/home/unis-deploy/.ssh/authorized_keys` (directory owned by `unis-deploy`,
mode `0700`; file mode `0600`). Do not enable password SSH for Actions.

To create a dedicated Actions key on a trusted operator machine:

```bash
ssh-keygen -t ed25519 -N '' -C unis-oracle-actions -f unis-oracle-actions
```

Copy the **public** key to the VM, then provide its path to the setup script:

```bash
scp -i OCI_ADMIN_KEY unis-oracle-actions.pub ubuntu@VM_PUBLIC_IP:/tmp/unis-oracle-actions.pub
scp -i OCI_ADMIN_KEY setup-oracle-vps.sh ubuntu@VM_PUBLIC_IP:/tmp/setup-oracle-vps.sh
ssh -i OCI_ADMIN_KEY ubuntu@VM_PUBLIC_IP \
  'sudo bash /tmp/setup-oracle-vps.sh unis.example.com unis-deploy /tmp/unis-oracle-actions.pub'
ssh -i OCI_ADMIN_KEY ubuntu@VM_PUBLIC_IP 'rm -f /tmp/unis-oracle-actions.pub /tmp/setup-oracle-vps.sh'
```

The setup script installs that public key in the deployment account's
`authorized_keys` with restricted file permissions. The public key is not a
secret.
Save the private key `unis-oracle-actions` as a protected GitHub environment
secret; never commit either private key or paste it into a public issue.

## 3. Configure the backend provider

Edit `/opt/unis-backend/.env` on the VM using a secure editor. Keep the
generated `BACKEND_TOKEN`, and set at least one supported AI provider:

- **Cloudflare Workers AI:** `CLOUDFLARE_AI_ACCOUNT_ID` and
  `CLOUDFLARE_AI_API_TOKEN`.
- **Azure AI Foundry:** `AZURE_AI_ENDPOINT`, `AZURE_AI_DEPLOYMENT`, and
  `AZURE_AI_API_KEY`.
- **Gemini:** `GEMINI_API_KEY`.

The provider credentials are secrets. Do not show them in terminal recordings,
logs, or workflow output. You may enable VoIP or other optional integrations
only after configuring their required credentials and networking. Keep
`LOCAL_AI_PROVIDER=none` unless the chosen local model server is separately
installed and bound only to loopback/private networking.

The setup script sets `PUBLIC_BASE_URL` and `CORS_ORIGINS` to the supplied
HTTPS hostname. If the hostname changes, update `UNIS_DOMAIN`,
`PUBLIC_BASE_URL`, and `CORS_ORIGINS` together in `.env`, and update DNS.

## 4. Configure GitHub Actions

In GitHub, create an environment named **`oracle-vps`** under
**Settings → Environments**. Add these environment variables:

| Name | Value |
| --- | --- |
| `ORACLE_VPS_HOST` | The VM's public IPv4 address or SSH hostname |
| `ORACLE_DEPLOY_USER` | `unis-deploy` (or the account chosen during setup) |
| `ORACLE_VPS_KNOWN_HOSTS` | A verified `known_hosts` entry for the VM |

Add this environment secret:

| Name | Value |
| --- | --- |
| `ORACLE_VPS_SSH_PRIVATE_KEY` | The private key matching the public key installed on the VM |

Obtain the SSH host key through a trusted channel (for example, the OCI
console), verify its fingerprint, and only then save the corresponding
`known_hosts` line. Do not trust an unverified `ssh-keyscan` result. Protect
the `main` branch and restrict who can change the workflow or environment.

The workflow runs `npm ci` and `npm test` from `unis-backend` before deploying.
It transfers backend source without `.env`, local data, certificates, or
development dependencies; builds the ARM64-compatible backend image on the VM;
starts Caddy and the backend with Docker Compose; and checks the public
`/health` endpoint. Push a backend change to `main` or start the workflow
manually from the Actions tab. The remote deployment directory is
`/opt/unis-backend`; the `.env` and persistent `data/` directory are not
replaced by deployments.

## 5. Verify and connect the app

Check `https://unis.example.com/health` and the authenticated AI health route
from a browser or trusted client. Review service status on the VM:

```bash
cd /opt/unis-backend
sudo -u unis-deploy docker compose -f compose.oracle.yaml ps
sudo -u unis-deploy docker compose -f compose.oracle.yaml logs --tail=100
```

The Android project defaults to the existing production hostname. For this
custom VPS hostname, build and distribute an app configured for the same
backend. In a trusted Android build environment, set `UNIS_BACKEND_URL` to the
public HTTPS origin and provide the server's `BACKEND_TOKEN` (or its derived
`UNIS_APP_CLIENT_TOKEN`) securely:

```bash
export UNIS_BACKEND_URL=https://unis.example.com
export BACKEND_TOKEN="$(ssh -i OCI_ADMIN_KEY ubuntu@VM_PUBLIC_IP \
  'sudo grep ^BACKEND_TOKEN= /opt/unis-backend/.env | cut -d= -f2-')"
./gradlew :app:assembleRelease
unset BACKEND_TOKEN
```

The Gradle build derives the app-client credential; the administrator token
is not embedded in the APK. For release builds, provide the normal release
signing variables as well. Keep build logs and machine access private, and
clear the environment variable after building. Install the newly built app
and verify it reaches `https://unis.example.com/health`. Back up
`/opt/unis-backend/data` and keep provider credentials and SSH keys private.

The backend image build and AI provider requests may use the VM's network
egress. Monitor OCI usage, provider quotas, and current Always Free terms.
