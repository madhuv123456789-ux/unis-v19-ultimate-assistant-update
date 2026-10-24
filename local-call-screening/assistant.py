#!/usr/bin/env python3
"""Local Asterisk ARI call screener with on-device speech and language models."""

from __future__ import annotations

import asyncio
import contextlib
import dataclasses
import io
import ipaddress
import json
import logging
import math
import os
import re
import secrets
import signal
import ssl
import struct
import tempfile
import time
import wave
from pathlib import Path
from typing import Any
from urllib.parse import urlencode, urlparse, urlunparse

import aiohttp
from aiohttp import web

LOG = logging.getLogger("unis.call_screening")
ARI_APP = "unis-local-screening"
RTP_HEADER = struct.Struct("!BBHII")
ULAW_RATE = 8000
FRAME_MS = 20
FRAME_BYTES = ULAW_RATE * FRAME_MS // 1000
SILENCE_FRAMES = 34
MIN_SPEECH_FRAMES = 12
MAX_UTTERANCE_FRAMES = 900


def setting(name: str, default: str = "") -> str:
    return os.environ.get(name, default).strip()


@dataclasses.dataclass(frozen=True)
class Config:
    ari_url: str
    ari_user: str
    ari_password: str
    ari_app: str
    owner_endpoint: str
    media_host: str
    http_host: str
    http_port: int
    tls_cert: str
    tls_key: str
    owner_token: str
    ollama_url: str
    ollama_model: str
    whisper_model: str
    whisper_device: str
    whisper_compute_type: str
    piper_binary: str
    piper_model: str
    piper_voice_map: dict[str, str]
    call_timeout_seconds: int
    max_calls: int
    allow_network_clients: bool

    @classmethod
    def from_env(cls) -> "Config":
        config = cls(
            ari_url=setting("ARI_URL", "http://127.0.0.1:8088/ari").rstrip("/"),
            ari_user=setting("ARI_USER"),
            ari_password=setting("ARI_PASSWORD"),
            ari_app=setting("ARI_APP", ARI_APP),
            owner_endpoint=setting("OWNER_ENDPOINT"),
            media_host=setting("MEDIA_HOST", "127.0.0.1"),
            http_host=setting("HTTP_HOST", "127.0.0.1"),
            http_port=int(setting("HTTP_PORT", "8765")),
            tls_cert=setting("HTTP_TLS_CERT"),
            tls_key=setting("HTTP_TLS_KEY"),
            owner_token=setting("OWNER_TOKEN"),
            ollama_url=setting("OLLAMA_URL", "http://127.0.0.1:11434").rstrip("/"),
            ollama_model=setting("OLLAMA_MODEL", "qwen2.5:3b"),
            whisper_model=setting("WHISPER_MODEL", "models/whisper-small"),
            whisper_device=setting("WHISPER_DEVICE", "cpu"),
            whisper_compute_type=setting("WHISPER_COMPUTE_TYPE", "int8"),
            piper_binary=setting("PIPER_BINARY", "piper"),
            piper_model=setting("PIPER_MODEL"),
            piper_voice_map=_parse_voice_map(setting("PIPER_VOICE_MAP", "{}")),
            call_timeout_seconds=int(setting("CALL_TIMEOUT_SECONDS", "300")),
            max_calls=int(setting("MAX_CALLS", "3")),
            allow_network_clients=setting("ALLOW_NETWORK_CLIENTS", "false").lower() == "true",
        )
        required = {
            "ARI_USER": config.ari_user,
            "ARI_PASSWORD": config.ari_password,
            "OWNER_ENDPOINT": config.owner_endpoint,
            "OWNER_TOKEN": config.owner_token,
            "PIPER_MODEL": config.piper_model,
        }
        missing = [key for key, value in required.items() if not value]
        if missing:
            raise ValueError("Missing required environment settings: " + ", ".join(missing))
        if len(config.owner_token) < 32:
            raise ValueError("OWNER_TOKEN must contain at least 32 characters.")
        if config.http_host not in {"127.0.0.1", "::1", "localhost"} and not config.allow_network_clients:
            raise ValueError("Set ALLOW_NETWORK_CLIENTS=true to bind the approval UI to the LAN.")
        if config.allow_network_clients and not (config.tls_cert and config.tls_key):
            raise ValueError("LAN approval access requires HTTP_TLS_CERT and HTTP_TLS_KEY.")
        ollama_host = urlparse(config.ollama_url).hostname
        if ollama_host not in {"127.0.0.1", "localhost", "::1"}:
            raise ValueError("OLLAMA_URL must point to a local-only model server.")
        if urlparse(config.ari_url).hostname not in {"127.0.0.1", "localhost", "::1"}:
            raise ValueError("ARI_URL must point to Asterisk on this host.")
        try:
            media_ip = ipaddress.ip_address(config.media_host)
        except ValueError as error:
            raise ValueError("MEDIA_HOST must be a numeric IP address.") from error
        if media_ip.is_unspecified or media_ip.is_multicast:
            raise ValueError("MEDIA_HOST must be a specific local or VPN interface address.")
        if not 1 <= config.http_port <= 65535 or config.max_calls < 1:
            raise ValueError("HTTP_PORT and MAX_CALLS are outside their valid ranges.")
        if config.call_timeout_seconds < 30:
            raise ValueError("CALL_TIMEOUT_SECONDS must be at least 30 seconds.")
        return config


@dataclasses.dataclass
class Approval:
    approval_id: str
    channel_id: str
    caller: str
    caller_name: str
    purpose: str
    language: str
    created_at: float
    decision: asyncio.Future[str]

    def public(self) -> dict[str, Any]:
        return {
            "id": self.approval_id,
            "caller": self.caller,
            "name": self.caller_name,
            "purpose": self.purpose,
            "language": self.language,
            "created_at": self.created_at,
        }


