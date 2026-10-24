# UNIS Backend

Standalone Node 22+ service for the Android app. Cloudflare Workers AI is the
preferred online text/chat provider when its account ID and API token are
configured. Azure AI Foundry and Gemini remain optional providers. Ollama and
LM Studio can instead handle chat locally when selected. If the selected
provider is unavailable or rate-limited, the API reports that failure
explicitly unless the optional Gemini fallback is enabled.

## Setup

```powershell
npm.cmd ci
```

Copy `.env.example` to `.env` and set `BACKEND_TOKEN`. To use Cloudflare
Workers AI, run `.\configure-cloudflare-ai.ps1` in this directory. It prompts
for the Cloudflare account ID, model ID, and API token (hidden); it validates
the account token's active status using Cloudflare's account-scoped token
verification endpoint, without making an AI inference request, then saves
credentials only after token verification succeeds. This allows token rotation
even when inference is rate-limited. The API token is stored only in the
ignored server `.env` file; never send or commit it. Create an account API
token with **Workers AI - Read** and **Workers AI - Edit** permissions for the
correct account. Workers AI includes a daily free allocation; paid usage and
model eligibility depend on the Cloudflare plan and chosen model.

When complete Cloudflare settings are present, Cloudflare Workers AI takes
priority over Azure AI Foundry and Gemini. Azure and Gemini setup alternatives
are documented below.
Set `AI_PRIMARY_PROVIDER=gemini` to prefer Gemini while Workers AI is rate
limited; Cloudflare credentials remain configured, and removing this override
restores the normal provider priority.

### Local AI on the PC

To keep chat prompts on the PC, install Ollama, download the configured model
(for example, `ollama pull llama3`), and set `LOCAL_AI_PROVIDER=ollama` in the
backend `.env`. The backend connects only to Ollama's loopback URL
(`http://127.0.0.1:11434`); do not expose Ollama's port publicly. Run this
backend on the PC and point the Cloudflare Tunnel hostname at the backend port.
The authenticated `/api/ai/health` endpoint reports local model reachability
and whether the configured model is installed. Chat uses the selected local
provider, and a local-provider failure is returned explicitly rather than
silently sending the prompt to Gemini.

To enable UNIS-to-UNIS call signaling on this backend, set
`VOIP_ENABLED=true` in its `.env` and restart the backend. This is disabled by
default; without it, `/ws/voip` is not registered.

### Local Wi-Fi UNIS calls (keep Cloudflare enabled)

The normal HTTPS listener can stay bound to `127.0.0.1` for the existing
Cloudflare Tunnel. An optional second listener exposes the same authenticated
VoIP signaling service only on one private Wi-Fi IPv4 address:

```dotenv
VOIP_ENABLED=true
LOCAL_CALLS_ENABLED=true
LOCAL_CALLS_HOST=192.168.1.20
LOCAL_CALLS_PORT=8080
```

Replace `192.168.1.20` with the PC's current Wi-Fi IPv4 address. Leave the
existing `PORT`, `BIND_HOST`, HTTPS settings, and Cloudflare Tunnel unchanged.
Restart the backend, then verify `http://192.168.1.20:8080/health` is reachable
from both phones on the same Wi-Fi. The local listener accepts only private
IPv4 bind addresses and requires the existing backend authentication token.
Alternatively, after confirming `VOIP_ENABLED=true` and a real backend token
are already set, run `.\configure-local-calls.ps1` from an elevated PowerShell
window. It detects the Wi-Fi address, updates only the three local-call values,
and adds the private-profile firewall rule; it refuses to open the port while
the current Wi-Fi is marked Public.

On Windows, mark only a trusted home network as **Private**. In an elevated
PowerShell window, add a firewall rule scoped to that host and the local subnet:

```powershell
$wifiIp = "192.168.1.20"
New-NetFirewallRule `
  -DisplayName "UNIS local Wi-Fi calls" `
  -Direction Inbound `
  -Action Allow `
  -Protocol TCP `
  -LocalAddress $wifiIp `
  -LocalPort 8080 `
  -RemoteAddress LocalSubnet `
  -Profile Private
```

In each phone's **Local AI Call Handling** screen, enter
`http://192.168.1.20:8080` under **Optional local Wi-Fi calling server** and
choose **Test and use local Wi-Fi for UNIS calls**. Use the same address on
both phones. Clear local mode with **Use Cloudflare for UNIS calls**; the
Cloudflare backend remains the default and its tunnel does not need to be
reconfigured.

Local signaling uses HTTP, so the app accepts it only for numeric private
IPv4 backend addresses. The bearer credential is visible to devices able to
monitor that Wi-Fi network. Use a trusted WPA2/WPA3 network only, keep the
firewall rule scoped to `LocalSubnet`, and do not enable local mode on public
Wi-Fi. The local listener supplies no external STUN/TURN service; local calls
use direct WebRTC host candidates between devices and will not work across
different networks or Wi-Fi client isolation. Cloudflare signaling retains its
separate existing ICE configuration. This listener does not relay audio.

