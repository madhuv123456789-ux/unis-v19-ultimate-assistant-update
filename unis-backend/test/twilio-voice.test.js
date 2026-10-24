const assert = require('node:assert/strict');
const express = require('express');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const {
  createTwilioVoiceRouter,
  expectedTwilioSignature,
  normalizeE164,
  verifyTwilioSignature
} = require('../twilio-voice');

const accountSid = `AC${'a'.repeat(32)}`;
const authToken = 'twilio-test-auth-token-with-enough-length';
const callerId = '+14155550100';
const ownerNumber = '+14155550101';
const publicBaseUrl = 'https://voice.example.test';
const inboundCallSid = `CA${'b'.repeat(32)}`;

function startServer(router) {
  const app = express();
  app.use('/api/twilio/voice', router);
  return new Promise((resolve, reject) => {
    const server = http.createServer(app);
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => resolve(server));
  });
}

function post(server, path, parameters, signature, authorization) {
  const body = new URLSearchParams(parameters).toString();
  return new Promise((resolve, reject) => {
    const request = http.request({
      hostname: '127.0.0.1',
      port: server.address().port,
      path,
      method: 'POST',
      headers: {
        'Content-Type': 'application/x-www-form-urlencoded',
        'Content-Length': Buffer.byteLength(body),
        'X-Twilio-Signature': signature,
        ...(authorization ? { Authorization: authorization } : {})
      }
    }, response => {
      let text = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { text += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, body: text }));
    });
    request.once('error', reject);
    request.end(body);
  });
}

function jsonPost(server, path, payload, authorization) {
  const body = JSON.stringify(payload);
  return new Promise((resolve, reject) => {
    const request = http.request({
      hostname: '127.0.0.1',
      port: server.address().port,
      path,
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'Content-Length': Buffer.byteLength(body),
        Authorization: authorization
      }
    }, response => {
      let text = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { text += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, body: text }));
    });
    request.once('error', reject);
    request.end(body);
  });
}

function get(server, path, authorization) {
  return new Promise((resolve, reject) => {
    http.get({
      hostname: '127.0.0.1',
      port: server.address().port,
      path,
      headers: { Authorization: authorization }
    }, response => {
      let text = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { text += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, body: text }));
    }).once('error', reject);
  });
}

function signedPost(server, path, parameters, externalUrl = `${publicBaseUrl}${path}`) {
  const signature = expectedTwilioSignature(authToken, externalUrl, parameters);
  return post(server, path, parameters, signature);
}

function createRouter(options = {}) {
  return createTwilioVoiceRouter({
    accountSid,
    authToken,
    fromNumber: callerId,
    ownerNumber,
    publicBaseUrl,
    enabled: true,
    voiceLanguage: 'en-US',
    ownerAppTokenConfigured: options.ownerApprovalMode === 'app',
    logger: { warn() {}, error() {} },
    messageEncryptionKey: options.ownerApprovalMode === 'app'
      ? 'test-stable-message-encryption-key-123456'
      : '',
    askAi: async () => 'I can help with that. What would you like the owner to know?',
    ...options
  });
}

function stateFromXml(xml, endpoint) {
  const escapedUrl = xml.match(new RegExp(`action="([^"]*/${endpoint}[^"]*)"`));
  assert.ok(escapedUrl, `Expected a ${endpoint} action URL`);
  const url = new URL(escapedUrl[1].replace(/&amp;/g, '&'));
  return { path: `${url.pathname}${url.search}`, token: url.searchParams.get('state') };
}

test('Twilio request signatures are timing-safe and reject modified form data', () => {
  const url = `${publicBaseUrl}/api/twilio/voice/incoming`;
  const parameters = { CallSid: inboundCallSid, To: callerId };
  const signature = expectedTwilioSignature(authToken, url, parameters);

  assert.equal(verifyTwilioSignature(authToken, url, parameters, signature), true);
  assert.equal(verifyTwilioSignature(authToken, url, { ...parameters, To: ownerNumber }, signature), false);
  assert.equal(verifyTwilioSignature(authToken, url, parameters, ''), false);
});

test('E.164 validation accepts international numbers and rejects malformed values', () => {
  assert.equal(normalizeE164('+14155550100'), '+14155550100');
  assert.equal(normalizeE164('14155550100'), '');
  assert.equal(normalizeE164('+0123'), '');
  assert.equal(normalizeE164('+1 (415) 555-0100'), '');
});

