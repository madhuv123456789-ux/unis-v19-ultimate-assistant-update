const assert = require('node:assert/strict');
const test = require('node:test');
const { createAzureFoundryProvider, DEFAULT_API_VERSION } = require('../azure-foundry-provider');

const baseOptions = {
  endpoint: 'https://example-resource.openai.azure.com/',
  deployment: 'unis-chat',
  apiKey: 'test-api-key'
};

test('sends an authenticated Azure OpenAI-compatible chat completion', async () => {
  let requestUrl;
  let requestInit;
  const provider = createAzureFoundryProvider({
    ...baseOptions,
    fetchImpl: async (url, init) => {
      requestUrl = new URL(url);
      requestInit = init;
      return {
        ok: true,
        status: 200,
        headers: new Headers(),
        text: async () => JSON.stringify({
          model: 'deployed-model',
          choices: [{ message: { content: 'Hello from Azure.' } }]
        })
      };
    }
  });

  const result = await provider.ask({
    message: 'Hello',
    language: 'en-US',
    assistantName: 'Lilis',
    history: [{ role: 'user', text: 'Hi' }, { role: 'model', text: 'Hello.' }]
  });

  assert.equal(requestUrl.href, `https://example-resource.openai.azure.com/openai/deployments/unis-chat/chat/completions?api-version=${DEFAULT_API_VERSION}`);
  assert.equal(requestInit.method, 'POST');
  assert.equal(requestInit.headers['api-key'], 'test-api-key');
  assert.equal(requestInit.headers.Authorization, undefined);
  const sentBody = JSON.parse(requestInit.body);
  assert.deepEqual(sentBody.messages.map(item => item.role), ['system', 'user', 'assistant', 'user']);
  assert.match(sentBody.messages[0].content, /language en-US/);
  assert.match(sentBody.messages[0].content, /"Lilis"/u);
  assert.doesNotMatch(sentBody.messages[0].content, /You are UNIS/u);
  assert.match(sentBody.messages[0].content, /Madhu Veeragattu at Anithyagah Tech Solutions/);
  assert.match(sentBody.messages[0].content, /Do not substitute the underlying AI model/u);
  assert.deepEqual(result, {
    text: 'Hello from Azure.',
    model: 'deployed-model',
    deployment: 'unis-chat',
    provider: 'azure-foundry'
  });
});

test('requires a valid HTTPS endpoint, deployment, and API key', async () => {
  for (const options of [
    {},
    { ...baseOptions, endpoint: 'http://example-resource.openai.azure.com' },
    { ...baseOptions, endpoint: 'https://user:password@example-resource.openai.azure.com' },
    { ...baseOptions, deployment: '../other-deployment' },
    { ...baseOptions, apiVersion: 'bad version' }
  ]) {
    const provider = createAzureFoundryProvider(options);
    assert.equal(provider.isConfigured(), false);
    await assert.rejects(provider.ask({ message: 'Hello' }), { code: 'AZURE_AI_NOT_CONFIGURED' });
  }
});

test('surfaces rate limiting and provider errors without exposing credentials', async () => {
  const provider = createAzureFoundryProvider({
    ...baseOptions,
    fetchImpl: async () => ({
      ok: false,
      status: 429,
      headers: new Headers({ 'retry-after': '7' }),
      text: async () => JSON.stringify({ error: { message: 'Too many requests' } })
    })
  });
  await assert.rejects(provider.ask({ message: 'Hello' }), error => {
    assert.equal(error.status, 429);
    assert.equal(error.providerStatus, 429);
    assert.equal(error.retryAfterMs, 7000);
    assert.match(error.providerMessage, /Too many requests/);
    assert.doesNotMatch(error.message, /test-api-key/);
    return true;
  });
});

test('rejects successful responses with no assistant text', async () => {
  const provider = createAzureFoundryProvider({
    ...baseOptions,
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      headers: new Headers(),
      text: async () => JSON.stringify({ choices: [{ message: { content: '' } }] })
    })
  });
  await assert.rejects(provider.ask({ message: 'Hello' }), /empty response/i);
});
