const assert = require('node:assert/strict');
const test = require('node:test');
const { createCloudflareWorkersAiProvider, DEFAULT_MODEL } = require('../cloudflare-workers-ai-provider');

const baseOptions = {
  accountId: '0123456789abcdef0123456789abcdef',
  apiToken: 'test-cloudflare-token'
};

test('sends an authenticated, language-aware Workers AI chat request', async () => {
  let requestUrl;
  let requestInit;
  const provider = createCloudflareWorkersAiProvider({
    ...baseOptions,
    fetchImpl: async (url, init) => {
      requestUrl = String(url);
      requestInit = init;
      return new Response(JSON.stringify({
        success: true,
        result: { response: 'Workers AI is ready.' },
        errors: []
      }), { status: 200, headers: { 'content-type': 'application/json' } });
    }
  });
  const result = await provider.ask({
    message: 'Hello',
    language: 'en-US',
    assistantName: 'Lilis',
    history: [{ role: 'user', text: 'Earlier question' }, { role: 'model', text: 'Earlier answer' }]
  });

  assert.equal(requestUrl, `https://api.cloudflare.com/client/v4/accounts/${baseOptions.accountId}/ai/run/${DEFAULT_MODEL}`);
  assert.equal(requestInit.method, 'POST');
  assert.equal(requestInit.headers.Authorization, `Bearer ${baseOptions.apiToken}`);
  const body = JSON.parse(requestInit.body);
  assert.deepEqual(body.messages.map(item => item.role), ['system', 'user', 'assistant', 'user']);
  assert.match(body.messages[0].content, /language en-US/);
  assert.match(body.messages[0].content, /"Lilis"/u);
  assert.doesNotMatch(body.messages[0].content, /You are UNIS/u);
  assert.match(body.messages[0].content, /Madhu Veeragattu at Anithyagah Tech Solutions/);
  assert.match(body.messages[0].content, /Do not substitute the underlying AI model/u);
  assert.match(body.messages[0].content, /Never identify yourself as Meta AI/u);
  assert.deepEqual(result, {
    text: 'Workers AI is ready.',
    model: DEFAULT_MODEL,
    provider: 'cloudflare-workers-ai'
  });
});

test('rejects incomplete and malformed Workers AI configuration', async () => {
  for (const options of [
    {},
    { ...baseOptions, accountId: 'not-an-account-id' },
    { ...baseOptions, model: '../invalid-model' }
  ]) {
    const provider = createCloudflareWorkersAiProvider(options);
    assert.equal(provider.isConfigured(), false);
    await assert.rejects(provider.ask({ message: 'Hello' }), { code: 'CLOUDFLARE_AI_NOT_CONFIGURED' });
  }
});

test('surfaces Cloudflare errors without exposing the API token', async () => {
  const provider = createCloudflareWorkersAiProvider({
    ...baseOptions,
    fetchImpl: async () => new Response(JSON.stringify({
      success: false,
      errors: [{ code: 7003, message: 'Rate limit reached' }]
    }), { status: 429, headers: { 'retry-after': '5' } })
  });
  await assert.rejects(provider.ask({ message: 'Hello' }), error => {
    assert.equal(error.status, 429);
    assert.equal(error.providerStatus, 429);
    assert.equal(error.retryAfterMs, 5000);
    assert.match(error.providerMessage, /Rate limit reached/);
    assert.doesNotMatch(error.message, /test-cloudflare-token/);
    return true;
  });
});

test('rejects successful Cloudflare responses without assistant text', async () => {
  const provider = createCloudflareWorkersAiProvider({
    ...baseOptions,
    fetchImpl: async () => new Response(JSON.stringify({ success: true, result: {} }), { status: 200 })
  });
  await assert.rejects(provider.ask({ message: 'Hello' }), /empty response/i);
});
