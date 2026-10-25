const DEFAULT_API_VERSION = '2024-10-21';
const { getIdentityInstruction, normalizeAssistantName } = require('./assistant-identity');

function createAzureFoundryProvider({
  endpoint = '',
  deployment = '',
  apiKey = '',
  apiVersion = DEFAULT_API_VERSION,
  timeoutMs = 60000,
  fetchImpl = fetch
} = {}) {
  const configuredEndpoint = String(endpoint).trim().replace(/\/+$/, '');
  const configuredDeployment = String(deployment).trim();
  const configuredApiKey = String(apiKey).trim();
  const configuredApiVersion = String(apiVersion || DEFAULT_API_VERSION).trim();

  function configurationError() {
    if (!configuredEndpoint || !configuredDeployment || !configuredApiKey) {
      return 'Azure AI Foundry endpoint, deployment, and API key are required.';
    }
    let parsed;
    try {
      parsed = new URL(configuredEndpoint);
    } catch {
      return 'Azure AI Foundry endpoint must be a valid HTTPS URL.';
    }
    if (parsed.protocol !== 'https:' || parsed.username || parsed.password || parsed.search || parsed.hash) {
      return 'Azure AI Foundry endpoint must be an HTTPS origin without credentials, query, or fragment.';
    }
    if (!/^[A-Za-z0-9._-]{1,128}$/.test(configuredDeployment)) {
      return 'Azure AI Foundry deployment name contains unsupported characters.';
    }
    if (!/^[A-Za-z0-9._-]{1,64}$/.test(configuredApiVersion)) {
      return 'Azure AI Foundry API version is invalid.';
    }
    return '';
  }

  function isConfigured() {
    return configurationError() === '';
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
      error.code = 'AZURE_AI_NOT_CONFIGURED';
      throw error;
    }
    const url = new URL(
      `/openai/deployments/${encodeURIComponent(configuredDeployment)}/chat/completions`,
      `${configuredEndpoint}/`
    );
    url.searchParams.set('api-version', configuredApiVersion);
    const response = await fetchImpl(url, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        'api-key': configuredApiKey
      },
      body: JSON.stringify({
        messages: buildMessages(request),
        max_tokens: 1024,
        stream: false
      }),
      signal: AbortSignal.timeout(timeoutMs)
    });
    const raw = await response.text();
    let data;
    try {
      data = JSON.parse(raw);
    } catch {
      data = { error: { message: 'Azure AI Foundry returned an invalid response.' } };
    }
    if (!response.ok) {
      const error = new Error(`Azure AI Foundry HTTP ${response.status}`);
      error.status = response.status === 429 ? 429 : (response.status >= 500 ? 503 : 502);
      error.providerStatus = response.status;
      error.retryAfterMs = Number(response.headers?.get?.('retry-after') || 0) * 1000;
      error.providerMessage = String(data?.error?.message || '').slice(0, 500);
      throw error;
    }
    const text = String(data?.choices?.[0]?.message?.content || '').trim();
    if (!text) {
      const error = new Error('Azure AI Foundry returned an empty response.');
      error.status = 502;
      error.providerStatus = 200;
      throw error;
    }
    return {
      text,
      model: String(data?.model || configuredDeployment),
      deployment: configuredDeployment,
      provider: 'azure-foundry'
    };
  }

  return {
    ask,
    isConfigured,
    getConfigurationError: configurationError,
    getDeployment: () => configuredDeployment
  };
}

module.exports = { createAzureFoundryProvider, DEFAULT_API_VERSION };
