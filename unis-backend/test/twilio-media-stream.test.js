'use strict';

const assert = require('node:assert/strict');
const http = require('node:http');
const test = require('node:test');
const { WebSocket } = require('ws');
const {
  attachTwilioMediaStream,
  decodeMuLaw,
  downsamplePcm16,
  encodeMuLaw,
  pcm16FromBase64,
  pcm16ToBase64,
  upsamplePcm16
} = require('../twilio-media-stream');

function listen(server) {
  return new Promise((resolve, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => resolve(server.address().port));
  });
}

function waitForMessage(client, predicate, timeoutMs = 2000) {
  return new Promise((resolve, reject) => {
    const timeout = setTimeout(() => {
      client.off('message', onMessage);
      reject(new Error('Timed out waiting for Twilio media message'));
    }, timeoutMs);
    const onMessage = raw => {
      const message = JSON.parse(raw.toString('utf8'));
      if (!predicate(message)) return;
      clearTimeout(timeout);
      client.off('message', onMessage);
      resolve(message);
    };
    client.on('message', onMessage);
  });
}

async function waitForCondition(predicate, timeoutMs = 2000) {
  const deadline = Date.now() + timeoutMs;
  while (!predicate()) {
    if (Date.now() >= deadline) throw new Error('Timed out waiting for Gemini Live session setup');
    await new Promise(resolve => setTimeout(resolve, 10));
  }
}

test('converts Twilio mu-law audio to Gemini PCM and back to Twilio frames', () => {
  const original = Int16Array.from([0, 500, -500, 2000, -2000]);
  const decoded = decodeMuLaw(encodeMuLaw(original));
  assert.equal(decoded.length, original.length);
  for (let index = 0; index < original.length; index += 1) {
    assert.ok(Math.abs(decoded[index] - original[index]) < 500);
  }
  assert.deepEqual(
    Array.from(upsamplePcm16(Int16Array.from([1000, 3000]))),
    [1000, 2000, 3000, 3000]
  );
  assert.deepEqual(
    Array.from(downsamplePcm16(Int16Array.from([300, 600, 900, 1200, 1500, 1800]))),
    [600, 1500]
  );
  assert.deepEqual(
    Array.from(pcm16FromBase64(pcm16ToBase64(original))),
    Array.from(original)
  );
});

test('bridges authenticated Twilio media to Gemini and streams assistant audio back', async t => {
  const callSid = `CA${'b'.repeat(32)}`;
  const streamSid = `MZ${'c'.repeat(32)}`;
  let liveCallbacks;
  let receivedAudio;
  let initialPrompt;
  const server = http.createServer();
  const bridge = attachTwilioMediaStream(server, {
    accountSid: `AC${'a'.repeat(32)}`,
    consumeStreamToken: (token, receivedCallSid) =>
      token === 'valid-once' && receivedCallSid === callSid
        ? { language: 'en-US' }
        : null,
    connectLiveSession: async callbacks => {
      liveCallbacks = callbacks;
      return {
        sendRealtimeInput: input => { receivedAudio = input; },
        sendClientContent: content => { initialPrompt = content; },
        close() {}
      };
    },
    logger: { warn() {}, error() {} }
  });
  const port = await listen(server);
  t.after(async () => {
    for (const client of bridge.clients) client.terminate();
    await new Promise(resolve => bridge.close(resolve));
    await new Promise(resolve => server.close(resolve));
  });

  const client = new WebSocket(`ws://127.0.0.1:${port}/ws/twilio-media`);
  await new Promise((resolve, reject) => {
    client.once('open', resolve);
    client.once('error', reject);
  });
  client.send(JSON.stringify({
    event: 'start',
    streamSid,
    start: {
      accountSid: `AC${'a'.repeat(32)}`,
      callSid,
      streamSid,
      tracks: ['inbound'],
      mediaFormat: { encoding: 'audio/x-mulaw', sampleRate: 8000, channels: 1 },
      customParameters: { streamToken: 'valid-once' }
    }
  }));

  await waitForCondition(() => liveCallbacks);
  assert.ok(liveCallbacks);
  assert.equal(initialPrompt.turnComplete, true);
  assert.match(initialPrompt.turns[0].parts[0].text, /greet them briefly/i);

  client.send(JSON.stringify({
    event: 'media',
    streamSid,
    media: { track: 'inbound', payload: Buffer.from([0xff, 0x7f]).toString('base64') }
  }));
  await waitForCondition(() => receivedAudio);
  assert.equal(receivedAudio.audio.mimeType, 'audio/pcm;rate=16000');
  assert.deepEqual(
    Array.from(pcm16FromBase64(receivedAudio.audio.data)),
    Array.from(upsamplePcm16(decodeMuLaw(Buffer.from([0xff, 0x7f]).toString('base64'))))
  );

  const assistantPcm = pcm16ToBase64(Int16Array.from({ length: 480 }, (_, index) => index * 10));
  const outputPromise = waitForMessage(client, message => message.event === 'media');
  liveCallbacks.onmessage({
    serverContent: {
      modelTurn: {
        parts: [{ inlineData: { data: assistantPcm, mimeType: 'audio/pcm;rate=24000' } }]
      }
    }
  });
  const output = await outputPromise;
  assert.equal(output.streamSid, streamSid);
  assert.equal(output.media.payload.length > 0, true);
});

test('clears queued Twilio playback when Gemini reports an interruption', async t => {
  const callSid = `CA${'d'.repeat(32)}`;
  const streamSid = `MZ${'e'.repeat(32)}`;
  let liveCallbacks;
  const server = http.createServer();
  const bridge = attachTwilioMediaStream(server, {
    accountSid: `AC${'a'.repeat(32)}`,
    consumeStreamToken: () => ({ language: 'auto' }),
    connectLiveSession: async callbacks => {
      liveCallbacks = callbacks;
      return { sendClientContent() {}, sendRealtimeInput() {}, close() {} };
    },
    logger: { warn() {}, error() {} }
  });
  const port = await listen(server);
  t.after(async () => {
    for (const client of bridge.clients) client.terminate();
    await new Promise(resolve => bridge.close(resolve));
    await new Promise(resolve => server.close(resolve));
  });

  const client = new WebSocket(`ws://127.0.0.1:${port}/ws/twilio-media`);
  await new Promise((resolve, reject) => {
    client.once('open', resolve);
    client.once('error', reject);
  });
  client.send(JSON.stringify({
    event: 'start',
    streamSid,
    start: {
      accountSid: `AC${'a'.repeat(32)}`,
      callSid,
      streamSid,
      tracks: ['inbound'],
      mediaFormat: { encoding: 'audio/x-mulaw', sampleRate: 8000, channels: 1 },
      customParameters: { streamToken: 'valid' }
    }
  }));
  await waitForCondition(() => liveCallbacks);
  const clearPromise = waitForMessage(client, message => message.event === 'clear');
  liveCallbacks.onmessage({ serverContent: { interrupted: true } });
  assert.equal((await clearPromise).streamSid, streamSid);
});
