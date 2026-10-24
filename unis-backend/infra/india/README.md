# Staged UNIS India origin

This stack deploys the backend to a Google Compute Engine VM in Mumbai
(`asia-south1`) and connects it to a remotely configured Cloudflare Tunnel.
The production DNS record is intentionally left unchanged. A separate
`unis-india-check.unis-assistant.in` hostname is created for validation, so the
existing PC-hosted origin remains active until an explicit DNS cutover.

## What this provisions

- A private VPC subnet and a Mumbai `e2-small` VM with outbound internet access.
- No public ingress to the VM. IAP is the only firewall path for SSH.
- A dedicated VM service account with Artifact Registry read and access to only
  the backend, Workers AI, and tunnel secrets.
- An Artifact Registry repository for the backend image.
- A remotely managed Cloudflare Tunnel; the tunnel connector runs beside the
  backend container and connects to `localhost:8080`.
- A proxied validation hostname. The production hostname is included in the
  tunnel's ingress configuration, but its DNS record is not changed.
- A separate persistent disk for the backend's SQLite AI audit history.

The VM has an ephemeral external IP for outbound HTTPS and tunnel connectivity;
there are no firewall ingress rules for that address. Keep the VM running while
the tunnel is serving production traffic.
The audit database contains user prompts and AI responses; access to its disk
and any snapshots must be restricted accordingly. Google-managed encryption at
rest is enabled by default.

## Prerequisites

- A Google Cloud project with billing enabled and permissions to manage
  Compute Engine, Artifact Registry, Secret Manager, IAM, and project services.
- `gcloud` authenticated with application-default credentials and permissions
  to build/push an image. The Cloud Build execution identity must have
  `roles/artifactregistry.writer` on the `unis-backend` repository.
- Terraform 1.6 or later.
- A Cloudflare API token scoped to the account/zone with Cloudflare Tunnel
  read/write and DNS read/write permissions.
- The existing backend token and Workers AI token. Do not rotate either token
  as part of this migration; existing app installs depend on the derived app
  credential remaining unchanged.

## Protect Terraform state

Terraform state contains the Cloudflare Tunnel credential. Store the state in a
private, versioned Google Cloud Storage bucket and restrict bucket access to the
operators who administer this migration. Do not use a public bucket, commit
state or plan files, or print sensitive Terraform outputs.

```powershell
$env:TF_STATE_BUCKET = "YOUR_UNIQUE_PRIVATE_STATE_BUCKET"
$env:TF_VAR_project_id = "YOUR_GCP_PROJECT_ID"
$env:TF_VAR_cloudflare_account_id = "YOUR_CLOUDFLARE_ACCOUNT_ID"
$env:TF_VAR_cloudflare_zone_id = "YOUR_UNIS_ASSISTANT_IN_ZONE_ID"
$env:TF_VAR_workers_ai_account_id = "YOUR_WORKERS_AI_ACCOUNT_ID"
$env:CLOUDFLARE_API_TOKEN = "SET_FROM_A_SECURE_SECRET_STORE"

gcloud auth application-default login
gcloud storage buckets create "gs://$env:TF_STATE_BUCKET" `
  --project $env:TF_VAR_project_id `
  --location asia-south1 `
  --uniform-bucket-level-access `
  --public-access-prevention
gcloud storage buckets update "gs://$env:TF_STATE_BUCKET" --versioning

Set-Location unis-backend\infra\india
terraform init `
  -backend-config="bucket=$env:TF_STATE_BUCKET" `
  -backend-config="prefix=unis/india-origin"
```

Use your secret manager or an interactive secure prompt to set
`UNIS_BACKEND_TOKEN` and `CLOUDFLARE_AI_API_TOKEN` in the deployment process.
Do not put token values in `.tfvars`, command-line arguments, shell history, or
the repository.

## Deploy a staging origin

Create the API, Artifact Registry repository, and secret containers first:

```powershell
terraform apply `
  -target=google_project_service.required `
  -target=google_artifact_registry_repository.backend `
  -target=google_secret_manager_secret.backend_token `
  -target=google_secret_manager_secret.workers_ai_token
```

Create a version for each secret using the existing production values and feed
them through protected temporary files (delete each temporary file immediately
after upload):

```powershell
gcloud secrets versions add unis-backend-token --data-file=PATH_TO_SECURE_FILE `
  --project $env:TF_VAR_project_id
gcloud secrets versions add unis-cloudflare-ai-token --data-file=PATH_TO_SECURE_FILE `
  --project $env:TF_VAR_project_id
```

Build the same backend source into the Mumbai Artifact Registry:

```powershell
$image = "asia-south1-docker.pkg.dev/$env:TF_VAR_project_id/unis-backend/backend:india-staging"
Set-Location unis-backend
gcloud builds submit --tag $image .
Set-Location infra\india
terraform apply
```

After apply completes, check the local container startup on the VM and the
public tunnel hostname:

```powershell
$validationUrl = terraform output -raw validation_url
Invoke-RestMethod "$validationUrl/health"
```

Then verify authenticated AI health, a real chat completion, image search, and
an image preview against the validation hostname. For example, load the
existing backend token without printing it and issue a health request:

```powershell
$backendToken = (gcloud secrets versions access latest `
  --secret=unis-backend-token `
  --project $env:TF_VAR_project_id).Trim()
$headers = @{ Authorization = "Bearer $backendToken" }
Invoke-RestMethod "$validationUrl/api/ai/health" -Headers $headers
```

Test a real request with `POST /api/ai/orchestrate` and JSON body
`{"message":"Reply only OK","language":"en-US","history":[]}`. Also request
`/api/search/images?q=Hyderabad` with the same headers and fetch one returned
`imageUrl`. The staging hostname is the backend's default
`PUBLIC_BASE_URL`, so preview URLs should also use the validation hostname.
The validation name routes through Cloudflare, covering HTTPS and tunnel
connectivity. Do not cut over production DNS until these checks pass and the
provider returns a successful completion.

## Production cutover and rollback

1. In Cloudflare DNS, record the current target for `unis.unis-assistant.in`.
2. Change the backend's public URL to the production hostname and apply while
   the old PC origin still serves production:

   ```powershell
   $env:TF_VAR_backend_public_hostname = "unis.unis-assistant.in"
   terraform apply
   ```

   This may restart the India VM; the existing production origin is still live
   during that restart.
3. Change only the production DNS record's target to the
   `cloudflare_tunnel_dns_target` Terraform output; keep it a proxied CNAME
   with automatic TTL.
4. Check `https://unis.unis-assistant.in/health`, authenticated AI health, chat,
   and image preview delivery from a phone on mobile data and Wi-Fi.
5. Keep the old PC backend and tunnel running during the observation period.
   Roll back by restoring the saved original CNAME target.
6. Only after the new origin has remained healthy should you stop the old PC
   backend/tunnel. The Android production hostname and app credential do not
   change, so reinstalling the app does not depend on the old PC's local app
   data.

DNS cutover is deliberately a manual, reversible step. This avoids Terraform
replacing the live DNS record before the new tunnel and origin have passed
checks. Do not delete the old tunnel until rollback is no longer needed.
The AI audit SQLite database on the India VM starts on a new persistent disk;
historical audit records are not copied from the PC by this deployment.

## AI provider rate limits

Moving the origin to Mumbai reduces origin-to-user latency; it does not change
Cloudflare Workers AI quotas or rate limits. Before cutover, confirm
`/api/ai/health` and a real authenticated AI request are healthy. HTTP 429 means
the provider is rate-limiting the account/model, not that the app cannot reach
the backend.
