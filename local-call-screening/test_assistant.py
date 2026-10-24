import asyncio
import io
import struct
import unittest

from aiohttp import web
from aiohttp.test_utils import TestClient, TestServer
import wave

from assistant import (
    Approval,
    ApprovalStore,
    AudioSession,
    Config,
    RTP_HEADER,
    _linear_sample_to_ulaw,
    _parse_voice_map,
    _pcm_to_ulaw,
    _resample_mono_16bit,
    _rtp_payload,
    _ulaw_sample_to_linear,
    _ulaw_to_pcm,
    _wav_to_ulaw,
)


class AudioCodecTests(unittest.TestCase):
    def test_mulaw_round_trip_preserves_quiet_and_loud_samples(self):
        samples = [-12000, -2000, -100, 0, 100, 2000, 12000]
        pcm = b"".join(struct.pack("<h", value) for value in samples)
        encoded = _pcm_to_ulaw(pcm)
        decoded = _ulaw_to_pcm(encoded)
        actual = [sample[0] for sample in struct.iter_unpack("<h", decoded)]
        self.assertEqual(len(actual), len(samples))
        for expected, value in zip(samples, actual):
            self.assertLess(abs(expected - value), 1200)

    def test_rtp_parser_handles_payload_and_rejects_other_formats(self):
        header = RTP_HEADER.pack(0x80, 0, 1, 160, 42)
        payload = bytes(range(160))
        self.assertEqual(_rtp_payload(header + payload), payload)
        self.assertIsNone(_rtp_payload(RTP_HEADER.pack(0x80, 8, 1, 160, 42) + payload))
        self.assertIsNone(_rtp_payload(b"short"))

    def test_rtp_parser_skips_csrc_and_extension_headers(self):
        base = struct.pack("!BBHII", 0x91, 0, 1, 160, 42)
        packet = base + b"\x01\x02\x03\x04" + struct.pack("!HH", 0xBEDE, 1) + b"\x00" * 4 + b"audio"
        self.assertEqual(_rtp_payload(packet), b"audio")

    def test_resampling_converts_sample_count(self):
        pcm_16khz = b"".join(struct.pack("<h", 1000) for _ in range(160))
        self.assertEqual(len(_resample_mono_16bit(pcm_16khz, 16000, 8000)), 160)

    def test_piper_wav_conversion_supports_stereo(self):
        data = io.BytesIO()
        with wave.open(data, "wb") as output:
            output.setnchannels(2)
            output.setsampwidth(2)
            output.setframerate(16000)
            output.writeframes(b"".join(struct.pack("<hh", 1000, 1000) for _ in range(160)))
        converted = _wav_to_ulaw(data.getvalue())
        self.assertEqual(len(converted), 80)

    def test_mulaw_zero_and_sign(self):
        self.assertEqual(_ulaw_sample_to_linear(_linear_sample_to_ulaw(0)), 0)
        self.assertLess(_ulaw_sample_to_linear(_linear_sample_to_ulaw(-3000)), 0)
        self.assertGreater(_ulaw_sample_to_linear(_linear_sample_to_ulaw(3000)), 0)

    def test_speech_segmenter_waits_for_a_silence_boundary(self):
        session = AudioSession(None, "channel", "caller", "PJSIP/caller")
        speech_frame = _pcm_to_ulaw(b"".join(struct.pack("<h", 4000) for _ in range(160)))
        silence_frame = b"\xff" * 160
        for _ in range(20):
            session._collect(speech_frame)
        self.assertIsNone(session._take_utterance())
        for _ in range(34):
            session._collect(silence_frame)
        utterance = session._take_utterance()
        self.assertIsNotNone(utterance)
        self.assertGreater(len(utterance), 160 * 20)