test('incoming webhook rejects unsigned requests and greets signed calls with a speech gather', async t => {
  const server = await startServer(createRouter());
  t.after(() => server.close());

  const unsigned = await post(server, '/api/twilio/voice/incoming', { CallSid: inboundCallSid }, 'invalid');
  assert.equal(unsigned.status, 403);

  const parameters = { CallSid: inboundCallSid, To: callerId, From: '+14155550102' };
  const response = await signedPost(server, '/api/twilio/voice/incoming', parameters);
  assert.equal(response.status, 200);
  assert.match(response.body, /automated assistant/);
  assert.match(response.body, /input="speech"/);
  assert.match(response.body, /\/api\/twilio\/voice\/turn\?state=/);
});

test('caller speech gets an escaped AI reply and a signed-state follow-up gather', async t => {
  let receivedPrompt = '';
  const router = createRouter({
    askAi: async ({ message, history }) => {
      receivedPrompt = message;
      assert.deepEqual(history, []);
      return 'Hello <caller> & welcome.';
    }
  });
  const server = await startServer(router);
  t.after(() => server.close());

  const incoming = await signedPost(server, '/api/twilio/voice/incoming', { CallSid: inboundCallSid });
  const action = stateFromXml(incoming.body, 'turn');
  const path = action.path;
  const parameters = { CallSid: inboundCallSid, SpeechResult: 'I need help with a delivery.' };
  const response = await signedPost(server, path, parameters);

  assert.equal(response.status, 200);
  assert.match(receivedPrompt, /I need help with a delivery/);
  assert.match(response.body, /Hello &lt;caller&gt; &amp; welcome\./);
  assert.match(response.body, /input="speech"/);
});

test('streaming webhook returns an authenticated bidirectional Media Streams connection', async t => {
  const router = createRouter({ streamingEnabled: true, liveApiKeyConfigured: true });
  const server = await startServer(router);
  t.after(() => server.close());

  const response = await signedPost(server, '/api/twilio/voice/streaming', {
    CallSid: inboundCallSid,
    From: '+14155550102'
  });
  assert.equal(response.status, 200);
  assert.match(response.body, /<Connect><Stream url="wss:\/\/voice\.example\.test\/ws\/twilio-media">/);
  const token = response.body.match(/<Parameter name="streamToken" value="([^"]+)"\/>/)?.[1];
  assert.ok(token);
  assert.ok(router.consumeMediaStreamToken(token, inboundCallSid));
  assert.equal(router.consumeMediaStreamToken(token, inboundCallSid), null);
  assert.equal(router.consumeMediaStreamToken(token, `CA${'f'.repeat(32)}`), null);
});

