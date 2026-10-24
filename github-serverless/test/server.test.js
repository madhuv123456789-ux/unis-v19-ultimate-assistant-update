import test from 'node:test';
import assert from 'node:assert/strict';

process.env.GITHUB_REPOSITORY = 'owner/repository';
process.env.GITHUB_BRANCH = 'main';
process.env.GITHUB_API_TOKEN = '';
const { app } = await import('../server.js');

let server;
let base;

test.before(async () => {
  server = app.listen(0);
  await new Promise((resolve) => server.once('listening', resolve));
  base = `http://127.0.0.1:${server.address().port}`;
});

test('health endpoint is publicly readable and returns safe metadata', async () => {
  const response = await fetch(`${base}/api/health`);
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.status, 'ok');
  assert.equal(body.repository, 'owner/repository');
});

test('Android health endpoint reports local mode without requiring an AI provider', async () => {
  const response = await fetch(`${base}/api/ai/health`);
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.status, 'ok');
  assert.equal(body.localMode, true);
  assert.equal(body.onlineAvailable, false);
  assert.equal(body.providerConfigured, false);
});

test('private GitHub operations return a clear configuration error', async () => {
  const response = await fetch(`${base}/api/releases`);
  assert.equal(response.status, 503);
  const body = await response.json();
  assert.match(body.error, /GITHUB_API_TOKEN/);
});

test('static frontend is served with a safe content type', async () => {
  const response = await fetch(`${base}/`);
  assert.equal(response.status, 200);
  assert.match(response.headers.get('content-type'), /^text\/html/);
  const body = await response.text();
  assert.match(body, /GitHub Workspace/);
});

test('local AI orchestration endpoint supports the Android connection check', async () => {
  const response = await fetch(`${base}/api/ai/orchestrate`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ message: 'Open YouTube', language: 'en' })
  });
  assert.equal(response.status, 200);
  const body = await response.json();
  assert.equal(body.success, true);
  assert.equal(body.source, 'local-mode');
  assert.match(body.answer, /Open YouTube/);
});

test.after(async () => {
  await new Promise((resolve) => server.close(resolve));
});
