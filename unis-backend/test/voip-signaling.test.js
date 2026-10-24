'use strict';

const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const WebSocket = require('ws');
const { attachVoipSignaling, createVoipDeviceRegistry } = require('../voip-signaling');

const DEVICE_SECRET = 'a'.repeat(64);
const OFFER = { type: 'offer', sdp: 'v=0\r\ns=UNIS test offer\r\n' };
const ANSWER = { type: 'answer', sdp: 'v=0\r\ns=UNIS test answer\r\n' };

function randomDeviceId() {
  return crypto.randomBytes(16).toString('hex');
}

function createPeer(url, authorization = 'Bearer test') {
  const socket = new WebSocket(url, { headers: { authorization } });
  const inbox = [];
  const waiters = [];
  socket.on('message', raw => {
    const message = JSON.parse(raw.toString('utf8'));
    const index = waiters.findIndex(waiter => waiter.predicate(message));
    if (index >= 0) {
      const [waiter] = waiters.splice(index, 1);
      clearTimeout(waiter.timeout);
      waiter.resolve(message);
    } else {
      inbox.push(message);
    }
  });
  return {
    socket,
    open: () => new Promise((resolve, reject) => {
      socket.once('open', resolve);
      socket.once('unexpected-response', (_request, response) => {
        reject(new Error(`Unexpected HTTP response ${response.statusCode}`));
      });
      socket.once('error', reject);
    }),
    waitFor(predicate, timeoutMs = 2_000) {
      const index = inbox.findIndex(predicate);
      if (index >= 0) return Promise.resolve(inbox.splice(index, 1)[0]);
      return new Promise((resolve, reject) => {
        const waiter = { predicate, resolve, reject, timeout: null };
        waiter.timeout = setTimeout(() => {
          const waiterIndex = waiters.indexOf(waiter);
          if (waiterIndex >= 0) waiters.splice(waiterIndex, 1);
          reject(new Error('Timed out waiting for VoIP signaling message.'));
        }, timeoutMs);
        waiters.push(waiter);
      });
    },
    send(payload) {
      socket.send(JSON.stringify(payload));
    },
    close() {
      if (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING) {
        socket.terminate();
      }
    }
  };
}

async function createSignalingServer(t, options = {}) {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'unis-voip-test-'));
  t.after(() => fs.rmSync(directory, { recursive: true, force: true }));
  const registry = createVoipDeviceRegistry({
    filePath: path.join(directory, 'devices.json'),
    secret: 'test server registry secret with sufficient length',
    maxDevices: options.maxDevices ?? 20
  });
  const server = http.createServer();
  const signaling = attachVoipSignaling(server, {
    authorize: request => request.headers.authorization === 'Bearer test',
    registry,
    maxConnections: 20,
    turnUrls: options.turnUrls ?? [],
    turnSharedSecret: options.turnSharedSecret ?? ''
  });
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  t.after(async () => {
    signaling.close();
    await new Promise(resolve => server.close(resolve));
  });
  return {
    registry,
    server,
    signaling,
    url: `ws://127.0.0.1:${server.address().port}/ws/voip`
  };
}

async function registerPeer(peer, deviceId, deviceSecret = DEVICE_SECRET) {
  await peer.open();
  const registered = peer.waitFor(message => message.type === 'registered');
  peer.send({ type: 'register', deviceId, deviceSecret });
  await registered;
}

test('VoIP device registry persists hashed credentials and rejects impersonation', t => {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), 'unis-voip-registry-test-'));
  t.after(() => fs.rmSync(directory, { recursive: true, force: true }));
  const filePath = path.join(directory, 'devices.json');
  const deviceId = randomDeviceId();
  const registry = createVoipDeviceRegistry({
    filePath,
    secret: 'registry secret long enough for tests',
    maxDevices: 2
  });

  assert.equal(registry.register(deviceId, DEVICE_SECRET), true);
  assert.equal(registry.register(deviceId, DEVICE_SECRET), true);
  assert.equal(registry.register(deviceId, 'b'.repeat(64)), false);
  assert.equal(fs.readFileSync(filePath, 'utf8').includes(DEVICE_SECRET), false);
  const restored = createVoipDeviceRegistry({
    filePath,
    secret: 'registry secret long enough for tests',
    maxDevices: 2
  });
  assert.equal(restored.register(deviceId, DEVICE_SECRET), true);
  assert.equal(restored.size, 1);
  assert.equal(restored.register(randomDeviceId(), 'c'.repeat(64)), true);
  assert.equal(restored.register(randomDeviceId(), 'd'.repeat(64)), false);
});

test('VoIP signaling rejects unauthenticated WebSocket upgrades', async t => {
  const { url } = await createSignalingServer(t);
  const peer = createPeer(url, 'Bearer invalid');
  await assert.rejects(peer.open(), /Unexpected HTTP response 401/);
  peer.close();
});