test('caller may approve an owner callback and the owner can join the same private conference', async t => {
  let outboundRequest;
  const conferenceRequests = [];
  const router = createRouter({
    askAi: async () => 'I can help. What is your question?',
    fetchImpl: async (url, options) => {
      if (String(url).endsWith('/Calls.json')) {
        outboundRequest = { url, options };
        return { ok: true, json: async () => ({ sid: `CA${'c'.repeat(32)}` }) };
      }
      conferenceRequests.push({ url: String(url), options });
      if (!options?.method) {
        const room = new URL(String(url)).searchParams.get('FriendlyName');
        return {
          ok: true,
          json: async () => ({
            conferences: [{ friendly_name: room, sid: `CF${'e'.repeat(32)}` }]
          })
        };
      }
      return { ok: true };
    }
  });
  const server = await startServer(router);
  t.after(() => server.close());

  const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
    CallSid: inboundCallSid,
    From: '+14155550102'
  });
  const firstTurn = stateFromXml(incoming.body, 'turn');
  const requestOwner = await signedPost(
    server,
    firstTurn.path,
    { CallSid: inboundCallSid, SpeechResult: 'I want to talk to the owner.' }
  );
  assert.match(requestOwner.body, /briefly tell me why you are calling/);

  const purposeTurn = stateFromXml(requestOwner.body, 'turn');
  const providedPurpose = await signedPost(
    server,
    purposeTurn.path,
    { CallSid: inboundCallSid, SpeechResult: 'I need help changing my bus booking.' }
  );
  assert.match(providedPurpose.body, /ask them to join this call now/);

  const approvalTurn = stateFromXml(providedPurpose.body, 'turn');
  const accepted = await signedPost(
    server,
    approvalTurn.path,
    { CallSid: inboundCallSid, SpeechResult: 'Yes, please.' }
  );
  const room = accepted.body.match(/<Conference\b[^>]*>([^<]+)<\/Conference>/)?.[1];
  assert.equal(accepted.status, 200);
  assert.ok(room);
  assert.ok(outboundRequest);
  assert.match(outboundRequest.options.headers.Authorization, /^Basic /);
  assert.match(accepted.body, /<Conference/);
  assert.match(accepted.body, /Please hold while I call the owner/);

  const outboundForm = new URLSearchParams(outboundRequest.options.body);
  const ownerUrl = new URL(outboundForm.get('Url'));
  const ownerPath = `${ownerUrl.pathname}${ownerUrl.search}`;
  const childCallSid = `CA${'d'.repeat(32)}`;
  const ownerParams = { CallSid: childCallSid, From: callerId, To: ownerNumber };
  const ownerScreen = await signedPost(server, ownerPath, ownerParams, ownerUrl.toString());
  assert.equal(ownerScreen.status, 200);
  assert.match(ownerScreen.body, /Press 1 to join the call/);
  assert.match(ownerScreen.body, /\+14155550102/);
  assert.match(ownerScreen.body, /I need help changing my bus booking/);

  const ownerChoice = stateFromXml(ownerScreen.body, 'owner-choice');
  const ownerChoiceUrl = new URL(ownerChoice.path, publicBaseUrl);
  const ownerChoiceParams = { CallSid: childCallSid, Digits: '1' };
  const joined = await signedPost(
    server,
    ownerChoice.path,
    ownerChoiceParams,
    ownerChoiceUrl.toString()
  );
  assert.equal(joined.status, 200);
  assert.match(joined.body, /Connecting you to the caller now/);
  assert.ok(joined.body.includes(`<Conference beep="false" endConferenceOnExit="false" waitUrl="${publicBaseUrl}/api/twilio/voice/hold" maxParticipants="2">${room}</Conference>`));

  const statusUrl = new URL(outboundForm.get('StatusCallback'));
  const statusPath = `${statusUrl.pathname}${statusUrl.search}`;
  const statusParameters = { CallSid: childCallSid, CallStatus: 'completed' };
  const status = await signedPost(server, statusPath, statusParameters, statusUrl.toString());
  assert.equal(status.status, 204);
  assert.equal(conferenceRequests.length, 2);
  assert.match(conferenceRequests[1].options.body.toString(), /Status=completed/);
});

