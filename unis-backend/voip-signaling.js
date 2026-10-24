'use strict';

const crypto = require('node:crypto');
const fs = require('node:fs');
const path = require('node:path');
const { WebSocketServer, WebSocket } = require('ws');

const DEVICE_ID_PATTERN = /^[a-f0-9]{32}$/;
const DEVICE_SECRET_PATTERN = /^[a-f0-9]{64}$/;
const MAX_SDP_LENGTH = 12 * 1024;
const MAX_CANDIDATE_LENGTH = 4 * 1024;
const CALL_TIMEOUT_MS = 45_000;
const ACTIVE_CALL_TIMEOUT_MS = 4 * 60 * 60 * 1_000;
const MAX_BUFFERED_BYTES = 128 * 1024;

function createVoipDeviceRegistry({ filePath, secret, maxDevices = 10_000 }) {
  if (typeof filePath !== 'string' || !filePath.trim()) {
    throw new TypeError('A VoIP device registry file path is required.');
  }
  if (typeof secret !== 'string' || secret.length < 32) {
    throw new TypeError('A VoIP device registry secret must contain at least 32 characters.');
  }

  let records = {};
  if (fs.existsSync(filePath)) {
    const stored = JSON.parse(fs.readFileSync(filePath, 'utf8'));
    if (!stored || typeof stored !== 'object' || Array.isArray(stored)) {
      throw new Error('The VoIP device registry file has an invalid format.');
    }
    records = stored;
  }

  const credentialHash = (deviceId, deviceSecret) => crypto
    .createHmac('sha256', secret)
    .update(`${deviceId}\0${deviceSecret}`)
    .digest('hex');

  const persist = nextRecords => {
    fs.mkdirSync(path.dirname(filePath), { recursive: true });
    const temporaryPath = `${filePath}.${process.pid}.${crypto.randomBytes(6).toString('hex')}.tmp`;
    fs.writeFileSync(temporaryPath, JSON.stringify(nextRecords), { encoding: 'utf8', mode: 0o600 });
    fs.renameSync(temporaryPath, filePath);
  };

  return {
    register(deviceId, deviceSecret) {
      if (!DEVICE_ID_PATTERN.test(deviceId) || !DEVICE_SECRET_PATTERN.test(deviceSecret)) {
        return false;
      }
      const candidate = credentialHash(deviceId, deviceSecret);
      const existing = records[deviceId];
      if (existing) {
        return typeof existing === 'string' && timingSafeStringEqual(existing, candidate);
      }
      if (Object.keys(records).length >= maxDevices) return false;
      const nextRecords = { ...records, [deviceId]: candidate };
      persist(nextRecords);
      records = nextRecords;
      return true;
    },
    get size() {
      return Object.keys(records).length;
    }
  };
}

function timingSafeStringEqual(left, right) {
  const leftBuffer = Buffer.from(left, 'utf8');
  const rightBuffer = Buffer.from(right, 'utf8');
  return leftBuffer.length === rightBuffer.length && crypto.timingSafeEqual(leftBuffer, rightBuffer);
}

function validSessionDescription(value, expectedType) {
  return value &&
    typeof value === 'object' &&
    value.type === expectedType &&
    typeof value.sdp === 'string' &&
    value.sdp.length > 0 &&
    value.sdp.length <= MAX_SDP_LENGTH;
}

