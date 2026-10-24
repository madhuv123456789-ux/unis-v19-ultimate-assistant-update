# Deploy UNIS backend to Google Cloud Run

Cloud Run hosts the backend independently of the Android phone and development
PC. TLS terminates at Cloud Run; the container listens on the port Cloud Run
provides. Cloudflare Workers AI can serve online assistant text/chat when
configured; Azure AI Foundry and Gemini remain optional providers. No local
model is loaded for online responses.

## Prerequisites

- A Google Cloud project with billing enabled and Cloud Run, Cloud Build, and
  Secret Manager APIs enabled.
- `gcloud` authenticated to that project.
- For Cloudflare Workers AI: a Workers AI-enabled account, account ID, API
  token, and optional model selection.
- For Azure AI Foundry: a deployed chat-completion model, its HTTPS resource
  endpoint, deployment name, and API key.
- Alternatively, a Gemini API key with available quota.

## Store credentials

Create a backend token secret and a secret for the selected online AI provider:

- `unis-backend-token`: a random token of at least 32 characters.
- `unis-cloudflare-ai-token`: a Cloudflare API token with Workers AI access; or
- `unis-azure-ai-api-key`: the key for the configured Azure AI deployment; or
- `unis-gemini-api-key`: the Gemini key with available quota.

Do not put either value in the Docker image, source control, or APK. Grant the
Cloud Run service identity access to the selected secrets using
`roles/secretmanager.secretAccessor`.

## Deploy

Run these commands from `unis-backend` in PowerShell:

```powershell
gcloud run deploy unis-backend `
  --source . `
  --region us-central1 `
  --project YOUR_PROJECT_ID `
  --allow-unauthenticated `
  --port 8080 `
  --memory 1Gi `
  --timeout 180 `
  --max 1 `
  --set-env-vars "NODE_ENV=production,BIND_HOST=0.0.0.0,VOIP_ENABLED=true,VOIP_STUN_URLS=stun:stun.l.google.com:19302,CLOUDFLARE_AI_ACCOUNT_ID=YOUR_CLOUDFLARE_ACCOUNT_ID,CLOUDFLARE_AI_MODEL=@cf/meta/llama-3.3-70b-instruct-fp8-fast" `
  --set-secrets "BACKEND_TOKEN=unis-backend-token:latest,CLOUDFLARE_AI_API_TOKEN=unis-cloudflare-ai-token:latest"
```

The VoIP signaling registry and active-call state are held in memory on the
backend instance. Keep the Cloud Run maximum instance count at one unless
signaling state is moved to a shared store. STUN enables direct connections
when network NAT allows them; restrictive mobile or corporate networks may
also require a publicly reachable TURN service configured with
`VOIP_TURN_URLS` and `VOIP_TURN_SHARED_SECRET`.

Cloud Run must allow unauthenticated network access because the Android app
authenticates at the backend with its bearer token. The `/health` route is
public; application APIs continue to enforce backend-token authentication.

Get the deployed HTTPS URL and set it as the backend's public base URL:

```powershell
$serviceUrl = gcloud run services describe unis-backend `
  --region us-central1 `
  --project YOUR_PROJECT_ID `
  --format "value(status.url)"

gcloud run services update unis-backend `
  --region us-central1 `
  --project YOUR_PROJECT_ID `
  --update-env-vars "PUBLIC_BASE_URL=$serviceUrl"
```

Verify it responds:

```powershell
Invoke-RestMethod "$serviceUrl/health"
```

Set the Android build's default HTTPS backend URL to `$serviceUrl`. Configure
`UNIS_APP_CLIENT_TOKEN` for release builds using the HMAC-derived app-client
credential; never package the administrator token from Secret Manager in the
APK. The app requires no local PC server or LAN connection.

## Runtime notes

- Cloud Run scales to zero by default. The first request after an idle period
  can incur a container cold start; setting a minimum instance reduces that
  delay but may incur ongoing charges.
- SQLite AI request history, chat messages, and temporary-token files are
  stored on the container's ephemeral filesystem. They do not survive instance
  replacement or scale-to-zero, and separate instances do not share a database.
  Do not use this local SQLite history as durable Cloud Run storage; configure a
  suitable persistent database before relying on request history after deploy.
- Online AI still requires a Gemini key with active quota. When Gemini is
  unavailable or rate-limited, the API reports that failure; it does not wait
  for or fall back to a local model.