This local-PC configuration cannot run from Railway: `127.0.0.1` inside a
Railway container refers to that container, not the PC. Leave
`LOCAL_AI_PROVIDER=none` on Railway unless Ollama is running inside the same
private service environment. Live voice, image generation, and other Gemini
specific endpoints remain separate from local text chat.

Browser origins must be explicitly listed in `CORS_ORIGINS`; an unset list
denies cross-origin browser requests.
The default Workers AI model is
`@cf/meta/llama-3.3-70b-instruct-fp8-fast`; override it with
`CLOUDFLARE_AI_MODEL` if needed. If Workers AI is not configured, Azure
Foundry is used when all Azure settings are set; otherwise Gemini is used
when `GEMINI_API_KEY` is available.

To use Gemini only when the configured Cloudflare or Azure provider is
rate-limited or unavailable, configure a valid `GEMINI_API_KEY` and explicitly
set `GEMINI_FALLBACK_ON_PROVIDER_FAILURE=true`. This sends the affected chat
prompt and conversation history to Google Gemini and may incur usage or charges
under Google's applicable plan. The default is `false`; without the key and
explicit opt-in, requests continue to use the configured primary provider and
existing local fallback behavior.

To configure Gemini instead, create a Gemini API key in
[Google AI Studio](https://aistudio.google.com/app/apikey), then run
`.\configure-gemini-ai.ps1`. The script reads the key through a hidden prompt,
tests a small model request, and only then stores the key in the ignored
backend `.env`; after validating the key it also enables Gemini fallback.
A GitHub API token is not a Gemini API key and cannot be used for AI requests.

Create a Microsoft Foundry project, deploy a chat-completion model, and copy
the Azure OpenAI-compatible resource endpoint and deployment name from that
deployment. Set these values and the API key on the server, then restart the
backend. Azure deployment setup is documented in the
[Microsoft Foundry quickstart](https://learn.microsoft.com/en-us/azure/foundry/tutorials/quickstart-create-foundry-resources)
and [chat completions guide](https://learn.microsoft.com/en-us/azure/foundry/openai/how-to/chatgpt).

## Managed Android backend

For a backend independent of a PC, deploy to [Google Cloud Run](./CLOUD_RUN.md).
For a Render demo deployment, follow the [Render guide](./RENDER.md) and use
the repository-root `render.yaml` Blueprint. Render account sign-in and
GitHub authorization must be completed by the account owner.
To self-host on an Oracle Cloud Ampere A1 Always Free VM, see the
[Oracle Cloud VPS setup and deployment guide](./ORACLE_CLOUD.md). It includes
an Ubuntu ARM64 bootstrap script and a GitHub Actions deployment workflow.
For a staged Mumbai Compute Engine origin behind Cloudflare Tunnel, follow the
[India origin migration guide](./infra/india/README.md). It validates a
separate hostname and does not change production DNS until an explicit
cutover.

## Deploy to Railway

This repository includes a Railway config that builds this directory with its
Dockerfile and checks `/health`. In Railway, create a project from the GitHub
repository and set the service's **Root Directory** to `/unis-backend`.
Generate a public domain for the service, then add these variables in Railway's
service Variables tab:

- `BACKEND_TOKEN`: a new random secret of at least 32 characters. Keep it private.
- `PUBLIC_BASE_URL`: the generated public HTTPS domain, with no trailing slash.
- One AI provider: `GEMINI_API_KEY`, or both
  `CLOUDFLARE_AI_ACCOUNT_ID` and `CLOUDFLARE_AI_API_TOKEN`, or all required
  Azure AI Foundry variables (`AZURE_AI_ENDPOINT`, `AZURE_AI_DEPLOYMENT`, and
  `AZURE_AI_API_KEY`).

Railway supplies `PORT`; the included Dockerfile binds to `0.0.0.0`. Do not set
`LOCAL_LAN_HTTP=true` in Railway. After deployment, verify the public
`/health` endpoint returns `{"ok":true,"service":"UNIS backend"}`. Configure the
Android app with the generated HTTPS backend URL and the restricted app-client
token derived from the same `BACKEND_TOKEN`. Android builds derive this value
automatically from the ignored `unis-backend/.env` file or from
`UNIS_APP_CLIENT_TOKEN`; never embed the administrator `BACKEND_TOKEN` or AI
provider keys in the APK. Do not put provider or backend secrets in GitHub,
this README, or app source.

To retain the AI audit database across Railway redeployments, add a Railway
volume mounted at `/app/data`; otherwise, audit data on the container's
filesystem is ephemeral.

## Optional Twilio AI receptionist

This is a server-based call-forwarding path, not fully on-device processing.
It does not answer ordinary SIM calls directly; carrier forwarding must route
them to the Twilio number.
Callers dial the Twilio number, hear the UNIS AI disclosure, and tell the
assistant their name and reason for calling in separate prompts. UNIS includes
the caller's name, number, and reason in an Accept/Reject push notification to
registered UNIS Android devices, then holds the caller in a private conference.
Accepting rings the owner's configured phone and joins it to the caller.
Rejecting, missing the notification, or failing to deliver it sends the caller
to a speech message prompt; the caller's name, number, reason, and message are
sent to the app when push delivery is available. If the owner does not answer
the callback, the caller is also offered message capture.

Configure these backend variables privately in `.env` or the deployment's
secret manager; never put Twilio credentials or the Firebase service-account
key in the Android app or source control:

- `TWILIO_VOICE_ENABLED=true`
- `TWILIO_LIVE_STREAMING_ENABLED=true` to enable the optional Gemini Live
  Media Streams endpoint
- `TWILIO_ACCOUNT_SID` and `TWILIO_AUTH_TOKEN`
- `TWILIO_VOICE_NUMBER` (the purchased Twilio number, in E.164 format)
- `UNIS_OWNER_PHONE_NUMBER` (the owner's mobile number, in E.164 format)
- `PUBLIC_BASE_URL` (the publicly reachable HTTPS backend URL)
- `TWILIO_OWNER_APP_TOKEN` (a separate private random token of at least 32
  characters; enter it only in the owner's UNIS assistant settings)
- `TWILIO_VOICE_STORAGE_KEY` (a private random key of at least 32 characters;
  keep it stable to decrypt the persisted caller-message inbox)
- `FIREBASE_SERVICE_ACCOUNT_PATH` (private service-account JSON file used by
  Firebase Admin on the backend)
- At least one configured online AI provider described above.

Create a Firebase project and register Android package `com.unis.assistant`.
Set `FIREBASE_ANDROID_API_KEY`, `FIREBASE_ANDROID_APP_ID`,
`FIREBASE_PROJECT_ID`, and `FIREBASE_SENDER_ID` in the build environment or
backend `.env` before building the app. These are Firebase client configuration
values, not service-account credentials. The app registers its FCM token with
the backend using `TWILIO_OWNER_APP_TOKEN`, stored in Android Keystore-backed
encrypted preferences. This owner-specific credential is separate from the
shared app-client token so another UNIS install cannot register a device,
access caller messages, or decide calls. Open UNIS's assistant settings from
the Android digital-assistant settings screen to enter the token.

Set the Twilio number's incoming voice webhook to
`https://YOUR_BACKEND/api/twilio/voice/incoming` using HTTP POST. The backend
validates Twilio signatures and keeps the feature disabled until Twilio,
Firebase Admin, owner phone, public HTTPS URL, and an AI provider are
configured. `GET /api/twilio/voice/health` reports readiness, missing
configuration variable names, and the current interaction mode without
returning secret values. The current Twilio call flow is turn-based speech
gather by default. To use continuous bidirectional audio, set
`TWILIO_LIVE_STREAMING_ENABLED=true`, configure `GEMINI_API_KEY`, and set the
Twilio number's incoming voice webhook to
`https://YOUR_BACKEND/api/twilio/voice/streaming` using HTTP POST. That route
bridges Twilio's 8 kHz G.711 μ-law Media Stream to Gemini Live PCM audio and
streams the assistant's speech back to the caller. The existing `/incoming`
route remains available for the owner-approval and message-taking workflow;
the streaming route is a direct AI conversation and does not use that
owner-approval flow. Check `streamingReady` and `streamingMissingConfiguration`
in the health response before switching the Twilio webhook.
The owner must allow UNIS notifications on Android for owner-approval calls.

Keep Twilio credentials and the Firebase service-account file in the backend's
secret manager. Configure the Firebase service-account file with access limited
to the backend process, outside the repository. Never paste either credential
into chat, commit it, or embed it in an APK.

To have ordinary mobile calls reach this assistant, your carrier must support
forwarding calls to the Twilio voice number. Confirm forwarding availability
and charges with your carrier before enabling forwarding; the app cannot
configure carrier forwarding itself. Test the complete flow with a trusted
caller and verify that the owner callback does not create a forwarding loop.

Run a full test call after deployment, including owner approval and rejection.
Twilio number rental, inbound/outbound minutes, speech recognition, and AI
provider usage can incur charges. The AI greeting discloses that the caller is
speaking with an automated assistant. Caller audio is not recorded; Twilio
speech recognition transcripts are used to route the call and deliver a
message. Pending call details are held in short-lived encrypted Twilio
voice-session state, while message notifications are sent through FCM.
Store `BACKEND_TOKEN` and the selected AI provider API key in Secret Manager.
Configure `AZURE_AI_ENDPOINT`, `AZURE_AI_DEPLOYMENT`, and
`AZURE_AI_API_VERSION` as non-secret environment variables for Azure. Configure
the deployed HTTPS URL in the Android build. The Android build derives its
app-client credential from the local backend `BACKEND_TOKEN`; release builds
must receive the same derived credential as `UNIS_APP_CLIENT_TOKEN`. The
administrator token and AI provider key must never be embedded in the APK.

For local development only:

```powershell
node .\server.js
```

The public root URL serves a small service page; `/health` is the machine-readable
health check. The catch-all `http_status:404` rule belongs in the Cloudflare
Tunnel configuration and should remain after the `unis.unis-assistant.in`
hostname rule.

The authenticated `GET /api/ai/health` endpoint reports the selected provider
configuration and, when a local provider is selected, its loopback model
reachability and installed-model status.
Workers AI currently handles text orchestration and chat routes. Gemini-only
online chat, vision, image generation, and live-audio routes are not redirected
to a local text deployment.

## Full-duplex live voice

The Android Live mode uses the authenticated `/ws/live-audio` WebSocket. The
phone streams 16 kHz mono PCM microphone frames while concurrently receiving
24 kHz mono PCM speech and interim/final transcripts. Gemini Live provides
streaming speech recognition, response generation, and speech synthesis;
configure `GEMINI_API_KEY` on the backend. It defaults to `gemini-3.8-live`;
override `GEMINI_LIVE_MODEL` only with a model currently supported by the
[Gemini Live API](https://ai.google.dev/gemini-api/docs/live-api/get-started-sdk).
When the user enables the Live camera, the same authenticated connection also
forwards JPEG snapshots as video input (at most one frame per second, limited
to 128 KiB per frame). Gemini can use those frames to answer spoken questions
about objects and surroundings. Camera frames are not stored by this service.

Android enables platform Acoustic Echo Canceller and Noise Suppressor effects
when available, and runs a local adaptive energy-based voice activity detector
to flush queued assistant audio as soon as the user interrupts. Gemini's server
voice activity detection uses short speech padding and silence windows and
interrupts its current response on new user speech. The operating system's
microphone privacy indicator remains visible and is not suppressed.

Set `LIVE_AUDIO_MAX_SESSIONS` to cap concurrent live connections (default 20,
maximum 100). Deploy the backend before using the updated Android Live mode.
The app-client token is authenticated at WebSocket upgrade; Gemini credentials
stay on the backend and are never sent to the device.

## Image search previews

Authenticated `GET /api/search/images?q=...` searches Wikimedia Commons. Image
preview URLs are served through `/api/search/image` using per-URL signatures,
so Android WebView does not need to fetch Wikimedia directly. The proxy accepts
only signed HTTPS URLs on Wikimedia's image hosts, follows only same-provider
redirects, and limits preview downloads to 8 MiB. Deploy backend changes before
expecting existing app installations to use the proxy.

## Local AI request history

Authenticated AI requests, responses, status codes, and durations are saved to
a local SQLite database at `unis-backend/data/ai_audit.sqlite` by default.
Set `AI_AUDIT_DB_PATH` to choose another path. The database retains records for
30 days and removes expired rows automatically. If the database cannot save an
incoming request, the backend returns an error without sending it to Gemini.

Review the latest records with the administrator backend token:

```powershell
$headers = @{ Authorization = "Bearer $env:BACKEND_TOKEN" }
Invoke-RestMethod "https://localhost:443/api/admin/ai-requests?limit=50" `
  -Headers $headers
```

The review endpoint accepts `limit` (1-100) and an optional `before` timestamp
for older records. It requires the full administrator backend token, not an
Android app token. Authentication headers and secret-like fields are redacted;
inline image data is omitted. Prompts and replies may still contain personal
information, so restrict access to the server and database file, and do not
commit or share the database.

Run backend tests with:

```powershell
npm.cmd test
```

## Public network security

The Android app connects to the deployed backend over public HTTPS. Keep the
backend firewall narrowly scoped:

- Allow inbound TCP `443` only at the managed HTTPS service or reverse proxy.
- Do not expose a development Node process or private model service publicly.
- Allow outbound HTTPS only to the required AI provider and update services.
- Keep `BACKEND_TOKEN` and `GEMINI_API_KEY` in the server's secret manager.
- Use rate limiting at both the proxy and Node server.
- The SQLite audit database contains user prompts and replies; protect it as
  sensitive data and maintain secure backups if needed.

Carrier NAT and public cellular networks normally block unsolicited inbound
connections. The Android app initiates outbound HTTPS requests and does not
need to accept inbound connections.