class ApprovalStore:
    def __init__(self) -> None:
        self._items: dict[str, Approval] = {}
        self._lock = asyncio.Lock()

    async def add(self, item: Approval) -> None:
        async with self._lock:
            self._items[item.approval_id] = item

    async def pending(self) -> list[dict[str, Any]]:
        async with self._lock:
            return [item.public() for item in self._items.values() if not item.decision.done()]

    async def decide(self, approval_id: str, decision: str) -> bool:
        if decision not in {"accept", "reject"}:
            return False
        async with self._lock:
            item = self._items.get(approval_id)
            if item is None or item.decision.done():
                return False
            item.decision.set_result(decision)
            return True

    async def remove(self, approval_id: str) -> None:
        async with self._lock:
            self._items.pop(approval_id, None)


class LocalModels:
    def __init__(self, config: Config, http: aiohttp.ClientSession) -> None:
        self.config = config
        self.http = http
        self._whisper: Any = None
        self._model_lock = asyncio.Lock()

    async def transcribe(self, ulaw: bytes) -> tuple[str, str]:
        pcm = _ulaw_to_pcm(ulaw)
        async with self._model_lock:
            if self._whisper is None:
                self._whisper = await asyncio.to_thread(self._load_whisper)
        return await asyncio.to_thread(self._transcribe_pcm, pcm)

    def _load_whisper(self) -> Any:
        from faster_whisper import WhisperModel

        model_path = Path(self.config.whisper_model)
        if not model_path.is_dir():
            raise FileNotFoundError(
                f"Whisper model directory not found: {model_path}. "
                "Download the model before starting the service."
            )
        return WhisperModel(
            str(model_path),
            device=self.config.whisper_device,
            compute_type=self.config.whisper_compute_type,
        )

    def _transcribe_pcm(self, pcm: bytes) -> tuple[str, str]:
        with tempfile.NamedTemporaryFile(suffix=".wav") as audio_file:
            with wave.open(audio_file, "wb") as output:
                output.setnchannels(1)
                output.setsampwidth(2)
                output.setframerate(ULAW_RATE)
                output.writeframes(pcm)
            audio_file.flush()
            segments, info = self._whisper.transcribe(
                audio_file.name, language=None, vad_filter=True, beam_size=1
            )
            text = " ".join(segment.text.strip() for segment in segments).strip()
            return text, info.language or "en"

    async def understand(
        self,
        conversation: list[dict[str, str]],
        known_name: str,
        known_purpose: str,
        language: str,
    ) -> dict[str, Any]:
        prompt = (
            "You are a concise, polite call-screening assistant. The caller has been "
            "told they are speaking with an automated assistant. Continue in language "
            f"'{language}'. Collect the caller's name and reason for calling. Do not "
            "invent missing details. Once both are clear, briefly say you will ask "
            "the recipient whether to connect the call, then stop asking questions. "
            "Return only JSON with keys reply, caller_name, purpose, ready. "
            f"Known name: {known_name or 'unknown'}. Known purpose: {known_purpose or 'unknown'}."
        )
        messages = [{"role": "system", "content": prompt}, *conversation[-8:]]
        url = self.config.ollama_url + "/api/chat"
        timeout = aiohttp.ClientTimeout(total=25)
        async with self.http.post(
            url,
            json={
                "model": self.config.ollama_model,
                "messages": messages,
                "stream": False,
                "format": "json",
                "options": {"temperature": 0.2},
            },
            timeout=timeout,
        ) as response:
            response.raise_for_status()
            payload = await response.json()
        content = payload.get("message", {}).get("content")
        if not isinstance(content, str):
            raise ValueError("Local LLM returned no message content.")
        result = json.loads(content)
        if not isinstance(result, dict):
            raise ValueError("Local LLM response was not a JSON object.")
        reply = result.get("reply")
        if not isinstance(reply, str) or not reply.strip():
            raise ValueError("Local LLM response did not include a spoken reply.")
        result["reply"] = reply.strip()[:800]
        result["caller_name"] = _clean_field(result.get("caller_name", known_name), 100)
        result["purpose"] = _clean_field(result.get("purpose", known_purpose), 500)
        result["ready"] = bool(result.get("ready")) and bool(result["caller_name"]) and bool(result["purpose"])
        return result

    async def localize(self, text: str, language: str) -> str:
        if language.lower().split("-", 1)[0] in {"en", "eng"}:
            return text
        timeout = aiohttp.ClientTimeout(total=18)
        async with self.http.post(
            self.config.ollama_url + "/api/chat",
            json={
                "model": self.config.ollama_model,
                "messages": [
                    {
                        "role": "system",
                        "content": (
                            "Translate the caller-facing sentence into language "
                            f"'{language}'. Return only the translation, without "
                            "quotes, labels, or extra information."
                        ),
                    },
                    {"role": "user", "content": text},
                ],
                "stream": False,
                "options": {"temperature": 0.1},
            },
            timeout=timeout,
        ) as response:
            response.raise_for_status()
            payload = await response.json()
        translated = payload.get("message", {}).get("content")
        if not isinstance(translated, str) or not translated.strip():
            raise ValueError("Local LLM did not return a translated sentence.")
        return translated.strip()[:800]

    async def speak(self, text: str, language: str) -> bytes:
        language_key = language.lower().split("-", 1)[0]
        voice_model = self.config.piper_voice_map.get(
            language_key, self.config.piper_model
        )
        with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as output:
            output_path = output.name
        try:
            process = await asyncio.create_subprocess_exec(
                self.config.piper_binary,
                "--model",
                voice_model,
                "--output_file",
                output_path,
                stdin=asyncio.subprocess.PIPE,
                stdout=asyncio.subprocess.DEVNULL,
                stderr=asyncio.subprocess.PIPE,
            )
            try:
                _, stderr = await asyncio.wait_for(
                    process.communicate(text.encode("utf-8")), timeout=20
                )
            except asyncio.TimeoutError:
                process.kill()
                await process.wait()
                raise RuntimeError("Local Piper speech generation timed out.")
            if process.returncode != 0:
                LOG.error("Piper failed: %s", stderr.decode("utf-8", "replace")[-1000:])
                raise RuntimeError("Local Piper speech generation failed.")
            return _wav_to_ulaw(Path(output_path).read_bytes())
        finally:
            with contextlib.suppress(FileNotFoundError):
                Path(output_path).unlink()


