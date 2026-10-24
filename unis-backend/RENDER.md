# Deploy the UNIS backend to Render

The repository includes a Render Blueprint at [`../render.yaml`](../render.yaml).
It creates the Node backend from the existing Dockerfile, runs the public
`/health` check, and leaves backend and provider tokens as dashboard secrets.

## Create the demo service

1. Sign in to Render and connect this GitHub repository. Account creation,
   email verification, and GitHub authorization must be completed by you; do
   not share passwords, recovery codes, or access tokens in chat.
2. In the Render dashboard choose **New → Blueprint**, select this repository,
   and apply `render.yaml` from the repository root. Select **Free demo** if
   offered for the account.
3. Provide a unique random `BACKEND_TOKEN` of at least 32 characters when
   prompted. Configure at least one AI provider secret: `GEMINI_API_KEY`,
   `CLOUDFLARE_AI_API_TOKEN` and `CLOUDFLARE_AI_ACCOUNT_ID`, or the Azure
   endpoint, deployment, and key. Leave unused provider credentials unset.
   Keep these secrets in Render; never commit them or add them to workflow
   logs.
4. Wait for deployment and copy the service's HTTPS `onrender.com` URL from
   the Render dashboard. The backend uses Render's `RENDER_EXTERNAL_URL` for
   generated signed image-preview URLs unless `PUBLIC_BASE_URL` is set
   explicitly. If using a custom domain, set `PUBLIC_BASE_URL` to that HTTPS
   origin in the service's Environment settings.
5. Verify `https://YOUR-SERVICE.onrender.com/health` returns
   `{"ok":true,"service":"UNIS backend"}`.

Render automatically builds and deploys changes from the connected branch.
The separate Oracle workflow does not deploy to Render.

## Configure an Android build

The Android app defaults to the existing production backend hostname. To use
this Render service, build the app with the matching HTTPS URL and the same
backend token stored in Render:

```powershell
$env:UNIS_BACKEND_URL = "https://YOUR-SERVICE.onrender.com"
# Set BACKEND_TOKEN in this process from a trusted local secret store.
.\gradlew.bat :app:assembleDebug
Remove-Item Env:BACKEND_TOKEN
Remove-Item Env:UNIS_BACKEND_URL
```

For a release APK, configure the project's normal release signing variables
and run `:app:assembleRelease`. Gradle derives the app-client token; the
administrator token is not embedded in the APK. Keep the build environment
private. Install the resulting app and verify it reaches the Render service.

## Free-tier limits

The free web service can sleep after inactivity and take time to wake on the
next request. Its filesystem is ephemeral: local SQLite audit history and
other files may be lost on restart or redeploy. Render's free plan does not
provide a persistent disk. This is suitable for a demo, not durable storage or
an always-on production backend. For persistent data and dependable uptime,
select a paid Render instance and configure a persistent disk mounted at
`/app/data`; paid plans can incur charges. Do not enable billing without
reviewing Render's current prices and confirming the plan yourself.