function attachVoipSignaling(server, {
  authorize,
  registry,
  maxConnections = 200,
  stunUrls = ['stun:stun.l.google.com:19302'],
  turnUrls = [],
  turnSharedSecret = '',
  path: websocketPath = '/ws/voip'
}) {
  if (typeof authorize !== 'function') throw new TypeError('A WebSocket authorization function is required.');
  if (!registry || typeof registry.register !== 'function') throw new TypeError('A VoIP device registry is required.');
  if (!Array.isArray(stunUrls) || stunUrls.some(url => typeof url !== 'string' || !/^stuns?:[^\s,]+$/i.test(url))) {
    throw new TypeError('VoIP STUN URLs must use the stun: or stuns: scheme.');
  }
  if (!Array.isArray(turnUrls) || turnUrls.some(url => typeof url !== 'string' || !/^turns?:[^\s,]+$/i.test(url))) {
    throw new TypeError('VoIP TURN URLs must use the turn: or turns: scheme.');
  }
  if (turnUrls.length && (typeof turnSharedSecret !== 'string' || turnSharedSecret.length < 32)) {
    throw new TypeError('A VoIP TURN shared secret of at least 32 characters is required.');
  }
  const websocketServer = new WebSocketServer({ noServer: true, maxPayload: 16 * 1024 });
  const clientsByDeviceId = new Map();
  const calls = new Map();
  const callByDeviceId = new Map();
  const connectionCount = new Set();

  const send = (client, payload) => {
    if (client.readyState !== WebSocket.OPEN) return false;
    if (client.bufferedAmount > MAX_BUFFERED_BYTES) {
      client.close(1013, 'Signaling client is too slow');
      return false;
    }
    client.send(JSON.stringify(payload), error => {
      if (error) {
        console.warn('VoIP signaling send failed:', error.message);
        client.terminate();
      }
    });
    return true;
  };

  const endCall = (call, reason, notify = true) => {
    if (!call || calls.get(call.id) !== call) return;
    clearTimeout(call.timeout);
    calls.delete(call.id);
    if (callByDeviceId.get(call.callerId) === call.id) callByDeviceId.delete(call.callerId);
    if (callByDeviceId.get(call.calleeId) === call.id) callByDeviceId.delete(call.calleeId);
    if (!notify) return;
    for (const deviceId of [call.callerId, call.calleeId]) {
      const peer = clientsByDeviceId.get(deviceId);
      if (peer) send(peer, { type: 'ended', callId: call.id, reason });
    }
  };

  server.on('upgrade', (request, socket, head) => {
    let pathname = '';
    try {
      pathname = new URL(request.url, 'https://localhost').pathname;
    } catch {
      socket.destroy();
      return;
    }
    if (pathname !== websocketPath) return;
    let authorized = false;
    try {
      authorized = authorize(request);
    } catch (error) {
      console.warn('VoIP signaling authorization failed:', error?.message || error);
    }
    if (!authorized) {
      socket.write('HTTP/1.1 401 Unauthorized\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }
    if (connectionCount.size >= maxConnections) {
      socket.write('HTTP/1.1 503 Service Unavailable\r\nConnection: close\r\n\r\n');
      socket.destroy();
      return;
    }
    websocketServer.handleUpgrade(request, socket, head, client => {
      websocketServer.emit('connection', client, request);
    });
  });

  websocketServer.on('connection', client => {
    connectionCount.add(client);
    let deviceId = '';
    let invalidRegistrationAttempts = 0;
    const messageTimes = [];

    client.on('message', (raw, isBinary) => {
      if (isBinary) {
        send(client, { type: 'error', code: 'INVALID_MESSAGE', message: 'Signaling messages must be JSON.' });
        return;
      }
      const now = Date.now();
      while (messageTimes.length && now - messageTimes[0] > 10_000) messageTimes.shift();
      messageTimes.push(now);
      if (messageTimes.length > 300) {
        client.close(1008, 'Signaling message rate exceeded');
        return;
      }

      let payload;
      try {
        payload = JSON.parse(raw.toString('utf8'));
      } catch {
        send(client, { type: 'error', code: 'INVALID_MESSAGE', message: 'Signaling message must be valid JSON.' });
        return;
      }
      if (!payload || typeof payload !== 'object' || Array.isArray(payload)) {
        send(client, { type: 'error', code: 'INVALID_MESSAGE', message: 'Signaling message must be an object.' });
        return;
      }

      if (!deviceId) {
        if (payload.type !== 'register' ||
            !DEVICE_ID_PATTERN.test(payload.deviceId || '') ||
            !DEVICE_SECRET_PATTERN.test(payload.deviceSecret || '') ||
            !registry.register(payload.deviceId, payload.deviceSecret)) {
          invalidRegistrationAttempts += 1;
          send(client, {
            type: 'error',
            code: 'REGISTRATION_FAILED',
            message: 'VoIP device registration failed.'
          });
          if (invalidRegistrationAttempts >= 3) client.close(1008, 'VoIP registration failed');
          return;
        }
        deviceId = payload.deviceId;
        const previous = clientsByDeviceId.get(deviceId);
        if (previous && previous !== client) previous.close(4001, 'Device reconnected');
        clientsByDeviceId.set(deviceId, client);
        const iceServers = stunUrls.map(url => ({ urls: url })).concat(turnUrls.length
          ? (() => {
            const expiresAt = Math.floor(Date.now() / 1_000) + 60 * 60;
            const username = `${expiresAt}:${deviceId}`;
            const credential = crypto.createHmac('sha1', turnSharedSecret)
              .update(username)
              .digest('base64');
            return turnUrls.map(url => ({ urls: url, username, credential }));
          })()
          : []);
        send(client, { type: 'registered', deviceId, iceServers });
        return;
      }

      if (payload.type === 'invite') {
        const targetId = payload.to;
        const target = typeof targetId === 'string' ? clientsByDeviceId.get(targetId) : null;
        if (!DEVICE_ID_PATTERN.test(targetId || '') || targetId === deviceId ||
            !validSessionDescription(payload.offer, 'offer') || !target ||
            callByDeviceId.has(deviceId) || callByDeviceId.has(targetId)) {
          send(client, {
            type: 'error',
            code: 'CALL_UNAVAILABLE',
            message: 'The requested UNIS device is unavailable or cannot accept a call.'
          });
          return;
        }
        const call = {
          id: crypto.randomUUID(),
          callerId: deviceId,
          calleeId: targetId,
          accepted: false,
          timeout: null
        };
        call.timeout = setTimeout(() => endCall(call, 'timeout'), CALL_TIMEOUT_MS);
        if (typeof call.timeout.unref === 'function') call.timeout.unref();
        calls.set(call.id, call);
        callByDeviceId.set(call.callerId, call.id);
        callByDeviceId.set(call.calleeId, call.id);
        if (!send(client, { type: 'calling', callId: call.id, peer: targetId })) {
          endCall(call, 'caller_unavailable', false);
          return;
        }
        if (!send(target, {
          type: 'incoming',
          callId: call.id,
          peer: deviceId,
          offer: payload.offer
        })) {
          endCall(call, 'callee_unavailable');
        }
        return;
      }

      const call = typeof payload.callId === 'string' && payload.callId.length === 36
        ? calls.get(payload.callId)
        : null;
      if (!call || (deviceId !== call.callerId && deviceId !== call.calleeId)) {
        send(client, { type: 'error', code: 'CALL_NOT_FOUND', message: 'The VoIP call is no longer active.' });
        return;
      }
      const peerId = deviceId === call.callerId ? call.calleeId : call.callerId;
      const peer = clientsByDeviceId.get(peerId);
      if (!peer) {
        endCall(call, 'peer_disconnected');
        return;
      }

      if (payload.type === 'accept' && deviceId === call.calleeId && !call.accepted) {
        call.accepted = true;
        clearTimeout(call.timeout);
        call.timeout = setTimeout(() => endCall(call, 'timeout'), ACTIVE_CALL_TIMEOUT_MS);
        if (typeof call.timeout.unref === 'function') call.timeout.unref();
        send(peer, { type: 'accepted', callId: call.id });
        return;
      }
      if (payload.type === 'reject' && deviceId === call.calleeId && !call.accepted) {
        endCall(call, 'rejected');
        return;
      }
      if (payload.type === 'answer' && deviceId === call.calleeId &&
          call.accepted && validSessionDescription(payload.answer, 'answer')) {
        send(peer, { type: 'answer', callId: call.id, answer: payload.answer });
        return;
      }
      if (payload.type === 'renegotiation_offer' && deviceId === call.calleeId &&
          call.accepted && validSessionDescription(payload.offer, 'offer')) {
        send(peer, { type: 'renegotiation_offer', callId: call.id, offer: payload.offer });
        return;
      }
      if (payload.type === 'renegotiation_answer' && deviceId === call.callerId &&
          call.accepted && validSessionDescription(payload.answer, 'answer')) {
        send(peer, { type: 'renegotiation_answer', callId: call.id, answer: payload.answer });
        return;
      }
      if (payload.type === 'candidate' &&
          payload.candidate && typeof payload.candidate === 'object' &&
          typeof payload.candidate.candidate === 'string' &&
          payload.candidate.candidate.length <= MAX_CANDIDATE_LENGTH &&
          (payload.candidate.sdpMid == null ||
            (typeof payload.candidate.sdpMid === 'string' && payload.candidate.sdpMid.length <= 64)) &&
          (payload.candidate.sdpMLineIndex == null ||
            (Number.isInteger(payload.candidate.sdpMLineIndex) && payload.candidate.sdpMLineIndex >= 0))) {
        send(peer, { type: 'candidate', callId: call.id, candidate: payload.candidate });
        return;
      }
      if (payload.type === 'end') {
        endCall(call, 'peer_ended');
        return;
      }
      send(client, { type: 'error', code: 'INVALID_STATE', message: 'That signaling action is not valid now.' });
    });

    client.on('close', () => {
      connectionCount.delete(client);
      if (deviceId && clientsByDeviceId.get(deviceId) === client) {
        clientsByDeviceId.delete(deviceId);
      }
      const callId = deviceId ? callByDeviceId.get(deviceId) : null;
      if (callId) endCall(calls.get(callId), 'peer_disconnected');
    });
    client.on('error', error => {
      console.warn('VoIP signaling socket failed:', error.message);
    });
  });

  return {
    websocketServer,
    close() {
      for (const call of calls.values()) endCall(call, 'server_shutdown', false);
      for (const client of connectionCount) client.terminate();
      websocketServer.close();
    },
    get activeCalls() {
      return calls.size;
    },
    get connectedDevices() {
      return clientsByDeviceId.size;
    }
  };
}

module.exports = {
  createVoipDeviceRegistry,
  attachVoipSignaling
};
