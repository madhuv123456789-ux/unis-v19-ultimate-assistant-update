'use strict';

const { performance } = require('node:perf_hooks');
const { getIdentityInstruction, normalizeAssistantName } = require('./assistant-identity');

const DEFAULT_BASE_URL = 'http://127.0.0.1:11434';
const DEFAULT_MODEL = 'llama3';
const DEFAULT_TIMEOUT_MS = 90000;
const LOOPBACK_HOSTS = new Set(['127.0.0.1', 'localhost', '::1', '[::1]']);

function normalizeBaseUrl(value = DEFAULT_BASE_URL) {
  const url = new URL(String(value || DEFAULT_BASE_URL));
  const host = url.hostname.toLowerCase();
  if (url.protocol !== 'http:' || !LOOPBACK_HOSTS.has(host) || url.username || url.password || url.pathname !== '/' || url.search || url.hash) {
    throw new Error('OLLAMA_BASE_URL must be a loopback HTTP URL such as http://127.0.0.1:11434');
  }
  return url.origin;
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

function createOllamaProvider(options = {}) {
  const baseUrl = normalizeBaseUrl(options.baseUrl);
  const model = String(options.model || DEFAULT_MODEL).trim() || DEFAULT_MODEL;
  const timeoutMs = Math.max(5000, Math.min(180000, Number(options.timeoutMs || DEFAULT_TIMEOUT_MS)));
  const enabled = options.enabled !== false;
  const fetchImpl = options.fetchImpl || globalThis.fetch;
  if (typeof fetchImpl !== 'function') throw new Error('Ollama requires a Fetch-compatible runtime');

  async function request(path, init = {}, timeout = timeoutMs) {
    const response = await fetchImpl(`${baseUrl}${path}`, {
      ...init,
      signal: AbortSignal.timeout(timeout)
    });
    const raw = await response.text();
    let payload = {};
    try { payload = raw ? JSON.parse(raw) : {}; } catch { payload = {}; }
    if (!response.ok) {
      const error = new Error(payload.error || `Ollama request failed with HTTP ${response.status}`);
      error.status = response.status;
      throw error;
    }
    return payload;
  }

  return {
    name: 'ollama',
    model,
    baseUrl,
    async health() {
      if (!enabled) return { enabled: false, reachable: false, model, modelAvailable: false };
      try {
        const payload = await request('/api/tags', {}, 2500);
        const models = Array.isArray(payload.models) ? payload.models : [];
        const modelAvailable = models.some(item => {
          const name = String(item?.name || item?.model || '');
          return name === model || name.startsWith(`${model}:`);
        });
        return { enabled: true, reachable: true, model, modelAvailable };
      } catch {
        return { enabled: true, reachable: false, model, modelAvailable: false };
      }
    },
    async ask(context = {}) {
      if (!enabled) throw new Error('OLLAMA_DISABLED');
      const message = String(context.message || '').trim().slice(0, 16000);
      if (!message) throw new Error('OLLAMA_EMPTY_PROMPT');
      const startedAt = performance.now();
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
        `You are ${JSON.stringify(assistantName)}, a helpful assistant.`,
        getIdentityInstruction(assistantName),
        languageInstruction,
        'Be accurate, warm, and direct. Answer in 1-3 concise sentences unless asked for detail.',
        'Never invent current facts; say when online verification is unavailable. For document tasks, use only supplied text.'
      ].join(' ');
      const messages = [
        { role: 'system', content: system },
        ...messageHistory(context.history),
        { role: 'user', content: message }
      ];
      const payload = await request('/api/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
        body: JSON.stringify({
          model,
          messages,
          stream: false,
          keep_alive: options.keepAlive || '5m',
          options: { temperature: 0.25, num_ctx: 2048, num_predict: 160 }
        })
      });
      const answer = String(payload.message?.content || '').trim();
      if (!answer) throw new Error('OLLAMA_EMPTY_RESPONSE');
      const milliseconds = value => Number.isFinite(Number(value))
        ? Math.round(Number(value) / 1e6)
        : undefined;
      const generatedTokens = Number(payload.eval_count);
      const generationMs = milliseconds(payload.eval_duration);
      return {
        success: true,
        source: 'offline',
        intent: context.classification || 'CONVERSATIONAL',
        answer,
        confidence: 0.82,
        metadata: {
          provider: 'ollama',
          model: String(payload.model || model),
          timing: {
            elapsedMs: Math.round(performance.now() - startedAt),
            modelLoadMs: milliseconds(payload.load_duration),
            promptEvalMs: milliseconds(payload.prompt_eval_duration),
            generationMs,
            promptTokens: Number.isFinite(Number(payload.prompt_eval_count))
              ? Number(payload.prompt_eval_count)
              : undefined,
            generatedTokens: Number.isFinite(generatedTokens) ? generatedTokens : undefined,
            tokensPerSecond: generationMs > 0 && Number.isFinite(generatedTokens)
              ? Number((generatedTokens / (generationMs / 1000)).toFixed(2))
              : undefined
          }
        },
        requestId: context.requestId
      };
    }
  };
}

module.exports = { createOllamaProvider, normalizeBaseUrl };
