'use strict';

const { WebSocket, WebSocketServer } = require('ws');

const TWILIO_SAMPLE_RATE = 8000;
const GEMINI_INPUT_SAMPLE_RATE = 16000;
const GEMINI_OUTPUT_SAMPLE_RATE = 24000;
const TWILIO_FRAME_SAMPLES = 160;
const MAX_QUEUED_INPUT_FRAMES = 100;

function decodeMuLawByte(value) {
  const decoded = (~value) & 0xff;
  const sign = decoded & 0x80;
  const exponent = (decoded >> 4) & 0x07;
  const mantissa = decoded & 0x0f;
  let sample = ((mantissa << 3) + 0x84) << exponent;
  sample -= 0x84;
  return sign ? -sample : sample;
}

function encodeMuLawSample(sample) {
  const sign = sample < 0 ? 0x80 : 0;
  let magnitude = Math.min(Math.abs(sample), 32635) + 0x84;
  let exponent = 7;
  for (let mask = 0x4000; exponent > 0 && (magnitude & mask) === 0; exponent -= 1) {
    mask >>= 1;
  }
  const mantissa = (magnitude >> (exponent + 3)) & 0x0f;
  return (~(sign | (exponent << 4) | mantissa)) & 0xff;
}

function decodeMuLaw(payload) {
  const encoded = Buffer.from(payload, 'base64');
  const pcm = new Int16Array(encoded.length);
  for (let index = 0; index < encoded.length; index += 1) {
    pcm[index] = decodeMuLawByte(encoded[index]);
  }
  return pcm;
}

function encodeMuLaw(pcm) {
  const encoded = Buffer.alloc(pcm.length);
  for (let index = 0; index < pcm.length; index += 1) {
    encoded[index] = encodeMuLawSample(pcm[index]);
  }
  return encoded.toString('base64');
}

function upsamplePcm16(pcm, sourceRate = TWILIO_SAMPLE_RATE, targetRate = GEMINI_INPUT_SAMPLE_RATE) {
  if (sourceRate !== 8000 || targetRate !== 16000) {
    throw new RangeError('Only 8 kHz to 16 kHz PCM resampling is supported');
  }
  const resampled = new Int16Array(pcm.length * 2);
  for (let index = 0; index < pcm.length; index += 1) {
    const current = pcm[index];
    const next = pcm[index + 1] ?? current;
    resampled[index * 2] = current;
    resampled[index * 2 + 1] = Math.round((current + next) / 2);
  }
  return resampled;
}

function downsamplePcm16(pcm, sourceRate = GEMINI_OUTPUT_SAMPLE_RATE, targetRate = TWILIO_SAMPLE_RATE) {
  if (sourceRate !== 24000 || targetRate !== 8000) {
    throw new RangeError('Only 24 kHz to 8 kHz PCM resampling is supported');
  }
  const resampled = new Int16Array(Math.ceil(pcm.length / 3));
  for (let outputIndex = 0; outputIndex < resampled.length; outputIndex += 1) {
    const inputIndex = outputIndex * 3;
    const sampleA = pcm[inputIndex] || 0;
    const sampleB = pcm[inputIndex + 1] || 0;
    const sampleC = pcm[inputIndex + 2] || 0;
    resampled[outputIndex] = Math.max(
      -32768,
      Math.min(32767, Math.round((sampleA + sampleB + sampleC) / 3))
    );
  }
  return resampled;
}

function pcm16FromBase64(encodedAudio) {
  const bytes = Buffer.from(encodedAudio, 'base64');
  const sampleCount = Math.floor(bytes.length / 2);
  const pcm = new Int16Array(sampleCount);
  for (let index = 0; index < sampleCount; index += 1) {
    pcm[index] = bytes.readInt16LE(index * 2);
  }
  return pcm;
}

function pcm16ToBase64(pcm) {
  const bytes = Buffer.alloc(pcm.length * 2);
  for (let index = 0; index < pcm.length; index += 1) {
    bytes.writeInt16LE(pcm[index], index * 2);
  }
  return bytes.toString('base64');
}