test('VoIP registration issues short-lived TURN credentials without exposing the shared secret', async t => {
  const turnSecret = 'self-hosted turn credential secret';
  const { url } = await createSignalingServer(t, {
    turnUrls: ['turn:turn.unis.local:3478?transport=udp'],
    turnSharedSecret: turnSecret
  });
  const deviceId = randomDeviceId();
  const peer = createPeer(url);
  t.after(() => peer.close());
  await peer.open();
  const registrationPromise = peer.waitFor(message => message.type === 'registered');
  peer.send({ type: 'register', deviceId, deviceSecret: DEVICE_SECRET });
  const registered = await registrationPromise;

  assert.equal(registered.iceServers.length, 2);
  const [stunServer, iceServer] = registered.iceServers;
  assert.equal(stunServer.urls, 'stun:stun.l.google.com:19302');
  assert.equal(stunServer.username, undefined);
  assert.equal(stunServer.credential, undefined);
  const [expiry, registeredDeviceId] = iceServer.username.split(':');
  assert.equal(registeredDeviceId, deviceId);
  assert.ok(Number(expiry) > Math.floor(Date.now() / 1_000));
  assert.equal(iceServer.urls, 'turn:turn.unis.local:3478?transport=udp');
  assert.equal(
    iceServer.credential,
    crypto.createHmac('sha1', turnSecret).update(iceServer.username).digest('base64')
  );
  assert.equal(JSON.stringify(registered).includes(turnSecret), false);
});

test('VoIP registration provides STUN when TURN is not configured', async t => {
  const { url } = await createSignalingServer(t);
  const peer = createPeer(url);
  t.after(() => peer.close());
  await peer.open();
  const deviceId = randomDeviceId();
  const registrationPromise = peer.waitFor(message => message.type === 'registered');
  peer.send({ type: 'register', deviceId, deviceSecret: DEVICE_SECRET });
  const registered = await registrationPromise;

  assert.deepEqual(registered.iceServers, [
    { urls: 'stun:stun.l.google.com:19302' }
  ]);
});

test('registered UNIS clients can exchange bounded call signaling only with their peer', async t => {
  const { url, signaling } = await createSignalingServer(t);
  const callerId = randomDeviceId();
  const calleeId = randomDeviceId();
  const caller = createPeer(url);
  const callee = createPeer(url);
  t.after(() => {
    caller.close();
    callee.close();
  });
  await Promise.all([
    registerPeer(caller, callerId),
    registerPeer(callee, calleeId, 'c'.repeat(64))
  ]);
  assert.equal(signaling.connectedDevices, 2);

  const incomingPromise = callee.waitFor(message => message.type === 'incoming');
  const callingPromise = caller.waitFor(message => message.type === 'calling');
  caller.send({ type: 'invite', to: calleeId, offer: OFFER });
  const [incoming, calling] = await Promise.all([incomingPromise, callingPromise]);
  assert.equal(incoming.callId, calling.callId);
  assert.equal(incoming.peer, callerId);
  assert.deepEqual(incoming.offer, OFFER);
  assert.equal(signaling.activeCalls, 1);

  const candidatePromise = callee.waitFor(message => message.type === 'candidate');
  const candidate = {
    candidate: 'candidate:1 1 UDP 2122260223 192.0.2.1 5000 typ host',
    sdpMid: 'audio',
    sdpMLineIndex: 0
  };
  caller.send({ type: 'candidate', callId: calling.callId, candidate });
  assert.deepEqual((await candidatePromise).candidate, candidate);

  const acceptedPromise = caller.waitFor(message => message.type === 'accepted');
  callee.send({ type: 'accept', callId: calling.callId });
  await acceptedPromise;

  const answerPromise = caller.waitFor(message => message.type === 'answer');
  callee.send({ type: 'answer', callId: calling.callId, answer: ANSWER });
  assert.deepEqual((await answerPromise).answer, ANSWER);

  const handoffOfferPromise = caller.waitFor(message => message.type === 'renegotiation_offer');
  callee.send({ type: 'renegotiation_offer', callId: calling.callId, offer: OFFER });
  assert.deepEqual((await handoffOfferPromise).offer, OFFER);

  const handoffAnswerPromise = callee.waitFor(message => message.type === 'renegotiation_answer');
  caller.send({ type: 'renegotiation_answer', callId: calling.callId, answer: ANSWER });
  assert.deepEqual((await handoffAnswerPromise).answer, ANSWER);

  const endedAtCaller = caller.waitFor(message => message.type === 'ended');
  const endedAtCallee = callee.waitFor(message => message.type === 'ended');
  callee.send({ type: 'end', callId: calling.callId });
  assert.equal((await endedAtCaller).reason, 'peer_ended');
  assert.equal((await endedAtCallee).reason, 'peer_ended');
  assert.equal(signaling.activeCalls, 0);
});

test('VoIP signaling rejects duplicate device impersonation and invalid call actions', async t => {
  const { url } = await createSignalingServer(t);
  const deviceId = randomDeviceId();
  const owner = createPeer(url);
  await registerPeer(owner, deviceId);
  const impersonator = createPeer(url);
  t.after(() => {
    owner.close();
    impersonator.close();
  });
  await impersonator.open();
  const registrationError = impersonator.waitFor(message => message.type === 'error');
  impersonator.send({ type: 'register', deviceId, deviceSecret: 'e'.repeat(64) });
  assert.equal((await registrationError).code, 'REGISTRATION_FAILED');

  const caller = createPeer(url);
  t.after(() => caller.close());
  await registerPeer(caller, randomDeviceId());
  const unavailable = caller.waitFor(message => message.type === 'error');
  caller.send({
    type: 'invite',
    to: deviceId,
    offer: { type: 'answer', sdp: ANSWER.sdp }
  });
  assert.equal((await unavailable).code, 'CALL_UNAVAILABLE');
});