def _clean_field(value: Any, maximum: int) -> str:
    if not isinstance(value, str):
        return ""
    return re.sub(r"\s+", " ", value).strip()[:maximum]


def _parse_voice_map(raw: str) -> dict[str, str]:
    try:
        value = json.loads(raw)
    except json.JSONDecodeError as error:
        raise ValueError("PIPER_VOICE_MAP must be a JSON object.") from error
    if not isinstance(value, dict) or any(
        not isinstance(language, str)
        or not isinstance(model_path, str)
        or not language.strip()
        or not model_path.strip()
        for language, model_path in value.items()
    ):
        raise ValueError("PIPER_VOICE_MAP must map language codes to model paths.")
    return {
        language.strip().lower().split("-", 1)[0]: model_path.strip()
        for language, model_path in value.items()
    }


def _wav_to_ulaw(wav_data: bytes) -> bytes:
    with wave.open(io.BytesIO(wav_data), "rb") as source:
        channels = source.getnchannels()
        width = source.getsampwidth()
        rate = source.getframerate()
        frames = source.readframes(source.getnframes())
    if width != 2 or channels not in (1, 2) or rate < 4000:
        raise ValueError("Piper must produce 16-bit mono or stereo WAV audio.")
    if channels == 2:
        stereo_samples = struct.iter_unpack("<hh", frames[: len(frames) // 4 * 4])
        frames = b"".join(
            struct.pack("<h", max(-32768, min(32767, round((left + right) / 2))))
            for left, right in stereo_samples
        )
    if rate != ULAW_RATE:
        frames = _resample_mono_16bit(frames, rate, ULAW_RATE)
    return _pcm_to_ulaw(frames)


def _rtp_payload(packet: bytes) -> bytes | None:
    if len(packet) < 12:
        return None
    first = packet[0]
    if first >> 6 != 2:
        return None
    if packet[1] & 0x7F != 0:
        return None
    csrc_count = first & 0x0F
    offset = 12 + csrc_count * 4
    if len(packet) < offset:
        return None
    if first & 0x10:
        if len(packet) < offset + 4:
            return None
        extension_length = struct.unpack_from("!H", packet, offset + 2)[0] * 4
        offset += 4 + extension_length
    if offset > len(packet):
        return None
    payload_end = len(packet) - (packet[-1] if packet[0] & 0x20 else 0)
    return packet[offset:payload_end] if payload_end >= offset else None


def _ulaw_sample_to_linear(sample: int) -> int:
    value = (~sample) & 0xFF
    magnitude = ((value & 0x0F) << 3) + 0x84
    magnitude <<= (value >> 4) & 0x07
    magnitude -= 0x84
    return -magnitude if value & 0x80 else magnitude


def _linear_sample_to_ulaw(sample: int) -> int:
    sign = 0x80 if sample < 0 else 0
    magnitude = min(abs(sample), 32635) + 0x84
    exponent = max(0, min(7, (magnitude >> 7).bit_length() - 1))
    mantissa = (magnitude >> (exponent + 3)) & 0x0F
    return (~(sign | (exponent << 4) | mantissa)) & 0xFF


def _ulaw_to_pcm(data: bytes) -> bytes:
    return b"".join(struct.pack("<h", _ulaw_sample_to_linear(value)) for value in data)


def _pcm_to_ulaw(data: bytes) -> bytes:
    if len(data) % 2:
        raise ValueError("16-bit PCM audio must have an even byte length.")
    samples = struct.iter_unpack("<h", data)
    return bytes(_linear_sample_to_ulaw(sample[0]) for sample in samples)


def _resample_mono_16bit(data: bytes, source_rate: int, target_rate: int) -> bytes:
    samples = [sample[0] for sample in struct.iter_unpack("<h", data[: len(data) // 2 * 2])]
    if not samples or source_rate == target_rate:
        return data[: len(samples) * 2]
    output_count = max(1, round(len(samples) * target_rate / source_rate))
    output = bytearray(output_count * 2)
    for index in range(output_count):
        source_position = index * source_rate / target_rate
        left = min(int(source_position), len(samples) - 1)
        right = min(left + 1, len(samples) - 1)
        fraction = source_position - left
        value = round(samples[left] * (1 - fraction) + samples[right] * fraction)
        struct.pack_into("<h", output, index * 2, max(-32768, min(32767, value)))
    return bytes(output)


class AudioSession(asyncio.DatagramProtocol):
    def __init__(
        self,
        app: "CallScreeningApp",
        channel_id: str,
        caller: str,
        channel_name: str,
    ) -> None:
        self.app = app
        self.channel_id = channel_id
        self.caller = caller
        self.channel_name = channel_name
        self.transport: asyncio.DatagramTransport | None = None
        self.peer: tuple[str, int] | None = None
        self.closed = asyncio.Event()
        self.packet_queue: asyncio.Queue[bytes] = asyncio.Queue(maxsize=500)
        self.turn_lock = asyncio.Lock()
        self.created = time.monotonic()
        self._rtp_sequence = secrets.randbelow(65536)
        self._rtp_timestamp = secrets.randbits(32)
        self._ssrc = secrets.randbits(32)
        self._candidate = bytearray()
        self._speech = bytearray()
        self._silence = 0
        self._speech_frames = 0
        self._worker: asyncio.Task[None] | None = None
        self._turn_tasks: set[asyncio.Task[None]] = set()
        self.conversation: list[dict[str, str]] = []
        self.caller_name = ""
        self.purpose = ""
        self.language = "en"
        self.handed_off = False

    def connection_made(self, transport: asyncio.BaseTransport) -> None:
        self.transport = transport  # type: ignore[assignment]
        self._worker = asyncio.create_task(self._run(), name=f"screen-{self.channel_id}")

    def datagram_received(self, data: bytes, addr: tuple[str, int]) -> None:
        payload = _rtp_payload(data)
        if payload is None:
            return
        self.peer = addr
        if self.packet_queue.full():
            with contextlib.suppress(asyncio.QueueEmpty):
                self.packet_queue.get_nowait()
        self.packet_queue.put_nowait(payload)

    def error_received(self, exc: Exception) -> None:
        LOG.warning("RTP error on call %s: %s", _redact(self.caller), exc)

    def connection_lost(self, exc: Exception | None) -> None:
        if exc:
            LOG.warning("RTP connection closed for call %s: %s", _redact(self.caller), exc)
        self.closed.set()

    async def _run(self) -> None:
        try:
            await self._say(
                "Hello. This is UNIS, an automated call-screening assistant. "
                "May I have your name and the reason for your call?"
            )
            while not self.closed.is_set():
                if time.monotonic() - self.created > self.app.config.call_timeout_seconds:
                    LOG.info("Call screen timed out for %s", _redact(self.caller))
                    await self._say_static("I am sorry, I cannot complete the screening. Goodbye.")
                    break
                try:
                    packet = await asyncio.wait_for(self.packet_queue.get(), timeout=1)
                except asyncio.TimeoutError:
                    continue
                self._collect(packet)
                utterance = self._take_utterance()
                if utterance:
                    if self._turn_tasks:
                        LOG.warning(
                            "Skipping overlapping caller speech while processing call %s.",
                            _redact(self.caller),
                        )
                        continue
                    task = asyncio.create_task(self._handle_utterance(utterance))
                    self._turn_tasks.add(task)
                    task.add_done_callback(self._turn_tasks.discard)
        except asyncio.CancelledError:
            raise
        except Exception:
            LOG.exception("Call audio session failed for %s", _redact(self.caller))
        finally:
            self.closed.set()
            if not self.handed_off:
                await self.app.end_call(self.channel_id)

    def _collect(self, payload: bytes) -> None:
        if not payload:
            return
        pcm = _ulaw_to_pcm(payload)
        samples = (sample[0] for sample in struct.iter_unpack("<h", pcm))
        rms = math.sqrt(sum(sample * sample for sample in samples) / max(1, len(pcm) // 2))
        if rms > 420:
            if not self._speech:
                self._speech.extend(self._candidate[-ULAW_RATE // 3 :])
            self._speech.extend(payload)
            self._speech_frames += max(1, len(payload) // FRAME_BYTES)
            self._silence = 0
        elif self._speech:
            self._speech.extend(payload)
            self._silence += max(1, len(payload) // FRAME_BYTES)
        else:
            self._candidate.extend(payload)
            del self._candidate[:-ULAW_RATE // 3]

    def _take_utterance(self) -> bytes | None:
        if self._speech_frames >= MAX_UTTERANCE_FRAMES:
            return self._flush_speech()
        if self._silence >= SILENCE_FRAMES and self._speech_frames >= MIN_SPEECH_FRAMES:
            return self._flush_speech()
        return None

    def _flush_speech(self) -> bytes | None:
        payload = bytes(self._speech)
        self._speech.clear()
        self._candidate.clear()
        self._silence = 0
        self._speech_frames = 0
        if len(payload) < FRAME_BYTES * MIN_SPEECH_FRAMES:
            return None
        return payload

    async def _handle_utterance(self, ulaw: bytes) -> None:
        async with self.turn_lock:
            if self.closed.is_set():
                return
            try:
                transcript, detected_language = await self.app.models.transcribe(ulaw)
                if not transcript:
                    return
                self.language = detected_language or self.language
                self.conversation.append({"role": "user", "content": transcript})
                result = await self.app.models.understand(
                    self.conversation, self.caller_name, self.purpose, self.language
                )
                self.caller_name = result["caller_name"] or self.caller_name
                self.purpose = result["purpose"] or self.purpose
                self.conversation.append({"role": "assistant", "content": result["reply"]})
                await self._say(result["reply"])
                if result["ready"]:
                    await self.app.request_approval(self)
                    return
            except asyncio.CancelledError:
                raise
            except Exception:
                LOG.exception("Local screening pipeline failed for %s", _redact(self.caller))
                await self._say_static(
                    "I am sorry, I am having trouble understanding. "
                    "Please say your name and the reason for your call again."
                )

    async def _say(self, text: str) -> None:
        ulaw = await self.app.models.speak(text, self.language)
        await self.send_audio(ulaw)

    async def _say_static(self, text: str) -> None:
        voice_language = self.language
        try:
            localized = await self.app.models.localize(text, voice_language)
        except (aiohttp.ClientError, asyncio.TimeoutError, ValueError) as error:
            LOG.error(
                "Could not localize a screening prompt into %s; using the English safety prompt: %s",
                voice_language,
                error,
            )
            localized = text
            voice_language = "en"
        ulaw = await self.app.models.speak(localized, voice_language)
        await self.send_audio(ulaw)

    async def send_audio(self, ulaw: bytes) -> None:
        if self.transport is None:
            raise RuntimeError("RTP audio transport is unavailable.")
        peer_deadline = time.monotonic() + 8
        while self.peer is None and not self.closed.is_set() and time.monotonic() < peer_deadline:
            await asyncio.sleep(0.02)
        if self.peer is None:
            raise RuntimeError("Asterisk has not established the RTP media path.")
        packet_length = FRAME_BYTES
        for offset in range(0, len(ulaw), packet_length):
            if self.closed.is_set():
                break
            payload = ulaw[offset : offset + packet_length]
            header = RTP_HEADER.pack(
                0x80, 0, self._rtp_sequence, self._rtp_timestamp, self._ssrc
            )
            self.transport.sendto(header + payload, self.peer)
            self._rtp_sequence = (self._rtp_sequence + 1) & 0xFFFF
            self._rtp_timestamp = (self._rtp_timestamp + len(payload)) & 0xFFFFFFFF
            await asyncio.sleep(len(payload) / ULAW_RATE)

    async def close(self) -> None:
        self.closed.set()
        current = asyncio.current_task()
        turn_tasks = [task for task in self._turn_tasks if task is not current]
        for task in turn_tasks:
            task.cancel()
        if turn_tasks:
            await asyncio.gather(*turn_tasks, return_exceptions=True)
        if self._worker and self._worker is not current:
            self._worker.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await self._worker
        if self.transport:
            self.transport.close()


class CallScreeningApp:
    def __init__(self, config: Config) -> None:
        self.config = config
        self.approvals = ApprovalStore()
        self.http: aiohttp.ClientSession | None = None
        self.ari_http: aiohttp.ClientSession | None = None
        self.models: LocalModels
        self.calls: dict[str, AudioSession] = {}
        self.bridges: dict[str, str] = {}
        self.semaphore = asyncio.Semaphore(config.max_calls)
        self.reserved_channels: set[str] = set()
        self.active_channels: set[str] = set()
        self.external_channels: dict[str, str] = {}
        self.handoff_channels: dict[str, str] = {}
        self.handoff_waiters: dict[str, asyncio.Future[None]] = {}
        self.stop_event = asyncio.Event()
        self.ari_task: asyncio.Task[None] | None = None
        self.web_runner: web.AppRunner | None = None

    async def start(self) -> None:
        auth = aiohttp.BasicAuth(self.config.ari_user, self.config.ari_password)
        timeout = aiohttp.ClientTimeout(total=12)
        self.http = aiohttp.ClientSession(timeout=timeout)
        self.ari_http = aiohttp.ClientSession(auth=auth, timeout=timeout)
        self.models = LocalModels(self.config, self.http)
        await self._check_local_services()
        self.ari_task = asyncio.create_task(self._ari_loop(), name="ari-events")
        await self._serve_approval_ui()

    async def _check_local_services(self) -> None:
        assert self.http
        async with self.http.get(self.config.ollama_url + "/api/tags") as response:
            response.raise_for_status()
            available_models = await response.json()
        model_names = {
            model.get("name") or model.get("model")
            for model in available_models.get("models", [])
            if isinstance(model, dict)
        }
        if self.config.ollama_model not in model_names:
            raise RuntimeError(
                f"Local Ollama model is not installed: {self.config.ollama_model}"
            )
        if not Path(self.config.whisper_model).is_dir():
            raise FileNotFoundError(
                f"Whisper model directory does not exist: {self.config.whisper_model}"
            )
        if not Path(self.config.piper_model).is_file():
            raise FileNotFoundError(f"Piper model does not exist: {self.config.piper_model}")
        for language, model_path in self.config.piper_voice_map.items():
            if not Path(model_path).is_file():
                raise FileNotFoundError(
                    f"Piper voice for language {language} does not exist: {model_path}"
                )
        if not shutil_which(self.config.piper_binary):
            raise FileNotFoundError(f"Piper executable not found: {self.config.piper_binary}")
        assert self.ari_http
        async with self.ari_http.get(self._ari_url("/asterisk/info")) as response:
            response.raise_for_status()
        LOG.info("Local LLM, Piper voice, and Asterisk ARI are reachable.")

    def _ari_url(self, path: str) -> str:
        return self.config.ari_url + path

    async def _ari_loop(self) -> None:
        assert self.ari_http
        base = urlparse(self.config.ari_url)
        scheme = "wss" if base.scheme == "https" else "ws"
        query = urlencode({"app": self.config.ari_app, "subscribeAll": "false"})
        ws_url = urlunparse((scheme, base.netloc, base.path + "/events", "", query, ""))
        delay = 1
        while not self.stop_event.is_set():
            try:
                async with self.ari_http.ws_connect(ws_url, heartbeat=25) as ws:
                    LOG.info("Connected to Asterisk ARI event stream.")
                    delay = 1
                    async for msg in ws:
                        if msg.type == aiohttp.WSMsgType.TEXT:
                            event = json.loads(msg.data)
                            if event.get("type") == "StasisStart":
                                asyncio.create_task(self._on_stasis_start(event))
                            elif event.get("type") == "StasisEnd":
                                channel = event.get("channel") or {}
                                channel_id = channel.get("id")
                                if channel_id in self.external_channels:
                                    caller_id = self.external_channels[channel_id]
                                    asyncio.create_task(self.end_call(caller_id))
                                elif channel_id in self.handoff_channels:
                                    asyncio.create_task(self.end_call(self.handoff_channels[channel_id]))
                                elif channel_id in self.calls and channel_id not in self.external_channels:
                                    asyncio.create_task(self.end_call(channel_id))
                        elif msg.type in (aiohttp.WSMsgType.ERROR, aiohttp.WSMsgType.CLOSED):
                            break
            except asyncio.CancelledError:
                raise
            except Exception:
                LOG.exception("Asterisk ARI connection failed; retrying.")
            await asyncio.sleep(delay)
            delay = min(delay * 2, 30)

    async def _on_stasis_start(self, event: dict[str, Any]) -> None:
        channel = event.get("channel") or {}
        channel_id = channel.get("id")
        channel_name = str(channel.get("name", ""))
        if not channel_id or channel_name.startswith("UnicastRTP/"):
            return
        args = event.get("args") or []
        if args and str(args[0]).startswith("owner-join:"):
            await self._join_owner_channel(channel_id, str(args[0]).split(":", 1)[1])
            return
        if channel_id in self.reserved_channels:
            return
        if len(self.reserved_channels) >= self.config.max_calls:
            LOG.warning("Call capacity reached; returning caller to dialplan fallback.")
            await self._continue_in_dialplan(channel_id)
            return
        self.reserved_channels.add(channel_id)
        acquired = False
        try:
            await self.semaphore.acquire()
            acquired = True
            self.active_channels.add(channel_id)
            await self._answer_and_attach(channel_id, channel)
        except asyncio.CancelledError:
            self.reserved_channels.discard(channel_id)
            if acquired:
                await self.end_call(channel_id)
            raise
        except Exception:
            LOG.exception("Could not attach call audio for channel %s", channel_id)
            await self.end_call(channel_id)

    async def _answer_and_attach(self, channel_id: str, channel: dict[str, Any]) -> None:
        assert self.ari_http
        async with self.ari_http.post(self._ari_url(f"/channels/{channel_id}/answer")) as response:
            if response.status not in (200, 204):
                raise RuntimeError(f"Asterisk failed to answer call (HTTP {response.status}).")
        async with self.ari_http.post(
            self._ari_url("/bridges"), params={"type": "mixing"}
        ) as response:
            response.raise_for_status()
            bridge = await response.json()
        bridge_id = bridge["id"]
        self.bridges[channel_id] = bridge_id
        async with self.ari_http.post(
            self._ari_url(f"/bridges/{bridge_id}/addChannel"),
            params={"channel": channel_id},
        ) as response:
            response.raise_for_status()

        loop = asyncio.get_running_loop()
        caller = str((channel.get("caller") or {}).get("number") or "Unknown caller")
        protocol = AudioSession(self, channel_id, caller, str(channel.get("name", "")))
        transport, _ = await loop.create_datagram_endpoint(
            lambda: protocol, local_addr=(self.config.media_host, 0)
        )
        self.calls[channel_id] = protocol
        external_host = f"{self.config.media_host}:{transport.get_extra_info('sockname')[1]}"
        async with self.ari_http.post(
            self._ari_url("/channels/externalMedia"),
            params={
                "app": self.config.ari_app,
                "external_host": external_host,
                "format": "ulaw",
                "encapsulation": "rtp",
                "transport": "udp",
                "direction": "both",
            },
        ) as response:
            response.raise_for_status()
            external = await response.json()
        external_id = external["id"]
        self.external_channels[external_id] = channel_id
        self.calls[external_id] = protocol
        async with self.ari_http.post(
            self._ari_url(f"/bridges/{bridge_id}/addChannel"),
            params={"channel": external_id},
        ) as response:
            response.raise_for_status()
        LOG.info("Screening incoming call from %s.", _redact(protocol.caller))

    async def request_approval(self, session: AudioSession) -> None:
        approval_id = secrets.token_urlsafe(18)
        future: asyncio.Future[str] = asyncio.get_running_loop().create_future()
        approval = Approval(
            approval_id=approval_id,
            channel_id=session.channel_id,
            caller=session.caller,
            caller_name=session.caller_name,
            purpose=session.purpose,
            language=session.language,
            created_at=time.time(),
            decision=future,
        )
        await self.approvals.add(approval)
        await session._say_static(
            "Thank you. I will ask the recipient whether they can take your call. "
            "Please hold."
        )
        try:
            decision = await asyncio.wait_for(future, timeout=45)
        except asyncio.TimeoutError:
            decision = "reject"
        finally:
            await self.approvals.remove(approval_id)
        if decision == "accept":
            await session._say_static(
                "The recipient will take your call. Please hold while I connect you."
            )
            try:
                await self._connect_owner(session)
                session.handed_off = True
                session.closed.set()
            except asyncio.CancelledError:
                raise
            except Exception:
                LOG.exception("Could not complete approved call handoff.")
                if not session.closed.is_set():
                    await session._say_static(
                        "The recipient could not be reached. Goodbye."
                    )
                    await self.end_call(session.channel_id)
        else:
            await session._say_static("The recipient is unavailable. Goodbye.")
            await self.end_call(session.channel_id)

    async def _connect_owner(self, session: AudioSession) -> None:
        assert self.ari_http
        bridge_id = self.bridges.get(session.channel_id)
        if not bridge_id:
            raise RuntimeError("Call bridge no longer exists.")
        joined = asyncio.get_running_loop().create_future()
        self.handoff_waiters[bridge_id] = joined
        params = {
            "endpoint": self.config.owner_endpoint,
            "app": self.config.ari_app,
            "appArgs": "owner-join:" + bridge_id,
            "callerId": session.caller,
            "timeout": "30",
        }
        try:
            async with self.ari_http.post(self._ari_url("/channels"), params=params) as response:
                if response.status not in (200, 201):
                    detail = await response.text()
                    raise RuntimeError(f"Asterisk could not call the owner (HTTP {response.status}): {detail[:300]}")
                owner_channel = await response.json()
            self.handoff_channels[owner_channel["id"]] = session.channel_id
            await asyncio.wait_for(joined, timeout=32)
        finally:
            self.handoff_waiters.pop(bridge_id, None)

        external_ids = [
            channel_id
            for channel_id, caller_id in self.external_channels.items()
            if caller_id == session.channel_id
        ]
        for external_id in external_ids:
            async with self.ari_http.post(
                self._ari_url(f"/bridges/{bridge_id}/removeChannel"),
                params={"channel": external_id},
            ) as response:
                if response.status not in (200, 204):
                    raise RuntimeError("Could not detach the screening audio from the call.")
            self.external_channels.pop(external_id, None)
            self.calls.pop(external_id, None)
            if session.transport:
                session.transport.close()
            await self._delete_ari_resource(f"/channels/{external_id}")

    async def _join_owner_channel(self, owner_channel_id: str, bridge_id: str) -> None:
        assert self.ari_http
        try:
            async with self.ari_http.post(
                self._ari_url(f"/bridges/{bridge_id}/addChannel"),
                params={"channel": owner_channel_id},
            ) as response:
                response.raise_for_status()
            waiter = self.handoff_waiters.get(bridge_id)
            if waiter and not waiter.done():
                waiter.set_result(None)
            LOG.info("Owner answered an approved screened call.")
        except Exception:
            LOG.exception("Could not connect owner to the screened call.")
            caller_id = next(
                (cid for cid, bid in self.bridges.items() if bid == bridge_id), None
            )
            if caller_id:
                await self.end_call(caller_id)

    async def _continue_in_dialplan(self, channel_id: str) -> None:
        assert self.ari_http
        async with self.ari_http.post(
            self._ari_url(f"/channels/{channel_id}/continue")
        ) as response:
            if response.status not in (200, 204):
                LOG.error(
                    "Could not return a busy call to dialplan fallback (HTTP %s).",
                    response.status,
                )

    async def _delete_ari_resource(self, path: str) -> None:
        if not self.ari_http:
            return
        try:
            async with self.ari_http.delete(self._ari_url(path)) as response:
                if response.status not in (200, 204, 404):
                    LOG.warning(
                        "Asterisk cleanup for %s returned HTTP %s.",
                        path,
                        response.status,
                    )
        except (aiohttp.ClientError, asyncio.TimeoutError) as error:
            LOG.error("Asterisk cleanup for %s failed: %s", path, error)

    async def end_call(self, channel_id: str) -> None:
        protocol = self.calls.get(channel_id)
        bridge_id = self.bridges.pop(channel_id, None)
        canonical_id = channel_id if channel_id in self.active_channels else self.external_channels.get(channel_id)
        if canonical_id is None:
            canonical_id = next(
                (cid for cid, session in self.calls.items() if session is protocol and cid in self.bridges),
                None,
            )
        if protocol is None and canonical_id:
            protocol = self.calls.get(canonical_id)
        if protocol is None and channel_id in self.external_channels:
            protocol = self.calls.get(self.external_channels[channel_id])
        if channel_id in self.handoff_channels:
            canonical_id = self.handoff_channels[channel_id]
            protocol = self.calls.get(canonical_id)
        release_slot = bool(canonical_id and canonical_id in self.active_channels)
        channels_to_hang_up = {channel_id}
        if canonical_id:
            channels_to_hang_up.add(canonical_id)
        self.calls.pop(channel_id, None)
        related_ids = [
            key for key, value in self.calls.items()
            if protocol is not None and value is protocol
        ]
        channels_to_hang_up.update(related_ids)
        for key in related_ids:
            self.calls.pop(key, None)
        if canonical_id:
            channels_to_hang_up.update(
                external_id
                for external_id, owner_id in self.external_channels.items()
                if owner_id == canonical_id
            )
            channels_to_hang_up.update(
                owner_id
                for owner_id, caller_id in self.handoff_channels.items()
                if caller_id == canonical_id
            )
            bridge_id = self.bridges.pop(canonical_id, bridge_id)
            waiter = self.handoff_waiters.get(bridge_id) if bridge_id else None
            if waiter and not waiter.done():
                waiter.set_exception(RuntimeError("Call ended before owner handoff completed."))
            self.reserved_channels.discard(canonical_id)
            self.active_channels.discard(canonical_id)
            self.external_channels = {
                external_id: owner_id
                for external_id, owner_id in self.external_channels.items()
                if owner_id != canonical_id
            }
            for owner_id, caller_id in list(self.handoff_channels.items()):
                if caller_id == canonical_id or owner_id == canonical_id:
                    self.handoff_channels.pop(owner_id, None)
        self.reserved_channels.discard(channel_id)
        try:
            if protocol:
                try:
                    await protocol.close()
                except Exception:
                    LOG.exception("Could not stop local audio processing for call %s.", _redact(protocol.caller))
            if bridge_id:
                await self._delete_ari_resource(f"/bridges/{bridge_id}")
            for member_id in channels_to_hang_up:
                await self._delete_ari_resource(f"/channels/{member_id}")
        finally:
            if release_slot:
                self.active_channels.discard(canonical_id)
                self.semaphore.release()

    async def _serve_approval_ui(self) -> None:
        app = web.Application(middlewares=[self._auth_middleware])
        app.router.add_get("/", self._dashboard)
        app.router.add_get("/api/approvals", self._get_approvals)
        app.router.add_post("/api/approvals/{approval_id}/{decision}", self._decide)
        runner = web.AppRunner(app)
        await runner.setup()
        self.web_runner = runner
        tls = None
        if self.config.allow_network_clients:
            tls = ssl.create_default_context(ssl.Purpose.CLIENT_AUTH)
            tls.load_cert_chain(self.config.tls_cert, self.config.tls_key)
        site = web.TCPSite(
            runner, self.config.http_host, self.config.http_port, ssl_context=tls
        )
        await site.start()
        scheme = "https" if tls else "http"
        LOG.info("Local approval UI listening on %s://%s:%s.", scheme, self.config.http_host, self.config.http_port)

    @web.middleware
    async def _auth_middleware(self, request: web.Request, handler: Any) -> web.StreamResponse:
        if request.method == "GET" and request.path == "/":
            return await handler(request)
        supplied = request.headers.get("Authorization", "")
        expected = "Bearer " + self.config.owner_token
        if not secrets.compare_digest(supplied, expected):
            return web.json_response({"error": "Unauthorized"}, status=401)
        return await handler(request)

    async def _dashboard(self, request: web.Request) -> web.Response:
        return web.Response(
            text=DASHBOARD,
            content_type="text/html",
            headers={
                "Cache-Control": "no-store",
                "Content-Security-Policy": (
                    "default-src 'none'; style-src 'unsafe-inline'; "
                    "script-src 'unsafe-inline'; connect-src 'self'; "
                    "base-uri 'none'; form-action 'none'; frame-ancestors 'none'"
                ),
                "Referrer-Policy": "no-referrer",
                "X-Content-Type-Options": "nosniff",
            },
        )

    async def _get_approvals(self, request: web.Request) -> web.Response:
        return web.json_response(
            {"approvals": await self.approvals.pending()},
            headers={"Cache-Control": "no-store"},
        )

    async def _decide(self, request: web.Request) -> web.Response:
        approval_id = request.match_info["approval_id"]
        decision = request.match_info["decision"]
        if decision not in {"accept", "reject"}:
            return web.json_response({"error": "Decision must be accept or reject."}, status=400)
        if not await self.approvals.decide(approval_id, decision):
            return web.json_response({"error": "Approval is no longer pending."}, status=404)
        return web.json_response({"ok": True})

    async def stop(self) -> None:
        self.stop_event.set()
        for channel_id in list(self.active_channels):
            await self.end_call(channel_id)
        if self.ari_task:
            self.ari_task.cancel()
            with contextlib.suppress(asyncio.CancelledError):
                await self.ari_task
        if self.web_runner:
            await self.web_runner.cleanup()
        if self.http:
            await self.http.close()
        if self.ari_http:
            await self.ari_http.close()


def _redact(value: str) -> str:
    digits = re.sub(r"\D", "", value)
    return ("…" + digits[-4:]) if len(digits) > 4 else "caller"


def shutil_which(binary: str) -> str | None:
    from shutil import which

    return which(binary)


DASHBOARD = """<!doctype html>
<html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<meta name="color-scheme" content="dark"><title>UNIS Local Call Approval</title>
<style>
body{margin:0;background:#07111c;color:#effaff;font:16px system-ui,sans-serif}
main{max-width:650px;margin:8vh auto;padding:24px}h1{font-size:24px}
input,button{font:inherit;border-radius:12px;padding:12px;border:1px solid #28536c}
input{box-sizing:border-box;width:100%;margin:8px 0;background:#0b1e2b;color:inherit}
button{cursor:pointer;color:#effaff;background:#123348}button.reject{background:#512b38}
article{margin:14px 0;padding:16px;border:1px solid #28536c;border-radius:16px;background:#0a1c29}
.actions{display:flex;gap:10px;margin-top:14px}.actions button{flex:1}.muted{color:#9db5c4}
</style><main><h1>UNIS — Incoming call screening</h1>
<p class="muted">Approvals stay on your local network. Enter your owner token to connect.</p>
<label for="token">Owner token</label><input id="token" type="password" autocomplete="off">
<button id="connect">Connect</button><section id="calls" aria-live="polite"></section></main>
<script>
let token='';
const calls=document.querySelector('#calls');
async function load(){const r=await fetch('/api/approvals',{headers:{Authorization:'Bearer '+token}});if(!r.ok)throw Error('Approval service rejected the token.');const d=await r.json();calls.replaceChildren(...d.approvals.map(show));}
function show(a){const card=document.createElement('article');card.dataset.id=a.id;const title=document.createElement('strong');title.textContent='Call from '+(a.name||'Unknown caller');const detail=document.createElement('p');detail.textContent='Purpose: '+a.purpose+' · Caller ID: '+a.caller;const actions=document.createElement('div');actions.className='actions';for(const d of ['accept','reject']){const b=document.createElement('button');b.textContent=d==='accept'?'Accept call':'Reject call';if(d==='reject')b.className='reject';b.onclick=()=>decide(a.id,d);actions.append(b)}card.append(title,detail,actions);return card}
async function decide(id,d){const r=await fetch('/api/approvals/'+encodeURIComponent(id)+'/'+d,{method:'POST',headers:{Authorization:'Bearer '+token}});if(!r.ok)alert('This approval is no longer available.');await load()}
let refreshTimer;
document.querySelector('#connect').onclick=async()=>{token=document.querySelector('#token').value;try{await load();clearInterval(refreshTimer);refreshTimer=setInterval(()=>load().catch(()=>{}),2000)}catch(e){alert(e.message)}};
</script></html>"""


async def _main() -> None:
    logging.basicConfig(
        level=setting("LOG_LEVEL", "INFO").upper(),
        format="%(asctime)s %(levelname)s %(name)s %(message)s",
    )
    config = Config.from_env()
    service = CallScreeningApp(config)
    stopped = asyncio.Event()
    loop = asyncio.get_running_loop()
    for signum in (signal.SIGINT, signal.SIGTERM):
        with contextlib.suppress(NotImplementedError):
            loop.add_signal_handler(signum, stopped.set)
    try:
        await service.start()
        await stopped.wait()
    finally:
        await service.stop()


if __name__ == "__main__":
    asyncio.run(_main())