test('caller can decline an owner callback without claiming a message was delivered', async t => {
  let outboundCalls = 0;
  const server = await startServer(createRouter({
    fetchImpl: async () => {
      outboundCalls += 1;
      throw new Error('Owner call should not start after caller declines');
    }
  }));
  t.after(() => server.close());

  const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
    CallSid: inboundCallSid,
    From: '+14155550102'
  });
  const firstTurn = stateFromXml(incoming.body, 'turn');
  const requestOwner = await signedPost(server, firstTurn.path, {
    CallSid: inboundCallSid,
    SpeechResult: 'I want to talk to the owner.'
  });
  const purposeTurn = stateFromXml(requestOwner.body, 'turn');
  const providedPurpose = await signedPost(server, purposeTurn.path, {
    CallSid: inboundCallSid,
    SpeechResult: 'I need help with a booking.'
  });
  const approvalTurn = stateFromXml(providedPurpose.body, 'turn');
  const declined = await signedPost(server, approvalTurn.path, {
    CallSid: inboundCallSid,
    SpeechResult: 'No, thanks.'
  });

  assert.equal(declined.status, 200);
  assert.match(declined.body, /I will not contact the owner/);
  assert.doesNotMatch(declined.body, /pass along|leave a message/i);
  assert.equal(outboundCalls, 0);
});

  test('app approval notifies the owner and accepted calls ring the owner into the conference', async t => {
    let pushPayload;
    let outgoingCall;
    const router = createRouter({
      ownerApprovalMode: 'app',
      authorizeOwnerApp: req => req.get('Authorization') === 'Bearer app-test-token',
      sendOwnerNotification: async payload => {
        pushPayload = payload;
        return true;
      },
      fetchImpl: async (url, options) => {
        outgoingCall = { url: String(url), options };
        return { ok: true, json: async () => ({ sid: `CA${'c'.repeat(32)}` }) };
      }
    });
    const server = await startServer(router);
    t.after(() => server.close());

    const registration = await jsonPost(
      server,
      '/api/twilio/voice/app/register',
      { token: 'f'.repeat(120) },
      'Bearer app-test-token'
    );
    assert.equal(registration.status, 200);

    const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
      CallSid: inboundCallSid,
      From: '+14155550102'
    });
    assert.match(incoming.body, /UNIS AI assistant/);
    const detailsAction = stateFromXml(incoming.body, 'turn');
    const name = await signedPost(server, detailsAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Alex'
    });
    assert.equal(name.status, 200);
    assert.match(name.body, /why are you calling/i);
    const purposeAction = stateFromXml(name.body, 'turn');
    const details = await signedPost(server, purposeAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'I need help with a booking.'
    });
    assert.equal(details.status, 200);
    assert.match(details.body, /Please hold while they decide/);
    assert.match(details.body, /<Conference/);
    assert.equal(pushPayload.type, 'call_approval');
    assert.equal(pushPayload.callerNumber, '+14155550102');
    assert.equal(pushPayload.callerName, 'Alex');
    assert.equal(pushPayload.purpose, 'I need help with a booking.');

    const accepted = await jsonPost(
      server,
      '/api/twilio/voice/app/decision',
      { approvalId: pushPayload.approvalId, decision: 'accept' },
      'Bearer app-test-token'
    );
    assert.equal(accepted.status, 200);
    assert.ok(outgoingCall.url.endsWith('/Calls.json'));
    const outgoingForm = new URLSearchParams(outgoingCall.options.body);
    const ownerUrl = new URL(outgoingForm.get('Url'));
    const ownerPath = `${ownerUrl.pathname}${ownerUrl.search}`;
    const ownerCallSid = `CA${'d'.repeat(32)}`;
    const ownerScreen = await signedPost(
      server,
      ownerPath,
      { CallSid: ownerCallSid, From: callerId, To: ownerNumber },
      ownerUrl.toString()
    );
    assert.equal(ownerScreen.status, 200);
    assert.match(ownerScreen.body, /Connecting you now/);
    assert.doesNotMatch(ownerScreen.body, /Press 1 to join/);
  });

  test('rejecting an app approval sends the caller to leave a message', async t => {
    const pushes = [];
    let callUpdate;
    const messageStoreDirectory = fs.mkdtempSync(path.join(os.tmpdir(), 'unis-call-messages-'));
    const messageStorePath = path.join(messageStoreDirectory, 'messages.json');
    const router = createRouter({
      ownerApprovalMode: 'app',
      messageStorePath,
      authorizeOwnerApp: req => req.get('Authorization') === 'Bearer app-test-token',
      sendOwnerNotification: async payload => {
        pushes.push(payload);
        return true;
      },
      fetchImpl: async (url, options) => {
        callUpdate = { url: String(url), options };
        return { ok: true };
      }
    });
    const server = await startServer(router);
    t.after(() => server.close());

    await jsonPost(
      server,
      '/api/twilio/voice/app/register',
      { token: 'e'.repeat(120) },
      'Bearer app-test-token'
    );
    const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
      CallSid: inboundCallSid,
      From: '+14155550102'
    });
    const detailsAction = stateFromXml(incoming.body, 'turn');
    const name = await signedPost(server, detailsAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Alex'
    });
    const purposeAction = stateFromXml(name.body, 'turn');
    await signedPost(server, purposeAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Calling about a delivery.'
    });

    const rejected = await post(
      server,
      '/api/twilio/voice/app/decision',
      { approvalId: pushes[0].approvalId, decision: 'reject' },
      '',
      'Bearer app-test-token'
    );
    assert.equal(rejected.status, 200);
    assert.match(callUpdate.url, new RegExp(`/Calls/${inboundCallSid}\\.json$`));
    const updateTwiml = new URLSearchParams(callUpdate.options.body).get('Twiml');
    assert.match(updateTwiml, /unable to take your call/);
    const messageAction = stateFromXml(updateTwiml, 'message');

    const message = await signedPost(server, messageAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Please call me back this afternoon.'
    });
    assert.equal(message.status, 200);
    assert.match(message.body, /noted your message/);
    assert.equal(pushes[1].type, 'call_message');
    assert.match(pushes[1].message, /call me back this afternoon/);
    const inbox = await get(server, '/api/twilio/voice/app/messages', 'Bearer app-test-token');
    assert.equal(inbox.status, 200);
    const messages = JSON.parse(inbox.body).messages;
    assert.equal(messages.length, 1);
    assert.match(messages[0].message, /call me back this afternoon/);
    const restartedServer = await startServer(createRouter({
      ownerApprovalMode: 'app',
      messageStorePath,
      authorizeOwnerApp: req => req.get('Authorization') === 'Bearer app-test-token',
      sendOwnerNotification: async () => true
    }));
    t.after(() => restartedServer.close());
    const restoredInbox = await get(
      restartedServer,
      '/api/twilio/voice/app/messages',
      'Bearer app-test-token'
    );
    assert.match(restoredInbox.body, /call me back this afternoon/);
    const acknowledged = await jsonPost(
      server,
      '/api/twilio/voice/app/messages/ack',
      { messageIds: [messages[0].id] },
      'Bearer app-test-token'
    );
    assert.equal(acknowledged.status, 200);
    const emptyInbox = await get(server, '/api/twilio/voice/app/messages', 'Bearer app-test-token');
    assert.deepEqual(JSON.parse(emptyInbox.body).messages, []);
    t.after(() => fs.rmSync(messageStoreDirectory, { recursive: true, force: true }));
  });

  test('unregistered owner devices receive no approval prompt and callers can leave a message', async t => {
    const router = createRouter({
      ownerApprovalMode: 'app',
      authorizeOwnerApp: req => req.get('Authorization') === 'Bearer app-test-token',
      sendOwnerNotification: async () => true
    });
    const server = await startServer(router);
    t.after(() => server.close());

    const unauthorized = await jsonPost(
      server,
      '/api/twilio/voice/app/register',
      { token: 'f'.repeat(120) },
      'Bearer wrong-token'
    );
    assert.equal(unauthorized.status, 401);
    assert.equal((await get(server, '/api/twilio/voice/app/messages', '')).status, 401);
    assert.equal((await jsonPost(
      server,
      '/api/twilio/voice/app/decision',
      { approvalId: 'not-an-approval', decision: 'accept' },
      ''
    )).status, 401);
    assert.equal((await jsonPost(
      server,
      '/api/twilio/voice/app/messages/ack',
      { messageIds: ['not-a-message'] },
      ''
    )).status, 401);
    assert.equal((await jsonPost(
      server,
      '/api/twilio/voice/app/unregister',
      { token: 'f'.repeat(120) },
      ''
    )).status, 401);

    const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
      CallSid: inboundCallSid,
      From: '+14155550102'
    });

    test('owner enrollment can remove a previously registered push device', async t => {
      const deviceToken = 'f'.repeat(120);
      const messageStoreDirectory = fs.mkdtempSync(path.join(os.tmpdir(), 'unis-call-devices-'));
      const router = createRouter({
        ownerApprovalMode: 'app',
        deviceTokenStorePath: path.join(messageStoreDirectory, 'devices.json'),
        authorizeOwnerApp: req => req.get('Authorization') === '******',
        sendOwnerNotification: async () => true
      });
      const server = await startServer(router);
      t.after(() => {
        server.close();
        fs.rmSync(messageStoreDirectory, { recursive: true, force: true });
      });

      assert.equal((await jsonPost(
        server,
        '/api/twilio/voice/app/register',
        { token: deviceToken },
        '******'
      )).status, 200);
      assert.equal((await jsonPost(
        server,
        '/api/twilio/voice/app/unregister',
        { token: deviceToken },
        '******'
      )).status, 200);
      const persistedTokens = JSON.parse(fs.readFileSync(path.join(messageStoreDirectory, 'devices.json'), 'utf8'));
      assert.deepEqual(persistedTokens, []);
    });

    test('app approval mode stays disabled until an owner-only token is configured', async t => {
      const router = createRouter({
        ownerApprovalMode: 'app',
        ownerAppTokenConfigured: false,
        authorizeOwnerApp: () => true,
        sendOwnerNotification: async () => true
      });
      const server = await startServer(router);
      t.after(() => server.close());
      const health = await get(server, '/api/twilio/voice/health', 'untrusted-shared-app-token');
      assert.equal(health.status, 200);
      assert.equal(JSON.parse(health.body).configured, false);
    });
    const detailsAction = stateFromXml(incoming.body, 'turn');
    const name = await signedPost(server, detailsAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Alex'
    });
    const purposeAction = stateFromXml(name.body, 'turn');
    const response = await signedPost(server, purposeAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Needs help with a booking.'
    });
    assert.match(response.body, /could not reach the owner/);
    assert.match(response.body, /Please say your message/);
  });

  test('missed app approval times out into caller message capture', async t => {
    const pushes = [];
    let callUpdate;
    const router = createRouter({
      ownerApprovalMode: 'app',
      authorizeOwnerApp: req => req.get('Authorization') === 'Bearer app-test-token',
      sendOwnerNotification: async payload => {
        pushes.push(payload);
        return true;
      },
      approvalTimeoutMs: 1000,
      fetchImpl: async (url, options) => {
        callUpdate = { url: String(url), options };
        return { ok: true };
      }
    });
    const server = await startServer(router);
    t.after(() => server.close());

    await jsonPost(
      server,
      '/api/twilio/voice/app/register',
      { token: 'd'.repeat(120) },
      'Bearer app-test-token'
    );
    const incoming = await signedPost(server, '/api/twilio/voice/incoming', {
      CallSid: inboundCallSid,
      From: '+14155550102'
    });
    const detailsAction = stateFromXml(incoming.body, 'turn');
    const name = await signedPost(server, detailsAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Alex'
    });
    const purposeAction = stateFromXml(name.body, 'turn');
    await signedPost(server, purposeAction.path, {
      CallSid: inboundCallSid,
      SpeechResult: 'Calling about a delivery.'
    });
    await new Promise(resolve => setTimeout(resolve, 1100));

    assert.equal(pushes.length, 1);
    assert.ok(callUpdate);
    const updatedTwiml = new URLSearchParams(callUpdate.options.body).get('Twiml');
    assert.match(updatedTwiml, /owner is unavailable/i);
    assert.match(updatedTwiml, /\/api\/twilio\/voice\/message\?state=/);
  });

  test('Twilio voice remains unconfigured when it is explicitly disabled', async t => {
  const server = await startServer(createRouter({ enabled: false }));
  t.after(() => server.close());

  const response = await new Promise((resolve, reject) => {
    http.get({
      hostname: '127.0.0.1',
      port: server.address().port,
      path: '/api/twilio/voice/health'
    }, result => {
      let body = '';
      result.setEncoding('utf8');
      result.on('data', chunk => { body += chunk; });
      result.on('end', () => resolve({ status: result.statusCode, body }));
    }).once('error', reject);
  });
  assert.equal(response.status, 200);
  assert.deepEqual(JSON.parse(response.body), {
    enabled: false,
    configured: true,
    missingConfiguration: ['TWILIO_VOICE_ENABLED'],
    streamingReady: false,
    streamingMissingConfiguration: [
      'TWILIO_VOICE_ENABLED',
      'TWILIO_LIVE_STREAMING_ENABLED',
      'GEMINI_API_KEY'
    ],
    interactionMode: 'speech-gather',
    bidirectionalStreaming: false
  });
});

test('voice health identifies missing setup without exposing credential values', async t => {
  const server = await startServer(createTwilioVoiceRouter({
    enabled: true,
    logger: { warn() {}, error() {} }
  }));
  t.after(() => server.close());

  const response = await get(server, '/api/twilio/voice/health', 'not-a-secret');
  assert.equal(response.status, 200);
  const health = JSON.parse(response.body);
  assert.equal(health.enabled, false);
  assert.equal(health.configured, false);
  assert.deepEqual(health.missingConfiguration, [
    'TWILIO_ACCOUNT_SID',
    'TWILIO_AUTH_TOKEN',
    'TWILIO_VOICE_NUMBER',
    'UNIS_OWNER_PHONE_NUMBER',
    'PUBLIC_BASE_URL',
    'AI_PROVIDER'
  ]);
  assert.equal(health.interactionMode, 'speech-gather');
  assert.equal(health.bidirectionalStreaming, false);
  assert.equal(JSON.stringify(health).includes(authToken), false);
});
