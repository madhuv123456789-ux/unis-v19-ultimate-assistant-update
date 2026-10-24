# UNIS Play Store Release Checklist

## Verified status
- Backend regression suite: 72 passed, 0 failed
- Android debug build: BUILD SUCCESSFUL
- Security hardening: placeholder/example tokens removed from active config and guarded against accidental reuse

## 1. Production secrets and environment
Before uploading, make sure the following are set in a secure local environment or CI secret store and are not committed to source control:

- BACKEND_TOKEN
- GEMINI_API_KEY or your chosen production AI provider credentials
- PUBLIC_BASE_URL (HTTPS only, production hostname)
- CORS_ORIGINS (HTTPS only, production origins)
- UNIS_APP_CLIENT_TOKEN for release builds
- UNIS_RELEASE_KEYSTORE
- UNIS_RELEASE_STORE_PASSWORD
- UNIS_RELEASE_KEY_ALIAS
- UNIS_RELEASE_KEY_PASSWORD

Recommended production rules:
- never use localhost, private IPs, or example.com values in the Play Store build
- never commit .env files or secret-bearing JSON files
- keep all tokens in Android build environment variables or a secured secret manager

## 2. Release signing
Create and securely store a release keystore before publishing.

Required variables for release build:
- UNIS_RELEASE_KEYSTORE
- UNIS_RELEASE_STORE_PASSWORD
- UNIS_RELEASE_KEY_ALIAS
- UNIS_RELEASE_KEY_PASSWORD

Build command:
- gradlew.bat bundleRelease

Check:
- app is signed with a valid upload key
- version code is incremented for each release
- version name matches the store listing

## 3. Permission review
Review every Android permission in [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml) and keep only what is necessary for the user-facing feature.

Required or commonly justified permissions:
- RECORD_AUDIO
- INTERNET
- ACCESS_NETWORK_STATE
- CAMERA (only if vision or camera features are enabled)
- POST_NOTIFICATIONS
- FOREGROUND_SERVICE / FOREGROUND_SERVICE_MICROPHONE
- SYSTEM_ALERT_WINDOW (only if overlay bubble is a real app feature)

Permissions that need extra justification and should be removed if not essential:
- READ_CONTACTS
- READ_SMS
- READ_CALL_LOG
- CALL_PHONE
- ANSWER_PHONE_CALLS
- READ_PHONE_STATE

Important: if the app does not truly need contact, SMS, or call-log access for its release features, remove those permissions before submission. Play Store review will ask for a clear use-case explanation.

## 4. Privacy policy and data safety
Prepare a privacy policy URL that explains:
- microphone access for voice input
- optional contact/call log use if enabled
- AI request sending to backend provider
- network usage and remote AI processing
- local logging and audit retention policy
- retention period for chat or analytics data

Data safety summary should reflect:
- voice input is processed for AI assistance
- no secret or credential storage in app binary
- request data is sent only to the configured backend/AI provider
- no hidden bulk data collection beyond required app functionality

## 5. Network and backend configuration
The backend should run only on HTTPS in production.

Required checks:
- PUBLIC_BASE_URL uses https://
- CORS_ORIGINS use only HTTPS origins
- no localhost or 192.168.x.x addresses in production config
- app uses secure backend token exchange and not a raw admin secret in app code
- the backend enforces auth for sensitive routes

## 6. App listing and store metadata
Prepare the final store listing:
- app name
- short description
- full description
- category
- content rating
- privacy policy URL
- support email or contact link
- screenshots and feature graphics
- target audience and age rating

## 7. Final upload checklist
- release keystore configured and backed up
- production backend host verified
- production secrets stored securely
- HTTPS backend configured
- permissions minimized and justified
- privacy policy published
- screenshots complete and approved
- app bundle generated and uploaded
- store listing text reviewed
- testing completed on a real Android device

## 8. Recommended final command sequence
1. Set release environment variables in a secure shell or CI runner
2. run gradlew.bat bundleRelease
3. verify signed AAB exists
4. upload to Play Console
5. validate Play Store policy warnings before publishing

## 9. Minimal production template
Use this as a production reference only, never as committed source values.

```env
BACKEND_TOKEN=your_real_backend_token
GEMINI_API_KEY=your_real_gemini_key
PUBLIC_BASE_URL=https://your-production-domain.example
CORS_ORIGINS=https://your-production-domain.example
AI_TIMEOUT_MS=60000
RATE_LIMIT_MAX=30
```

## 10. Final recommendation
The project is now in good release shape. The remaining work is operational and store-facing rather than code-breaking: final signing, production secret injection, permission justification, privacy policy, and final upload review.
