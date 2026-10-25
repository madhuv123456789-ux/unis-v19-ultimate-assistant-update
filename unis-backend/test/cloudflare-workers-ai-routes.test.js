const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

process.env.NODE_ENV = 'test';
process.env.BACKEND_TOKEN = 'cloudflare-test-backend-token-32-chars';
process.env.GEMINI_API_KEY = 'test-gemini-api-key';
process.env.GEMINI_FALLBACK_ON_PROVIDER_FAILURE = 'true';
process.env.LOCAL_AI_PROVIDER = 'none';
process.env.AZURE_AI_ENDPOINT = '';
process.env.AZURE_AI_DEPLOYMENT = '';
process.env.AZURE_AI_API_KEY = '';
process.env.CLOUDFLARE_AI_ACCOUNT_ID = '0123456789abcdef0123456789abcdef';
process.env.CLOUDFLARE_AI_API_TOKEN = 'test-cloudflare-token';
process.env.CLOUDFLARE_AI_MODEL = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
process.env.RATE_LIMIT_MAX = '120';
process.env.CORS_ORIGINS = '';
process.env.AI_AUDIT_DB_PATH = path.join(os.tmpdir(), `unis-cf-ai-audit-${process.pid}.sqlite`);
for (const suffix of ['', '-shm', '-wal']) {
  fs.rmSync(`${process.env.AI_AUDIT_DB_PATH}${suffix}`, { force: true });
}

const nativeFetch = global.fetch;
const outboundRequests = [];
let cloudflareResponseStatus = 200;
global.fetch = async (url, init) => {
  outboundRequests.push({ url: String(url), init });
  if (String(url).startsWith('https://api.cloudflare.com/')) {
    const responseBody = cloudflareResponseStatus === 200
      ? { success: true, result: { response: 'Cloudflare Workers AI is working.' }, errors: [] }
      : { success: false, errors: [{ message: 'Workers AI is rate limited.' }] };
    return new Response(JSON.stringify(responseBody), {
      status: cloudflareResponseStatus,
      headers: { 'content-type': 'application/json' }
    });
  }
  return new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: 'Gemini fallback is working.' }] } }]
  }), { status: 200, headers: { 'content-type': 'application/json' } });
};

const { app } = require('../server');
global.fetch = nativeFetch;

function request(server, requestPath, options = {}) {
  return new Promise((resolve, reject) => {
    const outgoing = http.request({
      hostname: '127.0.0.1',
      port: server.address().port,
      path: requestPath,
      method: options.method || 'GET',
      headers: options.headers || {}
    }, response => {
      let body = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { body += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, headers: response.headers, body }));
    });
    outgoing.on('error', reject);
    outgoing.end(options.body);
  });
}

function startServer() {
  return new Promise((resolve, reject) => {
    const server = app.listen(0, '127.0.0.1');
    server.once('listening', () => resolve(server));
    server.once('error', reject);
  });
}

test('authenticated assistant orchestration uses Cloudflare Workers AI', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify({ message: 'Hello', language: 'en-US' })
  });
  assert.equal(response.status, 200);
  const body = JSON.parse(response.body);
  assert.equal(body.success, true);
  assert.equal(body.answer, 'Cloudflare Workers AI is working.');
  assert.equal(body.metadata.provider, 'cloudflare-workers-ai');
  assert.ok(Number.isFinite(body.metadata.serverElapsedMs));
  assert.match(response.headers['server-timing'], /app;dur=\d+, ai;dur=\d+/);
  assert.match(outboundRequests[0].url, /\/accounts\/0123456789abcdef0123456789abcdef\/ai\/run\/@cf\/meta\/llama-3\.3-70b-instruct-fp8-fast$/);
  assert.equal(outboundRequests[0].init.headers.Authorization, 'Bearer test-cloudflare-token');
});

