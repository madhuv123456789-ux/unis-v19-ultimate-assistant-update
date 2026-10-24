const assert = require('node:assert/strict');
const crypto = require('node:crypto');
const fs = require('node:fs');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

process.env.NODE_ENV = 'test';
process.env.BACKEND_TOKEN = 'local-ai-routing-test-token-32chars';
process.env.GEMINI_API_KEY = 'test-gemini-key';
process.env.LOCAL_AI_PROVIDER = 'ollama';
process.env.OLLAMA_ENABLED = 'true';
process.env.OLLAMA_MODEL = 'llama3';
const auditDatabasePath = path.join(os.tmpdir(), `unis-local-ai-${process.pid}.sqlite`);
process.env.AI_AUDIT_DB_PATH = auditDatabasePath;
for (const suffix of ['', '-shm', '-wal']) {
  fs.rmSync(`${auditDatabasePath}${suffix}`, { force: true });
}

const ollamaRequests = [];
let ollamaChatStatus = 200;
global.fetch = async (url, init = {}) => {
  const requestUrl = String(url);
  ollamaRequests.push({ url: requestUrl, init });
  if (requestUrl.endsWith('/api/tags')) {
    return new Response(JSON.stringify({ models: [{ name: 'llama3:latest' }] }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' }
    });
  }
  if (requestUrl.endsWith('/api/chat')) {
    if (ollamaChatStatus !== 200) {
      return new Response(JSON.stringify({ error: 'model unavailable' }), {
        status: ollamaChatStatus,
        headers: { 'Content-Type': 'application/json' }
      });
    }
    return new Response(JSON.stringify({
      model: 'llama3:latest',
      message: { content: 'Local answer from Ollama.' },
      eval_count: 6,
      eval_duration: 600000000
    }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' }
    });
  }
  throw new Error(`Unexpected request URL: ${requestUrl}`);
};

const { app, buildGeminiResponse } = require('../server');
const aiAuditStore = require('../ai-audit-store');

test.after(() => {
  aiAuditStore.close();
  for (const suffix of ['', '-shm', '-wal']) {
    fs.rmSync(`${auditDatabasePath}${suffix}`, { force: true });
  }
});

function startServer() {
  return new Promise((resolve, reject) => {
    const server = app.listen(0, '127.0.0.1');
    server.once('listening', () => resolve(server));
    server.once('error', reject);
  });
}

function request(server, urlPath, headers = {}) {
  return new Promise((resolve, reject) => {
    const request = http.request({
      hostname: '127.0.0.1',
      port: server.address().port,
      path: urlPath,
      headers
    }, response => {
      let body = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { body += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, body }));
    });
    request.on('error', reject);
    request.end();
  });
}

test('routes chat through the selected local Ollama model', async () => {
  ollamaRequests.length = 0;
  ollamaChatStatus = 200;
  const result = await buildGeminiResponse({
    message: 'Explain this locally',
    language: 'en-US',
    history: [{ role: 'user', text: 'Previous question' }],
    requestId: 'local-route-test'
  });

  assert.equal(result.success, true);
  assert.equal(result.source, 'offline');
  assert.equal(result.answer, 'Local answer from Ollama.');
  assert.equal(result.metadata.provider, 'ollama');
  assert.equal(result.metadata.model, 'llama3:latest');
  assert.equal(result.requestId, 'local-route-test');
  const chatRequest = ollamaRequests.find(item => item.url.endsWith('/api/chat'));
  assert.ok(chatRequest);
  assert.equal(JSON.parse(chatRequest.init.body).model, 'llama3');
  assert.deepEqual(ollamaRequests.map(item => item.url), [
    'http://127.0.0.1:11434/api/chat'
  ]);
});

test('reports local model readiness through authenticated AI health', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const appClientToken = crypto.createHmac('sha256', process.env.BACKEND_TOKEN)
    .update('unis.android.app-client.v1')
    .digest('base64url');

  const response = await request(server, '/api/ai/health', {
    authorization: appClientToken
  });
  assert.equal(response.status, 200);
  const health = JSON.parse(response.body);
  assert.equal(health.provider, 'ollama');
  assert.equal(health.providerConfigured, true);
  assert.equal(health.localProvider.reachable, true);
  assert.equal(health.localProvider.modelAvailable, true);
  assert.equal(health.localProvider.model, 'llama3');
});

test('returns an explicit local error instead of silently sending prompts online', async () => {
  ollamaRequests.length = 0;
  ollamaChatStatus = 503;
  const result = await buildGeminiResponse({
    message: 'Keep this request local',
    language: 'en-US',
    requestId: 'local-failure-test'
  });

  assert.equal(result.success, false);
  assert.equal(result.errorCategory, 'LOCAL_AI_UNAVAILABLE');
  assert.match(result.answer, /local ollama model is unavailable/i);
  assert.deepEqual(ollamaRequests.map(item => item.url), [
    'http://127.0.0.1:11434/api/chat'
  ]);
});