class ApprovalStoreTests(unittest.IsolatedAsyncioTestCase):
    async def test_approval_can_be_decided_only_once_and_removed(self):
        store = ApprovalStore()
        decision = asyncio.get_running_loop().create_future()
        item = Approval("id", "channel", "caller", "name", "purpose", "en", 1, decision)
        await store.add(item)
        self.assertEqual((await store.pending())[0]["purpose"], "purpose")
        self.assertTrue(await store.decide("id", "accept"))
        self.assertFalse(await store.decide("id", "reject"))
        self.assertEqual(await decision, "accept")
        await store.remove("id")
        self.assertEqual(await store.pending(), [])

    async def test_invalid_decision_is_rejected(self):
        store = ApprovalStore()
        self.assertFalse(await store.decide("missing", "connect"))


class ConfigTests(unittest.TestCase):
    def test_language_voice_map_normalizes_locale_tags(self):
        self.assertEqual(
            _parse_voice_map('{"ta-IN":"/models/tamil.onnx","hi":"/models/hindi.onnx"}'),
            {"ta": "/models/tamil.onnx", "hi": "/models/hindi.onnx"},
        )

    def test_refuses_remote_ollama_endpoint(self):
        from unittest.mock import patch

        values = {
            "ARI_USER": "screening",
            "ARI_PASSWORD": "ari-secret",
            "OWNER_ENDPOINT": "PJSIP/owner",
            "OWNER_TOKEN": "t" * 40,
            "PIPER_MODEL": "voice.onnx",
            "OLLAMA_URL": "https://remote.example/api",
            "WHISPER_MODEL": "models/whisper",
        }
        with patch.dict("os.environ", values, clear=True):
            with self.assertRaisesRegex(ValueError, "local-only"):
                Config.from_env()


class ApprovalHttpTests(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        from assistant import CallScreeningApp

        self.token = "local-test-token-" + "x" * 32
        config = Config(
            ari_url="http://127.0.0.1:8088/ari",
            ari_user="screening",
            ari_password="not-used-in-this-test",
            ari_app="unis-local-screening",
            owner_endpoint="PJSIP/owner",
            media_host="127.0.0.1",
            http_host="127.0.0.1",
            http_port=8765,
            tls_cert="",
            tls_key="",
            owner_token=self.token,
            ollama_url="http://127.0.0.1:11434",
            ollama_model="test",
            whisper_model="model",
            whisper_device="cpu",
            whisper_compute_type="int8",
            piper_binary="piper",
            piper_model="voice.onnx",
            piper_voice_map={},
            call_timeout_seconds=300,
            max_calls=3,
            allow_network_clients=False,
        )
        self.service = CallScreeningApp(config)
        app = web.Application(middlewares=[self.service._auth_middleware])
        app.router.add_get("/", self.service._dashboard)
        app.router.add_get("/api/approvals", self.service._get_approvals)
        app.router.add_post(
            "/api/approvals/{approval_id}/{decision}", self.service._decide
        )
        self.client = TestClient(TestServer(app))
        await self.client.start_server()

    async def asyncTearDown(self):
        await self.client.close()

    async def test_local_dashboard_and_approval_api_require_owner_token(self):
        page = await self.client.get("/")
        self.assertEqual(page.status, 200)
        self.assertEqual(page.headers["Cache-Control"], "no-store")
        unauthorized = await self.client.get("/api/approvals")
        self.assertEqual(unauthorized.status, 401)
        response = await self.client.get(
            "/api/approvals", headers={"Authorization": "Bearer " + self.token}
        )
        self.assertEqual(response.status, 200)
        self.assertEqual((await response.json())["approvals"], [])

    async def test_owner_can_accept_an_active_call(self):
        decision = asyncio.get_running_loop().create_future()
        await self.service.approvals.add(
            Approval("pending-id", "channel", "caller", "name", "purpose", "en", 1, decision)
        )
        response = await self.client.post(
            "/api/approvals/pending-id/accept",
            headers={"Authorization": "Bearer " + self.token},
        )
        self.assertEqual(response.status, 200)
        self.assertEqual(await decision, "accept")


if __name__ == "__main__":
    unittest.main()