test('falls back to Gemini when Cloudflare Workers AI is rate limited and fallback is enabled', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  cloudflareResponseStatus = 429;
  global.fetch = async (url, init) => {
    if (String(url).startsWith('https://generativelanguage.googleapis.com/')) {
      outboundRequests.push({ url: String(url), init });
      return new Response(JSON.stringify({
        candidates: [{ content: { parts: [{ text: 'Gemini fallback is working.' }] } }]
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    return nativeFetch(url, init);
  };
  t.after(() => {
    global.fetch = originalFetch;
    cloudflareResponseStatus = 200;
    server.close();
  });

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify({ message: 'Explain why the sky is blue', language: 'en-US' })
  });

  assert.equal(response.status, 200, response.body);
  const body = JSON.parse(response.body);
  assert.equal(body.success, true);
  assert.equal(body.answer, 'Gemini fallback is working.');
  assert.equal(body.metadata.provider, 'gemini');
  assert.equal(body.metadata.fallbackFrom, 'cloudflare-workers-ai');
  assert.equal(body.metadata.fallbackReason, 'RATE_LIMITED');
  assert.ok(outboundRequests.some(item => item.url.startsWith('https://generativelanguage.googleapis.com/')));
});

test('chat endpoint reports Gemini when its fallback answers the request', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  cloudflareResponseStatus = 429;
  global.fetch = async (url, init) => {
    if (String(url).startsWith('https://generativelanguage.googleapis.com/')) {
      outboundRequests.push({ url: String(url), init });
      return new Response(JSON.stringify({
        candidates: [{ content: { parts: [{ text: 'Gemini chat fallback is working.' }] } }]
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
    return nativeFetch(url, init);
  };
  t.after(() => {
    global.fetch = originalFetch;
    cloudflareResponseStatus = 200;
    server.close();
  });

  const response = await request(server, '/api/chat', {
    method: 'POST',
    headers: {
      authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify({ message: 'Explain why the sky is blue', language: 'en-US' })
  });

  assert.equal(response.status, 200, response.body);
  const body = JSON.parse(response.body);
  assert.equal(body.text, 'Gemini chat fallback is working.');
  assert.equal(body.provider, 'gemini');
});

test('chat identity routes use the configured display name without exposing the provider', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const initialOutboundRequestCount = outboundRequests.length;
  const authHeaders = {
    authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
    'content-type': 'application/json'
  };

  const chatResponse = await request(server, '/api/chat', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ message: 'Are you Meta AI?', language: 'en-US', assistantName: 'Lilis' })
  });
  assert.equal(chatResponse.status, 200);
  const chatBody = JSON.parse(chatResponse.body);
  assert.equal(chatBody.provider, 'unis');
  assert.equal(chatBody.text, 'I’m Lilis, your personal AI assistant.');
  assert.doesNotMatch(chatBody.text, /Meta AI/u);

  const streamResponse = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ message: 'మీ డెవలపర్ ఎవరు?', language: 'te-IN', assistantName: 'Lilis' })
  });
  assert.equal(streamResponse.status, 200);
  assert.match(streamResponse.headers['content-type'], /text\/event-stream/u);
  assert.match(streamResponse.body, /Anithyagah Tech Solutions/u);
  assert.match(streamResponse.body, /Lilis/u);

  const orchestrationResponse = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ message: 'Who are you?', language: 'en-US', assistantName: 'Lilis' })
  });
  assert.equal(orchestrationResponse.status, 200);
  assert.match(JSON.parse(orchestrationResponse.body).answer, /I’m Lilis/u);

  const liveResponse = await request(server, '/api/live/chat', {
    method: 'POST',
    headers: authHeaders,
    body: JSON.stringify({ message: 'Who are you?', language: 'en-US', assistantName: 'Lilis' })
  });
  assert.equal(liveResponse.status, 200);
  assert.match(JSON.parse(liveResponse.body).text, /I’m Lilis/u);
  assert.equal(outboundRequests.length, initialOutboundRequestCount);
});

test('authenticated AI health reports Workers AI as configured', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const response = await request(server, '/api/ai/health', {
    headers: { authorization: `Bearer ${process.env.BACKEND_TOKEN}` }
  });
  assert.equal(response.status, 200);
  assert.deepEqual(JSON.parse(response.body), {
    ok: true,
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    provider: 'cloudflare-workers-ai',
    status: 'AI_PROVIDER_CONFIGURED'
  });
});
