const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

process.env.NODE_ENV = 'test';
process.env.BACKEND_TOKEN = 'azure-test-backend-token-32-characters';
process.env.GEMINI_API_KEY = '';
process.env.LOCAL_AI_PROVIDER = 'none';
process.env.AZURE_AI_ENDPOINT = 'https://test-resource.openai.azure.com';
process.env.AZURE_AI_DEPLOYMENT = 'test-chat';
process.env.AZURE_AI_API_KEY = 'test-azure-api-key';
process.env.AZURE_AI_API_VERSION = '2024-10-21';
process.env.CLOUDFLARE_AI_ACCOUNT_ID = '';
process.env.CLOUDFLARE_AI_API_TOKEN = '';
process.env.CLOUDFLARE_AI_MODEL = '';
process.env.RATE_LIMIT_MAX = '120';
process.env.CORS_ORIGINS = '';
process.env.AI_AUDIT_DB_PATH = path.join(os.tmpdir(), `unis-azure-ai-audit-${process.pid}.sqlite`);
for (const suffix of ['', '-shm', '-wal']) {
  fs.rmSync(`${process.env.AI_AUDIT_DB_PATH}${suffix}`, { force: true });
}

const nativeFetch = global.fetch;
const outboundRequests = [];
global.fetch = async (url, init) => {
  outboundRequests.push({ url: String(url), init });
  return new Response(JSON.stringify({
    model: 'test-chat-model',
    choices: [{ message: { content: 'Azure AI is working.' } }]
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

test('authenticated assistant orchestration uses Azure AI Foundry', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify({
      message: 'Hello',
      language: 'en-US',
      history: [{ role: 'user', text: 'Earlier question' }, { role: 'model', text: 'Earlier answer' }]
    })
  });

  assert.equal(response.status, 200);
  const body = JSON.parse(response.body);
  assert.equal(body.success, true);
  assert.equal(body.answer, 'Azure AI is working.');
  assert.equal(body.metadata.provider, 'azure-foundry');
  assert.equal(outboundRequests.length, 1);
  assert.match(outboundRequests[0].url, /\/openai\/deployments\/test-chat\/chat\/completions\?api-version=2024-10-21$/);
  assert.equal(outboundRequests[0].init.headers['api-key'], 'test-azure-api-key');
});

test('authenticated AI health reports the Azure provider', async t => {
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
    provider: 'azure-foundry',
    status: 'AI_PROVIDER_CONFIGURED'
  });
});

test('chat streaming returns an Azure completion as SSE', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const response = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers: {
      authorization: `Bearer ${process.env.BACKEND_TOKEN}`,
      'content-type': 'application/json'
    },
    body: JSON.stringify({ message: 'Hello' })
  });
  assert.equal(response.status, 200);
  assert.match(response.headers['content-type'], /text\/event-stream/);
  assert.match(response.body, /event: chunk/);
  assert.match(response.body, /event: done/);
  assert.match(response.body, /Azure AI is working/);
});
