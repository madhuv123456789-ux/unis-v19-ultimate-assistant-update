# UNIS local SIP call screening

This is a separate, local call path for a Linux server or Raspberry Pi running
Asterisk. It does not run inside the Android APK and cannot screen ordinary SIM
calls by itself. A SIP trunk (or carrier forwarding to a SIP number) must route
the call into Asterisk. Asterisk answers the call and sends its audio to this
Python service over local RTP.

The service keeps call audio and transcripts in memory, uses local
`faster-whisper` for speech transcription and automatic language detection,
local Ollama for collecting the caller's name and purpose, and the Piper CLI
for spoken replies. `PIPER_VOICE_MAP` can select installed Piper voices by
detected language; caller-facing status prompts are translated by the local
LLM. It creates a local approval card with the caller's details.
Accept calls the configured Asterisk owner endpoint and joins it to the caller;
reject or a 45-second timeout ends the call. The owner can open the approval
page in a browser on the same machine or trusted LAN, including an Android
browser. The page must remain open to see the prompt; this initial version does
not create an Android system notification or connect to the app's existing
Twilio approval UI.

No Twilio credentials, cloud speech services, or remote LLM providers are used
by this Python service. Ollama is restricted to a loopback URL. Provision all
model files before starting; the service does not download models during a
call. Audio packets are processed in memory and are not recorded to disk.
Temporary Piper WAV output is deleted after conversion to 8 kHz G.711 mu-law.

## Requirements

- Linux (Ubuntu 22.04+ recommended), Python 3.11 or 3.12, Asterisk with ARI and
  `chan_pjsip`, and a configured SIP trunk.
- Ollama running locally with the selected model already pulled, for example
  `ollama pull qwen2.5:3b`.
- A local faster-whisper model directory and a Piper voice `.onnx` file.
- Asterisk `externalMedia` support (Asterisk 20+ recommended). Keep Asterisk
  and this service on the same host so RTP can stay on loopback.
- Network access to the SIP trunk and the owner's PJSIP endpoint. SIP and
  provider usage may be chargeable.

## Install

1. Merge the Asterisk ARI and HTTP settings from the example snippets into
   your existing configuration. Do not replace an existing production
   `ari.conf`, `http.conf`, or dialplan:

   ```sh
   sudoedit /etc/asterisk/ari.conf
   sudoedit /etc/asterisk/http.conf
   sudoedit /etc/asterisk/extensions.conf
   ```

   Replace the ARI password placeholder with a long random value and use the
   same value for `ARI_PASSWORD` below. Keep the ARI HTTP listener bound to
   loopback. Configure the inbound PJSIP trunk context to
   `from-sip-trunk-unis` and set its incoming context accordingly; configure
   the owner PJSIP endpoint used by `OWNER_ENDPOINT` so Asterisk can originate
   an outbound call to the owner's registered phone. Asterisk's example files are snippets: merge them into
   your existing configuration rather than overwriting a working PBX setup.

   The incoming dialplan must invoke:

   ```asterisk
   same => n,Stasis(unis-local-screening)
   same => n,Playback(vm-nobodyavail)
   same => n,Hangup()
   ```

   `Playback(vm-nobodyavail)` is the fail-closed fallback if the Python service
   is unavailable or at its call limit. Do not route emergency calls through
   this screening path.

2. Create a dedicated account and virtual environment. Install a Piper binary
   and voice model using the upstream installation instructions, then install
   the Python requirements:

   ```sh
   sudo useradd --system --home /opt/unis --create-home unis-call-screening
   sudo mkdir -p /opt/unis/local-call-screening /opt/unis/models
   sudo python3 -m venv /opt/unis/venv
   cd /path/to/repository/local-call-screening
   sudo /opt/unis/venv/bin/pip install -r requirements.txt
   ```

   Place a previously downloaded faster-whisper model directory under
   `/opt/unis/models/faster-whisper-small`. Set `WHISPER_MODEL` to that local
   directory. Place the Piper voice file at the configured model path. Pull
   Ollama's selected model before disconnecting the host from the internet.
   For multilingual spoken replies, install local Piper voices and map their
   language codes in `PIPER_VOICE_MAP`. The first successful call lazily loads
   Whisper into memory.

3. Copy `.env.example` to `/etc/unis/local-call-screening.env` and configure
   the local paths, ARI credentials, owner endpoint, and a unique owner token
   of at least 32 characters. Restrict the file:

   ```sh
   sudo install -d -m 0750 -o root -g unis-call-screening /etc/unis
   sudo chown root:unis-call-screening /etc/unis/local-call-screening.env
   sudo chmod 0640 /etc/unis/local-call-screening.env
   ```

   Ensure the service account can read the model directories and the Piper
   executable. Before enabling the service, verify that Asterisk and Ollama
   start locally and that `OLLAMA_MODEL` has been pulled.

4. Install and start the systemd service:

   ```sh
   sudo cp unis-local-call-screening.service /etc/systemd/system/
   sudo systemctl daemon-reload
   sudo systemctl enable --now unis-local-call-screening
   sudo journalctl -u unis-local-call-screening -f
   ```

## Local approval UI

By default the UI binds only to `127.0.0.1:8765`. On the owner device, use an
SSH tunnel:

```sh
ssh -L 8765:127.0.0.1:8765 user@YOUR_PBX_HOST
```

Then open `http://127.0.0.1:8765` and enter the configured `OWNER_TOKEN`.

To open the dashboard directly from an Android browser on the same trusted
LAN, set `HTTP_HOST=0.0.0.0`, `ALLOW_NETWORK_CLIENTS=true`, and configure
`HTTP_TLS_CERT` and `HTTP_TLS_KEY` for a certificate trusted by that device.
Install the issuing CA on Android if using a private certificate. Do not expose
the HTTP approval service to the public internet or use plain HTTP on a LAN:
the approval token and caller details require TLS in transit. Revoke and
replace the owner token if it is lost.

## Operational checks

- Test with an internal SIP extension before pointing a carrier trunk at the
  dialplan. Verify the opening disclosure, name/purpose questions, detected
  language, summary, owner ringing, accept, reject, timeout, and service-down
  fallback.
- Configure the owner endpoint to ring the intended phone; keep it separate
  from the inbound trunk route to prevent call-forwarding loops.
- Monitor `journalctl` and Asterisk logs. Service work is asynchronous; model
  inference runs off the event loop, call slots are bounded by `MAX_CALLS`, and
  the local web UI does not share the audio-processing task.
- This first version supports G.711 mu-law RTP at 8 kHz. Set the Asterisk
  external media path to ulaw and disable direct media on the trunk endpoint.
- On model, TTS, RTP, or approval failures the caller is not silently connected:
  the call is ended and the service logs the failure without logging transcripts.
- The browser dashboard is the local approval surface. A LAN dashboard is not
  equivalent to a native Android notification; system notifications require a
  separately configured Android foreground client.
- With the sample dialplan, accepting rings `OWNER_ENDPOINT`; the app joins
  the owner channel and caller only after the owner answers. A rejection or
  timeout hangs up the screened call.

The Android application and the optional Node/Twilio integration are not
modified or automatically disabled by installing this service. Switch the SIP
trunk to the Asterisk dialplan only after the local screening flow has passed
your call tests; do not leave the same number routed to two screening systems.
