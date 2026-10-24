const assert = require('node:assert/strict');
const http = require('node:http');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');

process.env.NODE_ENV = 'test';
process.env.BACKEND_TOKEN = 'gemini-primary-test-backend-token';
process.env.GEMINI_API_KEY = 'test-gemini-api-key';
process.env.GEMINI_MODEL = 'gemini-flash-lite-latest';
process.env.GEMINI_FALLBACK_ON_PROVIDER_FAILURE = 'true';
process.env.AI_PRIMARY_PROVIDER = 'gemini';
process.env.LOCAL_AI_PROVIDER = 'none';
process.env.AZURE_AI_ENDPOINT = '';
process.env.AZURE_AI_DEPLOYMENT = '';
process.env.AZURE_AI_API_KEY = '';
process.env.CLOUDFLARE_AI_ACCOUNT_ID = '0123456789abcdef0123456789abcdef';
process.env.CLOUDFLARE_AI_API_TOKEN = 'test-cloudflare-token';
process.env.RATE_LIMIT_MAX = '120';
process.env.CORS_ORIGINS = '';
process.env.AI_AUDIT_DB_PATH = path.join(os.tmpdir(), `unis-gemini-primary-${process.pid}.sqlite`);

const nativeFetch = global.fetch;
const outboundUrls = [];
global.fetch = async (url) => {
  outboundUrls.push(String(url));
  if (String(url).includes(':streamGenerateContent')) {
    return new Response([
      `data: ${JSON.stringify({ candidates: [{ content: { parts: [{ text: 'Gemini ' }] } }] })}\n`,
      `data: ${JSON.stringify({ candidates: [{ content: { parts: [{ text: 'stream works.' }] } }] })}\n`
    ].join(''), { status: 200, headers: { 'content-type': 'text/event-stream' } });
  }
  return new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: 'Gemini primary is working.' }] } }]
  }), { status: 200, headers: { 'content-type': 'application/json' } });
};

const { app } = require('../server');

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
      response.on('end', () => resolve({ status: response.statusCode, body }));
    });
    outgoing.on('error', reject);
    outgoing.end(options.body);
  });
}

test('configured Gemini primary bypasses Cloudflare while preserving other provider configuration', async t => {
  const server = await new Promise((resolve, reject) => {
    const instance = app.listen(0, '127.0.0.1');
    instance.once('listening', () => resolve(instance));
    instance.once('error', reject);
  });
  t.after(() => {
    global.fetch = nativeFetch;
    server.close();
  });

  const authorization = `Bearer ${process.env.BACKEND_TOKEN}`;
  const health = await request(server, '/api/ai/health', {
    headers: { authorization }
  });
  assert.equal(health.status, 200);
  assert.equal(JSON.parse(health.body).provider, 'gemini');

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      authorization,
      'content-type': 'application/json'
    },
    body: JSON.stringify({ message: 'Hello', language: 'en-US' })
  });
  assert.equal(response.status, 200, response.body);
  const body = JSON.parse(response.body);
  assert.equal(body.success, true);
  assert.equal(body.answer, 'Gemini primary is working.');
  assert.equal(body.metadata.provider, 'gemini');
  assert.equal(outboundUrls.length, 1);
  assert.match(outboundUrls[0], /^https:\/\/generativelanguage\.googleapis\.com\//);

  const stream = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers: {
      authorization,
      'content-type': 'application/json',
      accept: 'text/event-stream'
    },
    body: JSON.stringify({ message: 'Stream a reply', language: 'en-US' })
  });
  assert.equal(stream.status, 200, stream.body);
  assert.match(stream.body, /event: chunk/);
  assert.equal((stream.body.match(/event: chunk/g) || []).length, 2);
  assert.match(stream.body, /"text":"Gemini "/);
  assert.match(stream.body, /"text":"stream works\."/);
  assert.match(stream.body, /"text":"Gemini stream works\."/);
  assert.match(stream.body, /event: done/);
  assert.match(outboundUrls[1], /:streamGenerateContent\?alt=sse$/);
});
