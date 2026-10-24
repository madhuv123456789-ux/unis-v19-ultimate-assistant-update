# UNIS API Server

This folder is the standalone launch entry point for the shared UNIS backend.
It reuses `../unis-backend/server.js`, so authentication, rate limiting, and route handlers stay in one place.

## Start

```powershell
$env:PORT = "8080"
node .\server.js
```

Health check:

```powershell
Invoke-RestMethod http://localhost:8080/health
```

## Endpoints

- `POST /api/chat` - authenticated chat requests
- `POST /api/chat/stream` - authenticated streaming chat requests using Server-Sent Events
- `WS /ws/chat?token=...` - authenticated realtime live chat
- `GET /api/conversations` - authenticated conversation list
- `POST /api/conversations` - authenticated conversation creation
- `POST /api/generate/image` - authenticated image-generation contract
- `POST /api/generate/video` - authenticated asynchronous video task creation
- `GET /api/generate/video/:taskId` - authenticated video task polling
- `POST /api/vision` - authenticated image analysis contract

The image and video routes return `503 MEDIA_PROVIDER_NOT_CONFIGURED` until a media provider is configured. The Android debug build may use `http://10.0.2.2:8080` for this loopback-only development server. Release builds must use an HTTPS backend URL configured in the app, with TLS terminated by a reverse proxy or tunnel.

Streaming chat accepts the same JSON payload as `/api/chat`:

```json
{
	"message": "Hello",
	"history": [{ "role": "user", "text": "Earlier question" }],
	"sessionId": "optional-session-id",
	"webSearch": false
}
```

The response is `text/event-stream` with JSON events:

```text
event: chunk
data: {"type":"chunk","text":"Hello","sessionId":"..."}

event: done
data: {"type":"done","text":"Hello there!","sessionId":"..."}
```

Provider failures are sent as an `error` event after the stream opens; authentication and payload validation errors remain normal JSON HTTP errors.

## Live WebSocket Chat

Connect with the backend token in the query string or the WebSocket upgrade `Authorization` header:

```text
wss://localhost:8080/ws/chat?token=YOUR_BACKEND_TOKEN
```

The server sends a `ready` message after connection. Send JSON messages such as:

```json
{
	"message": "Hello live clients",
	"sender": "web-client",
	"sessionId": "session-1"
}
```

Each accepted message is assigned an ID and timestamp, appended to `unis-backend/live_chat_messages.jsonl`, and broadcast to every connected client as a JSON message. Invalid payloads receive a JSON `error` message. Closed or errored clients are removed from the broadcast set.

## Video Generation Tasks

Create a task:

```http
POST /api/generate/video
Authorization: Bearer YOUR_BACKEND_TOKEN
Content-Type: application/json
```

```json
{ "prompt": "A cinematic ocean sunset" }
```

The initial response is `202 Accepted`:

```json
{
	"taskId": "...",
	"status": "pending",
	"statusUrl": "https://localhost:8080/api/generate/video/..."
}
```

Poll `statusUrl` until `status` is `completed` or `failed`. Completed tasks include `videoUrl`; failed tasks include `error` and `code`. Configure `VIDEO_PROVIDER_URL` and optionally `VIDEO_PROVIDER_TOKEN` for a real provider. Without a provider, the task completes its lifecycle as `failed` with `MEDIA_PROVIDER_NOT_CONFIGURED` rather than returning fake media.
