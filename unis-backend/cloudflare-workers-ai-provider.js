const DEFAULT_MODEL = '@cf/meta/llama-3.3-70b-instruct-fp8-fast';
const { getIdentityInstruction, normalizeAssistantName } = require('./assistant-identity');

function createCloudflareWorkersAiProvider({
  accountId = '',
  apiToken = '',
  model = DEFAULT_MODEL,
  timeoutMs = 60000,
  fetchImpl = fetch
} = {}) {
  const configuredAccountId = String(accountId).trim();
  const configuredApiToken = String(apiToken).trim();
  const configuredModel = String(model || DEFAULT_MODEL).trim();

  function configurationError() {
    if (!configuredAccountId || !configuredApiToken) {
      return 'Cloudflare Workers AI account ID and API token are required.';
    }
    if (!/^[a-f0-9]{32}$/i.test(configuredAccountId)) {
      return 'Cloudflare account ID must be a 32-character hexadecimal ID.';
    }
    if (!/^@[\w.-]+\/[\w./-]+$/.test(configuredModel) || configuredModel.includes('..')) {
      return 'Cloudflare Workers AI model ID is invalid.';
    }
    return '';
  }

  function buildMessages({ message, history = [], language = 'auto', assistantName = 'UNIS' }) {
    const displayName = normalizeAssistantName(assistantName);
    const locale = String(language || 'auto').trim();
    const languageInstruction = locale.toLowerCase() === 'auto'
      ? 'Reply in the same language and script as the user.'
      : `Reply in language ${locale}.`;
    const messages = [{
      role: 'system',
      content: `You are ${JSON.stringify(displayName)}, a helpful mobile assistant. Be accurate and concise. Do not claim to have performed device actions. ${getIdentityInstruction(displayName)} ${languageInstruction}`
    }];
    for (const item of Array.isArray(history) ? history.slice(-12) : []) {
      const role = item?.role === 'assistant' || item?.role === 'model'
        ? 'assistant'
        : item?.role === 'user'
          ? 'user'
          : '';
      const content = typeof item?.text === 'string'
        ? item.text.trim()
        : typeof item?.content === 'string'
          ? item.content.trim()
          : '';
      if (role && content && content.length <= 12000) messages.push({ role, content });
    }
    messages.push({ role: 'user', content: String(message || '').trim() });
    return messages;
  }

  async function ask(request) {
    const invalidConfiguration = configurationError();
    if (invalidConfiguration) {
      const error = new Error(invalidConfiguration);
      error.code = 'CLOUDFLARE_AI_NOT_CONFIGURED';
      throw error;
    }
    const modelPath = configuredModel.split('/').map(encodeURIComponent).join('/').replace(/^%40/i, '@');
    const response = await fetchImpl(
      `https://api.cloudflare.com/client/v4/accounts/${encodeURIComponent(configuredAccountId)}/ai/run/${modelPath}`,
      {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          Authorization: `Bearer ${configuredApiToken}`
        },
        body: JSON.stringify({
          messages: buildMessages(request),
          max_tokens: 1024,
          stream: false
        }),
        signal: AbortSignal.timeout(timeoutMs)
      }
    );
    const raw = await response.text();
    let data;
    try {
      data = JSON.parse(raw);
    } catch {
      data = { errors: [{ message: 'Cloudflare Workers AI returned an invalid response.' }] };
    }
    if (!response.ok || data?.success === false) {
      const error = new Error(`Cloudflare Workers AI HTTP ${response.status}`);
      error.status = response.status === 429 ? 429 : (response.status >= 500 ? 503 : 502);
      error.providerStatus = response.status;
      error.retryAfterMs = Number(response.headers?.get?.('retry-after') || 0) * 1000;
      error.providerMessage = String(data?.errors?.[0]?.message || '').slice(0, 500);
      throw error;
    }
    const text = String(
      data?.result?.response
      || data?.result?.choices?.[0]?.message?.content
      || ''
    ).trim();
    if (!text) {
      const error = new Error('Cloudflare Workers AI returned an empty response.');
      error.status = 502;
      error.providerStatus = 200;
      throw error;
    }
    return { text, model: configuredModel, provider: 'cloudflare-workers-ai' };
  }

  return {
    ask,
    isConfigured: () => configurationError() === '',
    getConfigurationError: configurationError,
    getModel: () => configuredModel
  };
}

module.exports = { createCloudflareWorkersAiProvider, DEFAULT_MODEL };
