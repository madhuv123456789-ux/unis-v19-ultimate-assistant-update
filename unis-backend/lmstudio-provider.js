'use strict';

const { getIdentityInstruction, normalizeAssistantName } = require('./assistant-identity');

const DEFAULT_BASE_URL = 'http://127.0.0.1:1234/v1';
const DEFAULT_TIMEOUT_MS = 90000;
const LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '::1', '[::1]']);

function normalizeBaseUrl(value = DEFAULT_BASE_URL) {
  const url = new URL(String(value || DEFAULT_BASE_URL));
  const host = url.hostname.toLowerCase();
  const pathname = url.pathname.replace(/\/+$/, '');
  if (url.protocol !== 'http:' || !LOOPBACK_HOSTS.has(host) || url.username || url.password || !['', '/v1'].includes(pathname) || url.search || url.hash) {
    throw new Error('LMSTUDIO_BASE_URL must be a loopback HTTP URL such as http://127.0.0.1:1234/v1');
  }
  return `${url.origin}${pathname || '/v1'}`;
}

function messageHistory(history) {
  return (Array.isArray(history) ? history : [])
    .slice(-8)
    .map(item => ({
      role: item?.role === 'assistant' || item?.role === 'model' ? 'assistant' : 'user',
      content: String(item?.text || '').trim().slice(0, 1200)
    }))
    .filter(item => item.content);
}

function createLmStudioProvider(options = {}) {
  const baseUrl = normalizeBaseUrl(options.baseUrl);
  const configuredModel = String(options.model || '').trim();
  const timeoutMs = Math.max(5000, Math.min(180000, Number(options.timeoutMs || DEFAULT_TIMEOUT_MS)));
  const enabled = options.enabled !== false;
  const fetchImpl = options.fetchImpl || globalThis.fetch;
  if (typeof fetchImpl !== 'function') throw new Error('LM Studio requires a Fetch-compatible runtime');

  async function request(path, init = {}, timeout = timeoutMs) {
    const headers = { Accept: 'application/json', ...init.headers };
    if (options.apiKey) headers.Authorization = `Bearer ${options.apiKey}`;
    const response = await fetchImpl(`${baseUrl}${path}`, {
      ...init,
      headers,
      signal: AbortSignal.timeout(timeout)
    });
    const raw = await response.text();
    let payload = {};
    try { payload = raw ? JSON.parse(raw) : {}; } catch { payload = {}; }
    if (!response.ok) {
      const error = new Error(payload.error?.message || payload.error || `LM Studio request failed with HTTP ${response.status}`);
      error.status = response.status;
      throw error;
    }
    return payload;
  }

  async function loadedModels() {
    const payload = await request('/models', {}, 2500);
    return (Array.isArray(payload.data) ? payload.data : [])
      .map(item => String(item?.id || '').trim())
      .filter(Boolean);
  }

  return {
    name: 'lmstudio',
    model: configuredModel,
    baseUrl,
    async health() {
      if (!enabled) return { enabled: false, reachable: false, model: configuredModel, modelAvailable: false };
      try {
        const models = await loadedModels();
        const model = configuredModel || models[0] || '';
        return { enabled: true, reachable: true, model, modelAvailable: Boolean(model && models.includes(model)) };
      } catch {
        return { enabled: true, reachable: false, model: configuredModel, modelAvailable: false };
      }
    },
    async ask(context = {}) {
      if (!enabled) throw new Error('LMSTUDIO_DISABLED');
      const message = String(context.message || '').trim().slice(0, 16000);
      if (!message) throw new Error('LMSTUDIO_EMPTY_PROMPT');
      const models = configuredModel ? [] : await loadedModels();
      const model = configuredModel || models[0] || '';
      if (!model) throw new Error('LMSTUDIO_MODEL_NOT_LOADED');
      const language = String(context.language || 'auto');
      const assistantName = normalizeAssistantName(context.assistantName);
      const languageInstruction = /^te(?:-|$)/i.test(language)
        ? 'Reply in Telugu (తెలుగు), using Telugu script, not English unless explicitly requested.'
        : /^hi(?:-|$)/i.test(language)
          ? 'Reply in Hindi (हिन्दी), using Devanagari script, not English unless explicitly requested.'
          : /^ta(?:-|$)/i.test(language)
            ? 'Reply in Tamil (தமிழ்), using Tamil script, not English unless explicitly requested.'
            : `Reply in the user's language (${language}) unless they request another language.`;
      const system = [
        `You are ${JSON.stringify(assistantName)}, a helpful local AI assistant.`,
        getIdentityInstruction(assistantName),
        languageInstruction,
        'Be warm and conversational. Adapt tone and detail to the user, build rapport naturally, and offer one relevant next step only when useful. Never assume personal facts or add repetitive follow-up questions.',
        'You are operating locally and may not have internet access. Never invent current facts, search results, or sources; say when online verification is unavailable.',
        'For document tasks, use only the supplied document, give a concise summary and key points, and do not claim to have opened files that were not supplied.',
        'Be clear, direct, and conversational. Follow the user\'s requested level of detail.'
      ].join(' ');
      const messages = [
        { role: 'system', content: system },
        ...messageHistory(context.history),
        { role: 'user', content: message }
      ];
      const payload = await request('/chat/completions', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ model, messages, stream: false, temperature: 0.25, max_tokens: 768 })
      });
      const answerContent = payload.choices?.[0]?.message?.content;
      const answer = Array.isArray(answerContent)
        ? answerContent.map(item => String(item?.text || '')).join('').trim()
        : String(answerContent || '').trim();
      if (!answer) throw new Error('LMSTUDIO_EMPTY_RESPONSE');
      return {
        success: true,
        source: 'offline',
        intent: context.classification || 'CONVERSATIONAL',
        answer,
        confidence: 0.82,
        metadata: { provider: 'lmstudio', model: String(payload.model || model) },
        requestId: context.requestId
      };
    }
  };
}

module.exports = { createLmStudioProvider, normalizeBaseUrl };