function splitIntoTwilioFrames(pcm) {
  const frames = [];
  for (let offset = 0; offset < pcm.length; offset += TWILIO_FRAME_SAMPLES) {
    frames.push(pcm.subarray(offset, Math.min(offset + TWILIO_FRAME_SAMPLES, pcm.length)));
  }
  return frames;
}

function attachTwilioMediaStream(server, {
  accountSid,
  consumeStreamToken,
  connectLiveSession,
  logger = console,
  maxSessions = 20
}) {
  if (typeof consumeStreamToken !== 'function' || typeof connectLiveSession !== 'function') {
    throw new TypeError('Twilio Media Streams requires token verification and a Gemini Live connector');
  }
  const websocketServer = new WebSocketServer({
    noServer: true,
    maxPayload: 64 * 1024,
    perMessageDeflate: false
  });
  const activeSessions = new Set();

  server.on('upgrade', (request, socket, head) => {
    let pathname = '';
    try {
      pathname = new URL(request.url, 'https://localhost').pathname;
    } catch {
      return;
    }
    if (pathname !== '/ws/twilio-media') return;
    if (activeSessions.size >= maxSessions) {
      socket.write('HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }
    websocketServer.handleUpgrade(request, socket, head, client => {
      websocketServer.emit('connection', client, request);
    });
  });

  websocketServer.on('connection', client => {
    const session = {
      closed: false,
      started: false,
      streamSid: '',
      callSid: '',
      liveSession: null,
      starting: false,
      inputQueue: [],
      startTimeout: null,
      startupTimeout: null
    };
    activeSessions.add(session);

    const close = reason => {
      if (session.closed) return;
      session.closed = true;
      clearTimeout(session.startTimeout);
      clearTimeout(session.startupTimeout);
      activeSessions.delete(session);
      session.inputQueue.length = 0;
      try {
        session.liveSession?.close();
      } catch (error) {
        logger.warn?.(`Twilio/Gemini Live cleanup failed: ${error?.message || error}`);
      }
      session.liveSession = null;
      if (reason && client.readyState === WebSocket.OPEN) client.close(1000, reason);
    };
    const sendTwilio = payload => {
      if (client.readyState === WebSocket.OPEN && session.streamSid) {
        if (client.bufferedAmount > 1_500_000) {
          logger.error?.('Twilio outbound audio queue exceeded its safety limit');
          close('Twilio audio queue overflow');
          return;
        }
        client.send(JSON.stringify({ ...payload, streamSid: session.streamSid }));
      }
    };
    const sendGeminiAudio = encodedAudio => {
      const pcm24k = pcm16FromBase64(encodedAudio);
      const pcm8k = downsamplePcm16(pcm24k);
      for (const frame of splitIntoTwilioFrames(pcm8k)) {
        sendTwilio({
          event: 'media',
          media: { payload: encodeMuLaw(frame) }
        });
      }
    };
    const sendQueuedInput = () => {
      const queued = session.inputQueue.splice(0);
      for (const payload of queued) {
        session.liveSession.sendRealtimeInput({
          audio: {
            data: pcm16ToBase64(upsamplePcm16(decodeMuLaw(payload))),
            mimeType: `audio/pcm;rate=${GEMINI_INPUT_SAMPLE_RATE}`
          }
        });
      }
    };
    const startGeminiSession = async customParameters => {
      const token = customParameters?.streamToken;
      const mediaState = consumeStreamToken(token, session.callSid);
      if (!mediaState) throw new Error('Invalid or expired Twilio Media Stream authorization');
      session.starting = true;
      session.startupTimeout = setTimeout(() => close('Gemini Live startup timed out'), 15_000);
      session.startupTimeout.unref?.();
      session.liveSession = await connectLiveSession({
        language: mediaState.language || 'auto',
        onmessage: message => {
          const content = message.serverContent;
          if (content?.interrupted) sendTwilio({ event: 'clear' });
          for (const part of content?.modelTurn?.parts || []) {
            if (part?.inlineData?.data) sendGeminiAudio(part.inlineData.data);
          }
        },
        onerror: error => {
          logger.error?.(`Gemini Live Twilio call failed: ${error?.message || error}`);
          close('Gemini Live error');
        },
        onclose: event => {
          if (!session.closed) {
            logger.warn?.(`Gemini Live Twilio call closed: ${event?.reason || event?.code || 'unknown'}`);
            close('Gemini Live closed');
          }
        }
      });
      if (session.closed) {
        session.liveSession.close();
        session.liveSession = null;
        return;
      }
      clearTimeout(session.startupTimeout);
      session.started = true;
      session.starting = false;
      session.liveSession.sendClientContent({
        turns: [{
          role: 'user',
          parts: [{
            text: 'The caller has just joined a phone call. Greet them briefly as the UNIS AI receptionist and ask how you can help. Keep your spoken answer concise.'
          }]
        }],
        turnComplete: true
      });
      sendQueuedInput();
    };

    session.startTimeout = setTimeout(() => close('Twilio start event timed out'), 5000);
    session.startTimeout.unref?.();
    client.on('message', (raw, isBinary) => {
      if (session.closed || isBinary) {
        if (isBinary) close('Unexpected binary Twilio message');
        return;
      }
      let payload;
      try {
        payload = JSON.parse(raw.toString('utf8'));
      } catch {
        logger.warn?.('Rejected malformed Twilio Media Stream message');
        close('Invalid Twilio message');
        return;
      }
      if (payload.event === 'start') {
        const start = payload.start || {};
        const format = start.mediaFormat || {};
        if (session.callSid || start.accountSid !== accountSid ||
            !/^CA[a-f0-9]{32}$/i.test(String(start.callSid || '')) ||
            !Array.isArray(start.tracks) || !start.tracks.includes('inbound') ||
            format.encoding !== 'audio/x-mulaw' || format.sampleRate !== TWILIO_SAMPLE_RATE ||
            format.channels !== 1) {
          close('Invalid Twilio stream metadata');
          return;
        }
        session.streamSid = String(start.streamSid || payload.streamSid || '');
        session.callSid = start.callSid;
        if (!/^MZ[a-f0-9]{32}$/i.test(session.streamSid)) {
          close('Invalid Twilio stream SID');
          return;
        }
        clearTimeout(session.startTimeout);
        void startGeminiSession(start.customParameters || {}).catch(error => {
          logger.error?.(`Could not start Gemini Live for Twilio call: ${error?.message || error}`);
          close('Gemini Live startup failed');
        });
        return;
      }
      if (payload.event === 'media') {
        if (!session.callSid || payload.media?.track !== 'inbound' ||
            typeof payload.media?.payload !== 'string') return;
        if (session.started && session.liveSession) {
          try {
            session.liveSession.sendRealtimeInput({
              audio: {
                data: pcm16ToBase64(upsamplePcm16(decodeMuLaw(payload.media.payload))),
                mimeType: `audio/pcm;rate=${GEMINI_INPUT_SAMPLE_RATE}`
              }
            });
          } catch (error) {
            logger.error?.(`Could not send caller audio to Gemini Live: ${error?.message || error}`);
            close('Gemini audio input failed');
          }
        } else if (session.inputQueue.length < MAX_QUEUED_INPUT_FRAMES) {
          session.inputQueue.push(payload.media.payload);
        } else {
          logger.error?.('Twilio caller audio exceeded the Gemini startup queue limit');
          close('Gemini startup audio queue overflow');
        }
        return;
      }
      if (payload.event === 'stop') close('Twilio call ended');
    });
    client.on('close', () => close());
    client.on('error', error => {
      logger.warn?.(`Twilio Media Stream socket error: ${error?.message || error}`);
      close();
    });
  });

  return websocketServer;
}

module.exports = {
  attachTwilioMediaStream,
  decodeMuLaw,
  downsamplePcm16,
  encodeMuLaw,
  pcm16FromBase64,
  pcm16ToBase64,
  splitIntoTwilioFrames,
  upsamplePcm16
};
