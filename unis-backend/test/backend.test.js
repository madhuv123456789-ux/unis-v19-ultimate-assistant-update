const assert = require('node:assert/strict');
const fs = require('node:fs');
const http = require('node:http');
const crypto = require('node:crypto');
const { spawnSync } = require('node:child_process');
const os = require('node:os');
const path = require('node:path');
const test = require('node:test');
const WebSocket = require('ws');

process.env.NODE_ENV = 'test';
process.env.BACKEND_TOKEN = 'test-backend-token-32-characters';
process.env.GEMINI_API_KEY = 'test-gemini-key';
process.env.GEMINI_MODEL = 'gemini-3.8-flash';
process.env.GEMINI_FALLBACK_MODEL = 'gemini-flash-lite-latest';
process.env.LOCAL_AI_PROVIDER = 'none';
process.env.OLLAMA_ENABLED = 'false';
process.env.RATE_LIMIT_MAX = '120';
process.env.CORS_ORIGINS = 'https://app.unis.local';
const auditDatabasePath = path.join(os.tmpdir(), `unis-ai-audit-${process.pid}.sqlite`);
for (const suffix of ['', '-shm', '-wal']) {
  fs.rmSync(`${auditDatabasePath}${suffix}`, { force: true });
}
process.env.AI_AUDIT_DB_PATH = auditDatabasePath;

const { app, DEFAULT_GEMINI_LIVE_MODEL, LIVE_AUDIO_END_OF_SPEECH_SILENCE_MS, buildLiveAudioSystemInstruction, isLiveInputTranscriptionFinal, isLiveOutputTranscriptionFinal, sendLiveAudioFrame, sendLiveVideoFrame, historyToContents, detectInputLanguage, detectRequestedResponseLanguage, normalizeLanguageTag, resolveResponseLanguage, extractGroundingSources, geminiPayload, validateConfiguration, shouldUseHttpsServer, attachRealtimeChat, attachLiveAudio, attachSocketIo, createChatMessage, readChatMessages, calculateRetryDelayMs, isRetryableProviderStatus, classifyRequest, HybridAIOrchestrator, buildAiNetworkState, sanitizeAuditValue } = require('../server');
const aiAuditStore = require('../ai-audit-store');
const { createOllamaProvider, normalizeBaseUrl } = require('../ollama-provider');
const { createLmStudioProvider, normalizeBaseUrl: normalizeLmStudioBaseUrl } = require('../lmstudio-provider');

test('defaults Live voice to the current Gemini Live model', () => {
  assert.equal(DEFAULT_GEMINI_LIVE_MODEL, 'gemini-3.8-live');
});

test('forwards Live provider PCM as a binary frame without JSON base64 overhead', async () => {
  let frame;
  let options;
  const client = {
    readyState: WebSocket.OPEN,
    send(value, sendOptions, callback) {
      frame = value;
      options = sendOptions;
      callback();
    }
  };

  assert.equal(sendLiveAudioFrame(client, Buffer.from([1, 2, 3, 4]).toString('base64')), true);
  assert.deepEqual(frame, Buffer.from([1, 2, 3, 4]));
  assert.deepEqual(options, { binary: true });
});

test('forwards valid live camera frames to Gemini Live as video input', () => {
  let input;
  const liveSession = {
    sendRealtimeInput(value) {
      input = value;
    }
  };
  const frame = Buffer.from([1, 2, 3, 4]).toString('base64');

  assert.equal(sendLiveVideoFrame(liveSession, frame, 'image/jpeg'), true);
  assert.deepEqual(input, {
    video: {
      data: frame,
      mimeType: 'image/jpeg'
    }
  });
});

test('rejects malformed and oversized live camera frames', () => {
  const liveSession = { sendRealtimeInput() { assert.fail('Invalid frames must not be forwarded'); } };
  assert.equal(sendLiveVideoFrame(liveSession, 'not base64', 'image/jpeg'), false);
  assert.equal(sendLiveVideoFrame(liveSession, Buffer.from([1]).toString('base64'), 'image/png'), false);
  const oversizedFrame = Buffer.alloc(128 * 1024 + 1).toString('base64');
  assert.equal(sendLiveVideoFrame(liveSession, oversizedFrame, 'image/jpeg'), false);
});

test('Live instructions preserve conversational context and encourage complete spoken answers', () => {
  const instruction = buildLiveAudioSystemInstruction('auto');
  assert.match(instruction, /language the user is speaking/i);
  assert.match(instruction, /follow-up questions/i);
  assert.match(instruction, /complete user utterance/i);
  assert.match(instruction, /Do not answer isolated words/i);
  assert.match(instruction, /transcription as potentially imperfect/i);
  assert.match(instruction, /live camera frames are provided/i);
  assert.match(instruction, /enough useful detail to feel complete/i);
  assert.match(instruction, /few natural sentences/i);
  assert.doesNotMatch(instruction, /be concise/i);
  assert.equal(LIVE_AUDIO_END_OF_SPEECH_SILENCE_MS, 900);
});

test('Live instructions honor an explicitly selected response language', () => {
  assert.match(buildLiveAudioSystemInstruction('te-IN'), /Reply in Telugu unless the user asks to switch languages/);
  const customNameInstruction = buildLiveAudioSystemInstruction('en-US', 'Lilis');
  assert.match(customNameInstruction, /"Lilis"/u);
  assert.doesNotMatch(customNameInstruction, /You are UNIS/u);
});

test('respects Live input and output transcript completion markers', () => {
  assert.equal(isLiveInputTranscriptionFinal({ text: 'hello', finished: false }), false);
  assert.equal(isLiveInputTranscriptionFinal({ text: 'hello', finished: true }), true);
  assert.equal(isLiveOutputTranscriptionFinal({ text: 'hello', finished: false }, true), false);
  assert.equal(isLiveOutputTranscriptionFinal({ text: 'hello', finished: true }, false), true);
  assert.equal(isLiveOutputTranscriptionFinal({ text: 'hello' }, true), true);
});

function request(server, path, options = {}) {
  return new Promise((resolve, reject) => {
    const requestOptions = {
      hostname: '127.0.0.1',
      port: server.address().port,
      path,
      method: options.method || 'GET',
      headers: options.headers || {}
    };
    const request = http.request(requestOptions, response => {
      let body = '';
      response.setEncoding('utf8');
      response.on('data', chunk => { body += chunk; });
      response.on('end', () => resolve({ status: response.statusCode, headers: response.headers, body }));
    });
    request.on('error', reject);
    request.end(options.body);
  });
}

function startServer() {
  return new Promise((resolve, reject) => {
    const server = app.listen(0, '127.0.0.1');
    server.once('listening', () => resolve(server));
    server.once('error', reject);
  });
}

test('protects the live audio WebSocket and accepts the Android app client token', async () => {
  const server = await startServer();
  attachLiveAudio(server);
  const url = `ws://127.0.0.1:${server.address().port}/ws/live-audio`;
  try {
    const rejected = new WebSocket(url);
    const rejection = await new Promise(resolve => {
      rejected.once('unexpected-response', (_request, response) => resolve(response.statusCode));
      rejected.once('error', error => resolve(error.statusCode || 0));
    });
    assert.equal(rejection, 401);

    const appClientToken = crypto.createHmac('sha256', process.env.BACKEND_TOKEN)
      .update('unis.android.app-client.v1')
      .digest('base64url');
    const client = new WebSocket(url, {
      headers: { authorization: `Bearer ${appClientToken}` }
    });
    await new Promise((resolve, reject) => {
      client.once('open', resolve);
      client.once('error', reject);
    });
    const closed = new Promise(resolve => client.once('close', resolve));
    client.close(1000, 'test complete');
    await closed;
  } finally {
    server.close();
  }
});

test('returns a structured error for malformed JSON on the chat route', async () => {
  const server = await startServer();
  try {
    const response = await request(server, '/api/chat', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        authorization: 'Bearer test-backend-token-32-characters'
      },
      body: '{"message": "hello"' // intentionally malformed
    });

    assert.equal(response.status, 400);
    const payload = JSON.parse(response.body);
    assert.equal(payload.error, 'Invalid JSON body');
    assert.equal(payload.code, 'INVALID_JSON_BODY');
  } finally {
    server.close();
  }
});

test('answers Telugu developer identity questions consistently without calling an AI provider', async () => {
  const server = await startServer();
  try {
    const response = await request(server, '/api/ai/orchestrate', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        authorization: `Bearer ${process.env.BACKEND_TOKEN}`
      },
      body: JSON.stringify({
        message: 'మీ డెవలపర్ ఎవరు?',
        language: 'te-IN',
        history: []
      })
    });

    assert.equal(response.status, 200);
    const payload = JSON.parse(response.body);
    assert.equal(payload.success, true);
    assert.equal(payload.metadata.identityPolicy, true);
    assert.match(payload.answer, /Anithyagah Tech Solutions/u);
    assert.match(payload.answer, /Madhu Veeragattu/u);
    assert.equal(response.headers['server-timing']?.includes('app;dur='), true);
  } finally {
    server.close();
  }
});

test('validates required backend configuration', () => {
  assert.doesNotThrow(() => validateConfiguration());
});

test('uses Render external URL as the public base URL when no override is configured', () => {
  const result = spawnSync(process.execPath, [
    '-e',
    "require('./server').validateConfiguration()"
  ], {
    cwd: path.join(__dirname, '..'),
    env: {
      ...process.env,
      BACKEND_TOKEN: 'render-backend-token-32-characters',
      PUBLIC_BASE_URL: '',
      RENDER_EXTERNAL_URL: 'https://unis-demo.onrender.com',
      CORS_ORIGINS: ''
    },
    encoding: 'utf8'
  });

  assert.equal(result.error, undefined);
  assert.equal(result.status, 0, result.stderr);
});

test('uses platform-terminated HTTPS in production and Cloud Run', () => {
  assert.equal(shouldUseHttpsServer(false, 'production', ''), false);
  assert.equal(shouldUseHttpsServer(false, 'development', 'unis-backend'), false);
  assert.equal(shouldUseHttpsServer(false, 'development', ''), true);
  assert.equal(shouldUseHttpsServer(true, 'development', ''), false);
});

test('restricts Ollama API configuration to loopback HTTP', () => {
  assert.equal(normalizeBaseUrl('http://127.0.0.1:11434'), 'http://127.0.0.1:11434');
  assert.equal(normalizeBaseUrl('http://localhost:11434'), 'http://localhost:11434');
  assert.throws(() => normalizeBaseUrl('http://192.168.1.20:11434'), /loopback/);
  assert.throws(() => normalizeBaseUrl('https://127.0.0.1:11434'), /loopback/);
});

test('sends language-aware history to the local Ollama chat API', async () => {
  let requestedUrl = '';
  let sentBody;
  const provider = createOllamaProvider({
    model: 'llama3',
    fetchImpl: async (url, init) => {
      requestedUrl = String(url);
      sentBody = JSON.parse(init.body);
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ model: 'llama3:latest', message: { content: 'స్థానిక సమాధానం' } })
      };
    }
  });
  const result = await provider.ask({
    message: 'మీరు ఎలా ఉన్నారు?',
    language: 'te-IN',
    history: [{ role: 'user', text: 'హలో' }, { role: 'model', text: 'నమస్కారం' }],
    classification: 'CONVERSATIONAL'
  });

  assert.equal(requestedUrl, 'http://127.0.0.1:11434/api/chat');
  assert.equal(sentBody.model, 'llama3');
  assert.equal(sentBody.stream, false);
  assert.equal(sentBody.options.num_ctx, 2048);
  assert.equal(sentBody.options.num_predict, 160);
  assert.match(sentBody.messages[0].content, /Telugu.*Telugu script.*not English/);
  assert.match(sentBody.messages[0].content, /1-3 concise sentences/);
  assert.match(sentBody.messages[0].content, /Madhu Veeragattu at Anithyagah Tech Solutions/);
  assert.deepEqual(sentBody.messages.slice(1, 3).map(item => item.role), ['user', 'assistant']);
  assert.equal(result.source, 'offline');
  assert.equal(result.answer, 'స్థానిక సమాధానం');
  assert.equal(result.metadata.timing.elapsedMs >= 0, true);
});

test('reports whether the configured Ollama model is installed', async () => {
  const provider = createOllamaProvider({
    model: 'llama3',
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ models: [{ name: 'llama3:latest' }] })
    })
  });
  assert.deepEqual(await provider.health(), { enabled: true, reachable: true, model: 'llama3', modelAvailable: true });
});

test('restricts the local model API URL to loopback', () => {
  assert.equal(normalizeBaseUrl('http://127.0.0.1:11434'), 'http://127.0.0.1:11434');
  assert.equal(normalizeBaseUrl('http://localhost:11434'), 'http://localhost:11434');
  assert.throws(() => normalizeBaseUrl('http://192.168.1.20:11434'), /loopback/);
  assert.throws(() => normalizeBaseUrl('https://127.0.0.1:11434'), /loopback/);
});

test('sends language-aware history to the local Ollama chat API', async () => {
  let requestedUrl = '';
  let sentBody;
  const provider = createOllamaProvider({
    model: 'llama3',
    fetchImpl: async (url, init) => {
      requestedUrl = String(url);
      sentBody = JSON.parse(init.body);
      return {
        ok: true,
        status: 200,
        text: async () => JSON.stringify({ model: 'llama3:latest', message: { content: 'స్థానిక సమాధానం' } })
      };
    }
  });

  const result = await provider.ask({
    message: 'మీరు ఎలా ఉన్నారు?',
    language: 'te-IN',
    history: [{ role: 'user', text: 'హలో' }, { role: 'model', text: 'నమస్కారం' }],
    classification: 'CONVERSATIONAL'
  });

  assert.equal(requestedUrl, 'http://127.0.0.1:11434/api/chat');
  assert.equal(sentBody.model, 'llama3');
  assert.equal(sentBody.stream, false);
  assert.match(sentBody.messages[0].content, /Telugu.*Telugu script.*not English/);
  assert.deepEqual(sentBody.messages.slice(1, 3).map(item => item.role), ['user', 'assistant']);
  assert.equal(result.source, 'offline');
  assert.equal(result.answer, 'స్థానిక సమాధానం');
});

test('reports local model reachability and installed-model status', async () => {
  const provider = createOllamaProvider({
    model: 'llama3',
    fetchImpl: async () => ({
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ models: [{ name: 'llama3:latest' }] })
    })
  });
  assert.deepEqual(await provider.health(), { enabled: true, reachable: true, model: 'llama3', modelAvailable: true });
});

test('restricts LM Studio API configuration to loopback HTTP', () => {
  assert.equal(normalizeLmStudioBaseUrl('http://127.0.0.1:1234/v1'), 'http://127.0.0.1:1234/v1');
  assert.equal(normalizeLmStudioBaseUrl('http://localhost:1234/v1/'), 'http://localhost:1234/v1');
  assert.throws(() => normalizeLmStudioBaseUrl('http://192.168.1.20:1234/v1'), /loopback/);
  assert.throws(() => normalizeLmStudioBaseUrl('https://127.0.0.1:1234/v1'), /loopback/);
});

test('checks loaded LM Studio models and sends OpenAI-compatible chat requests', async () => {
  const requests = [];
  const provider = createLmStudioProvider({
    model: 'local-model',
    apiKey: 'local-test-key',
    fetchImpl: async (url, init) => {
      requests.push({ url: String(url), init });
      if (String(url).endsWith('/models')) {
        return { ok: true, status: 200, text: async () => JSON.stringify({ data: [{ id: 'local-model' }] }) };
      }
      return { ok: true, status: 200, text: async () => JSON.stringify({ model: 'local-model', choices: [{ message: { content: 'Local answer' } }] }) };
    }
  });

  assert.deepEqual(await provider.health(), { enabled: true, reachable: true, model: 'local-model', modelAvailable: true });
  const result = await provider.ask({
    message: 'మీరు ఎలా ఉన్నారు?',
    language: 'te-IN',
    history: [{ role: 'user', text: 'Earlier' }, { role: 'model', text: 'Previous response' }],
    classification: 'CONVERSATIONAL'
  });
  const sentRequest = requests[1];
  const sentBody = JSON.parse(sentRequest.init.body);

  assert.equal(sentRequest.url, 'http://127.0.0.1:1234/v1/chat/completions');
  assert.equal(sentRequest.init.headers.Authorization, 'Bearer local-test-key');
  assert.equal(sentBody.model, 'local-model');
  assert.match(sentBody.messages[0].content, /Telugu.*Telugu script.*not English/);
  assert.deepEqual(sentBody.messages.slice(1, 3).map(item => item.role), ['user', 'assistant']);
  assert.equal(result.source, 'offline');
  assert.equal(result.metadata.provider, 'lmstudio');
  assert.equal(result.answer, 'Local answer');
});

test('normalizes only supported conversation history', () => {
  assert.deepEqual(historyToContents([
    { role: 'user', text: ' hello ' },
    { role: 'system', text: 'ignore me' },
    { role: 'model', text: 'world' },
    { role: 'user', text: '' }
  ]), [
    { role: 'user', parts: [{ text: 'hello' }] },
    { role: 'model', parts: [{ text: 'world' }] }
  ]);
});

test('bounds model history to recent turns and limits oversized entries', () => {
  const history = Array.from({ length: 10 }, (_, index) => ({
    role: 'user',
    text: `${index}:${'x'.repeat(2500)}`
  }));

  const normalized = historyToContents(history);

  assert.equal(normalized.length, 8);
  assert.ok(normalized.every(item => item.parts[0].text.length === 2000));
  assert.ok(normalized[0].parts[0].text.startsWith('2:'));
  assert.ok(normalized[7].parts[0].text.startsWith('9:'));
});

test('detects the dominant input language for multilingual prompts', () => {
  assert.equal(detectInputLanguage('మీరు ఎలా ఉన్నారు?'), 'te');
  assert.equal(detectInputLanguage('आप कैसे हैं?'), 'hi');
  assert.equal(detectInputLanguage('நீங்கள் எப்படி இருக்கிறீர்கள்?'), 'ta');
  assert.equal(detectInputLanguage('আপনি কেমন আছেন?'), 'bn');
  assert.equal(detectInputLanguage('こんにちは'), 'ja');
  assert.equal(detectInputLanguage('مرحبا'), 'ar');
  assert.equal(detectInputLanguage('How are you?', 'te'), 'te');
});

test('accepts automatic and valid BCP-47 response languages', () => {
  assert.equal(normalizeLanguageTag('auto'), 'auto');
  assert.equal(normalizeLanguageTag('hi'), 'hi-in');
  assert.equal(normalizeLanguageTag('fr-FR'), 'fr-fr');
  assert.equal(normalizeLanguageTag('zh_CN'), 'zh-cn');
  assert.equal(normalizeLanguageTag('not a language'), 'auto');
});

test('resolves explicit and script-based response languages', () => {
  assert.equal(detectRequestedResponseLanguage('Please answer in Telugu.'), 'te-in');
  assert.equal(resolveResponseLanguage('Please answer in Telugu.', 'en-US'), 'te-in');
  assert.equal(resolveResponseLanguage('நீங்கள் எப்படி இருக்கிறீர்கள்?', 'en-US'), 'ta-in');
  assert.equal(resolveResponseLanguage('How are you?', 'te-IN'), 'te-in');
});

test('retains an earlier requested response language from conversation history', () => {
  assert.equal(resolveResponseLanguage('What about the next step?', 'en-US', [
    { role: 'user', text: 'Please reply in Telugu from now on.' },
    { role: 'model', text: 'సరే.' },
    { role: 'user', text: 'What about the next step?' }
  ]), 'te-in');
});

test('defaults simple AI answers to concise replies while preserving requested detail', () => {
  const instruction = geminiPayload('What time is it?', [], false).systemInstruction.parts[0].text;
  assert.match(instruction, /1-3 short sentences/i);
  assert.match(instruction, /no more than 60 words/i);
  assert.match(instruction, /only when the user asks for detail/i);
  assert.match(instruction, /build rapport/i);
  assert.match(instruction, /Madhu Veeragattu at Anithyagah Tech Solutions/);
  assert.match(instruction, /Never reveal the underlying model name or provider/);
  assert.match(instruction, /useful next step/i);
  const customNameInstruction = geminiPayload('Who are you?', [], false, 'en-US', false, 'Lilis')
    .systemInstruction.parts[0].text;
  assert.match(customNameInstruction, /"Lilis"/u);
  assert.doesNotMatch(customNameInstruction, /Your public identity is UNIS/u);
});

test('adds live spoken-response and source instructions to search-enabled prompts', () => {
  const payload = geminiPayload('Who is Kalam?', [], true, 'hi-in', true);
  const instruction = payload.systemInstruction.parts[0].text;
  assert.match(instruction, /Reply in Hindi .*Devanagari script/);
  assert.match(instruction, /live spoken conversation/i);
  assert.match(instruction, /Never invent citations or URLs/i);
  assert.deepEqual(payload.tools, [{ google_search: {} }]);
});

test('directs Telugu AI answers to use Telugu script', () => {
  const instruction = geminiPayload('కృత్రిమ మేధస్సు అంటే ఏమిటి?', [], false, 'te-in')
    .systemInstruction.parts[0].text;
  assert.match(instruction, /Reply in Telugu .*Telugu script/);
});

test('normalizes a Telugu voice request into an English app intent', async t => {
  const originalFetch = global.fetch;
  let providerPayload;
  global.fetch = async (_url, options) => {
    providerPayload = JSON.parse(options.body);
    return {
      ok: true,
      status: 200,
      headers: { get: () => null },
      text: async () => JSON.stringify({
        candidates: [{ content: { parts: [{ text: '{"intent":"OPEN_APP","target":"YouTube","confidence":0.98,"explicit":false}' }] } }]
      })
    };
  };
  const server = await startServer();
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/voice/intent', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'test-backend-token-32-characters'
    },
    body: JSON.stringify({
      transcript: 'యూట్యూబ్ తెరవండి',
      language: 'te-IN',
      incomingCallActive: false
    })
  });
  assert.equal(response.status, 200, response.body);
  assert.deepEqual(JSON.parse(response.body), {
    ok: true,
    provider: 'gemini',
    intent: 'OPEN_APP',
    command: 'open YouTube',
    confidence: 0.98
  });
  const systemInstruction = providerPayload.systemInstruction.parts[0].text;
  assert.match(systemInstruction, /Telugu/);
  assert.match(systemInstruction, /Hindi/);
  assert.match(systemInstruction, /Tamil/);
  assert.match(systemInstruction, /untrusted user data/);
});

test('never normalizes an incoming-call intent without the required call context and explicitness', async t => {
  const originalFetch = global.fetch;
  global.fetch = async () => ({
    ok: true,
    status: 200,
    headers: { get: () => null },
    text: async () => JSON.stringify({
      candidates: [{ content: { parts: [{ text: '{"intent":"ANSWER_CALL","target":"","confidence":0.99,"explicit":true}' }] } }]
    })
  });
  const server = await startServer();
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/voice/intent', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'test-backend-token-32-characters'
    },
    body: JSON.stringify({
      transcript: 'answer the call',
      language: 'en-US',
      incomingCallActive: false
    })
  });
  assert.equal(response.status, 200, response.body);
  assert.equal(JSON.parse(response.body).command, '');
  assert.equal(JSON.parse(response.body).intent, 'NONE');
});

test('normalizes only explicit incoming-call replies when the call is active', async t => {
  const originalFetch = global.fetch;
  const replies = [
    '{"intent":"REJECT_CALL","target":"","confidence":0.99,"explicit":false}',
    '{"intent":"REJECT_CALL","target":"","confidence":0.99,"explicit":true}'
  ];
  global.fetch = async () => ({
    ok: true,
    status: 200,
    headers: { get: () => null },
    text: async () => JSON.stringify({
      candidates: [{ content: { parts: [{ text: replies.shift() }] } }]
    })
  });
  const server = await startServer();
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });
  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'test-backend-token-32-characters'
  };
  const body = JSON.stringify({
    transcript: 'தயவுசெய்து நிராகரிக்கவும்',
    language: 'ta-IN',
    incomingCallActive: true
  });

  const ambiguous = await request(server, '/api/voice/intent', {
    method: 'POST',
    headers,
    body
  });
  assert.equal(ambiguous.status, 200, ambiguous.body);
  assert.equal(JSON.parse(ambiguous.body).command, '');

  const explicit = await request(server, '/api/voice/intent', {
    method: 'POST',
    headers,
    body
  });
  assert.equal(explicit.status, 200, explicit.body);
  assert.equal(JSON.parse(explicit.body).command, 'reject call');
});

test('extracts unique HTTPS grounding source links only', () => {
  assert.deepEqual(extractGroundingSources({ groundingMetadata: { groundingChunks: [
    { web: { title: 'First source', uri: 'https://example.org/one' } },
    { web: { title: 'Duplicate', uri: 'https://example.org/one' } },
    { web: { title: 'Insecure', uri: 'http://example.org/two' } },
    { web: { title: 'Second source', uri: 'https://example.org/two' } }
  ] } }), [
    { title: 'First source', url: 'https://example.org/one' },
    { title: 'Second source', url: 'https://example.org/two' }
  ]);
});

test('calculates capped exponential retry delays with jitter', () => {
  assert.equal(calculateRetryDelayMs(0, 0, () => 0), 500);
  assert.equal(calculateRetryDelayMs(1, 0, () => 0.5), 1250);
  assert.equal(calculateRetryDelayMs(2, 0, () => 1), 2500);
  assert.equal(calculateRetryDelayMs(8, 0, () => 1), 5000);
  assert.equal(calculateRetryDelayMs(0, 2000, () => 0), 2000);
});

test('classifies device actions, offline answers, real-time queries, and hybrid conversations', () => {
  assert.equal(classifyRequest('Open YouTube'), 'LOCAL_DEVICE_ACTION');
  assert.equal(classifyRequest('What is 2 + 2?'), 'OFFLINE_KNOWLEDGE');
  assert.equal(classifyRequest('What is the weather today?'), 'REAL_TIME_INFORMATION');
  assert.equal(classifyRequest('Explain quantum computing in detail'), 'COMPLEX_REASONING');
  assert.equal(classifyRequest('Open WhatsApp and message John'), 'HYBRID_REQUEST');
  assert.equal(classifyRequest('Analyze this uploaded text. Give me a summary.', { webSearch: false }), 'LOCAL_CONTENT');
  assert.notEqual(classifyRequest('Summarize this document.', { webSearch: true }), 'LOCAL_CONTENT');
  assert.equal(classifyRequest('Analyze this uploaded text. Give me a summary.', { webSearch: false }), 'LOCAL_CONTENT');
  assert.equal(classifyRequest('Summarize this document.', { webSearch: true }), 'CONVERSATIONAL');
});

test('keeps the offline route fast and safe for local device actions', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: false,
    backendReachable: true,
    providerConfigured: false,
    offlineProvider: {
      name: 'rule-based',
      async ask(context) {
        return { success: true, source: 'offline', intent: 'LOCAL_DEVICE_ACTION', answer: 'Opening YouTube', confidence: 0.94, action: { type: 'launch_app', target: 'youtube' } };
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'Open YouTube', language: 'en-US' });
  assert.equal(result.source, 'offline');
  assert.equal(result.intent, 'LOCAL_DEVICE_ACTION');
  assert.equal(result.action.type, 'launch_app');
  assert.equal(result.requiresConfirmation, false);
});

test('falls back to safe local logic when the Ollama provider is unavailable', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: false,
    providerConfigured: false,
    offlineProvider: { name: 'ollama', async ask() { throw new Error('OLLAMA_UNAVAILABLE'); } }
  });
  const result = await orchestrator.orchestrate({ message: 'What is 2 + 2?', language: 'en-US' });
  assert.equal(result.source, 'offline');
  assert.equal(result.answer, 'The result is 4.');
  assert.equal(result.fallbackUsed, true);
});

test('uses online AI when network is available and prefers realtime answers', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask(context) {
        return { success: true, source: 'online', intent: 'REAL_TIME_INFORMATION', answer: 'It is currently sunny in Hyderabad.', confidence: 0.9 };
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'What is the weather in Hyderabad?', language: 'en-US' });
  assert.equal(result.source, 'online');
  assert.equal(result.intent, 'REAL_TIME_INFORMATION');
  assert.match(result.answer, /sunny/i);
});

test('falls back to offline when online AI is unavailable', async () => {
  let offlineCalls = 0;
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask() {
        throw new Error('TIMEOUT');
      }
    },
    offlineProvider: {
      name: 'rule-based',
      async ask(context) {
        offlineCalls += 1;
        return { success: true, source: 'offline', intent: 'OFFLINE_KNOWLEDGE', answer: 'I cannot reach the online AI right now, so I am answering from local knowledge.', confidence: 0.72, metadata: { timing: { elapsedMs: 123 } } };
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'Explain why the sky appears blue.', language: 'en-US' });
  assert.equal(result.fallbackUsed, true);
  assert.equal(result.source, 'offline');
  assert.deepEqual(result.metadata.timing, { elapsedMs: 123 });
  assert.equal(offlineCalls, 1);
});

test('does not wait for local model on complex requests when online AI succeeds', async () => {
  let offlineCalls = 0;
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask() {
        return { success: true, source: 'online', intent: 'COMPLEX_REASONING', answer: 'A concise answer.', confidence: 0.9 };
      }
    },
    offlineProvider: {
      name: 'ollama',
      async ask() {
        offlineCalls += 1;
        throw new Error('must not run before online success');
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'Explain why the sky appears blue.', language: 'en-US' });
  assert.equal(result.source, 'online');
  assert.equal(offlineCalls, 0);
});

test('combines offline and online reasoning for hybrid requests', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask(context) {
        return { success: true, source: 'online', intent: 'HYBRID_REQUEST', answer: 'Plan to open WhatsApp and send a message to John after checking context.', confidence: 0.88 };
      }
    },
    offlineProvider: {
      name: 'rule-based',
      async ask(context) {
        return { success: true, source: 'offline', intent: 'HYBRID_REQUEST', answer: 'Local context suggests a communication action to a saved contact.', confidence: 0.81 };
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'Open WhatsApp and message John', language: 'en-US' });
  assert.equal(result.source, 'hybrid');
  assert.equal(result.intent, 'HYBRID_REQUEST');
  assert.ok(result.answer.length > 0);
});

test('preserves language for Telugu, Hindi and Tamil requests', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: false,
    backendReachable: true,
    providerConfigured: false,
    offlineProvider: {
      name: 'rule-based',
      async ask(context) {
        return { success: true, source: 'offline', intent: 'OFFLINE_KNOWLEDGE', answer: `${context.language} response`, confidence: 0.75 };
      }
    }
  });

  assert.equal((await orchestrator.orchestrate({ message: 'మీరు ఎలా ఉన్నారు?', language: 'te-IN' })).answer, 'te-in response');
  assert.equal((await orchestrator.orchestrate({ message: 'आप कैसे हैं?', language: 'hi-IN' })).answer, 'hi-in response');
  assert.equal((await orchestrator.orchestrate({ message: 'நீங்கள் எப்படி இருக்கிறீர்கள்?', language: 'ta-IN' })).answer, 'ta-in response');
});

test('rejects invalid online responses and reports a safe error', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask() {
        return { success: true, source: 'online', intent: 'ONLINE_KNOWLEDGE', answer: '', confidence: -1 };
      }
    },
    offlineProvider: {
      name: 'rule-based',
      async ask() {
        return { success: true, source: 'offline', intent: 'OFFLINE_KNOWLEDGE', answer: 'Local fallback answer for invalid online content.', confidence: 0.69 };
      }
    }
  });

  const result = await orchestrator.orchestrate({ message: 'Tell me about the moon', language: 'en-US' });
  assert.equal(result.source, 'offline');
  assert.match(result.answer, /fallback/i);
});

test('deduplicates duplicate requests and cancellation tokens', async () => {
  const orchestrator = new HybridAIOrchestrator({
    onlineAvailable: true,
    backendReachable: true,
    providerConfigured: true,
    onlineProvider: {
      name: 'gemini',
      async ask(context) {
        return { success: true, source: 'online', intent: 'CONVERSATIONAL', answer: 'One response only', confidence: 0.88 };
      }
    }
  });

  const first = orchestrator.orchestrate({ message: 'Hello', requestId: 'req-1', language: 'en-US' });
  const second = orchestrator.orchestrate({ message: 'Hello', requestId: 'req-1', language: 'en-US' });
  const firstResult = await first;
  const secondResult = await second;
  assert.equal(firstResult.requestId, 'req-1');
  assert.equal(secondResult.requestId, 'req-1');
  assert.equal(firstResult.answer, 'One response only');
  assert.equal(secondResult.answer, 'One response only');

  const cancelled = await orchestrator.orchestrate({ message: 'Cancel me', requestId: 'req-cancel', language: 'en-US', signal: { aborted: true } });
  assert.equal(cancelled.success, false);
  assert.equal(cancelled.errorCategory, 'CANCELLED');
});

test('classifies 429 and every 5xx response as retryable provider failures', () => {
  assert.deepEqual([429, 500, 503, 550, 555, 599].map(isRetryableProviderStatus), [true, true, true, true, true, true]);
  assert.deepEqual([400, 404, 499, 600].map(isRetryableProviderStatus), [false, false, false, false]);
});

test('issues a server-authorized access token from the configured backend credential', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/auth/token', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({})
  });

  assert.equal(response.status, 200, response.body);
  const payload = JSON.parse(response.body);
  assert.equal(typeof payload.accessToken, 'string');
  assert.ok(payload.accessToken.length >= 32);
  assert.equal(typeof payload.expiresIn, 'number');
  assert.ok(payload.expiresIn > 0);
});

test('protects details and chat routes with authentication', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const details = await request(server, '/health/details');
  assert.equal(details.status, 401);

  const chat = await request(server, '/api/chat', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Content-Length': '2' },
    body: '{}'
  });
  assert.equal(chat.status, 401);

  const stream = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', 'Content-Length': '2' },
    body: '{}'
  });
  assert.equal(stream.status, 401);
});

test('orchestrates authenticated requests through Gemini and rejects oversized input', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  global.fetch = async () => new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: 'Gemini answer' }] } }]
  }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });
  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'Bearer test-backend-token-32-characters'
  };

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers,
    body: JSON.stringify({ message: 'Open YouTube', language: 'en-US', history: [] })
  });
  assert.equal(response.status, 200, response.body);
  const result = JSON.parse(response.body);
  assert.equal(result.source, 'online');
  assert.equal(result.metadata.provider, 'gemini');
  assert.equal(result.answer, 'Gemini answer');

  const oversized = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers,
    body: JSON.stringify({ message: 'x'.repeat(12001) })
  });
  assert.equal(oversized.status, 413, oversized.body);
});

test('returns Gemini quota failures immediately without local-model fallback', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let providerCalls = 0;
  global.fetch = async () => {
    providerCalls += 1;
    return new Response(JSON.stringify({ error: { message: 'quota exhausted' } }), {
      status: 429,
      headers: { 'Content-Type': 'application/json' }
    });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'test-backend-token-32-characters'
    },
    body: JSON.stringify({ message: 'Explain a difficult topic', language: 'en-US', history: [] })
  });

  assert.equal(response.status, 429, response.body);
  assert.equal(providerCalls, 1);
  const result = JSON.parse(response.body);
  assert.equal(result.success, false);
  assert.equal(result.errorCategory, 'RATE_LIMITED');
  assert.match(result.answer, /Gemini AI is rate limited/);
});

test('fails over from a Gemini 503 to the configured fast Gemini model within one retry', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  const requestedModels = [];
  global.fetch = async input => {
    const model = new URL(String(input)).pathname.split('/').pop().split(':')[0];
    requestedModels.push(model);
    if (model === 'gemini-3.8-flash') {
      return new Response(JSON.stringify({
        error: { code: 503, status: 'UNAVAILABLE', message: 'Primary model is under high demand' }
      }), { status: 503, headers: { 'Content-Type': 'application/json' } });
    }
    return new Response(JSON.stringify({
      candidates: [{ content: { parts: [{ text: 'Fallback answered quickly' }] } }]
    }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ message: 'Reply briefly', history: [], language: 'en-US' })
  });
  assert.equal(response.status, 200, response.body);
  const result = JSON.parse(response.body);
  assert.equal(result.answer, 'Fallback answered quickly');
  assert.equal(result.metadata.model, 'gemini-flash-lite-latest');
  assert.equal(result.metadata.attempts, 2);
  assert.deepEqual(requestedModels, ['gemini-3.8-flash', 'gemini-flash-lite-latest']);
});

test('stops after the primary and fallback Gemini models both return 503', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  const requestedModels = [];
  global.fetch = async input => {
    requestedModels.push(new URL(String(input)).pathname.split('/').pop().split(':')[0]);
    return new Response(JSON.stringify({
      error: { code: 503, status: 'UNAVAILABLE', message: 'Model is under high demand' }
    }), { status: 503, headers: { 'Content-Type': 'application/json' } });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ message: 'Reply briefly', history: [], language: 'en-US' })
  });
  assert.equal(response.status, 503, response.body);
  const result = JSON.parse(response.body);
  assert.equal(result.metadata.providerStatus, 503);
  assert.equal(result.metadata.model, 'gemini-flash-lite-latest');
  assert.equal(result.metadata.attempts, 2);
  assert.deepEqual(requestedModels, ['gemini-3.8-flash', 'gemini-flash-lite-latest']);
});

test('AI health advertises Gemini only and never reports a local model', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/ai/health', {
    headers: { Authorization: 'test-backend-token-32-characters' }
  });
  assert.equal(response.status, 200, response.body);
  const health = JSON.parse(response.body);
  assert.equal(health.provider, 'gemini');
  assert.equal(health.onlineAvailable, true);
  assert.equal(Object.hasOwn(health, 'localProvider'), false);
});

test('stores Gemini requests and responses in SQLite without secrets or image data', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  global.fetch = async () => new Response(JSON.stringify({
    candidates: [{ content: { parts: [{ text: 'Saved Gemini response' }] } }]
  }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/ai/orchestrate', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({
      message: 'Please save this exchange',
      history: [],
      requestSecret: 'must-not-be-stored',
      imageData: 'cHJpdmF0ZS1pbWFnZS1ieXRlcw=='
    })
  });
  assert.equal(response.status, 200, response.body);

  const history = await request(server, '/api/admin/ai-requests?limit=1', {
    headers: { Authorization: 'Bearer test-backend-token-32-characters' }
  });
  assert.equal(history.status, 200, history.body);
  const [record] = JSON.parse(history.body).requests;
  assert.equal(record.path, '/api/ai/orchestrate');
  assert.equal(record.request.message, 'Please save this exchange');
  assert.equal(record.request.requestSecret, '[REDACTED]');
  assert.match(record.request.imageData, /inline media omitted/);
  assert.equal(record.response.success, true);
  assert.equal(record.response.answer, 'Saved Gemini response');
  assert.equal(record.responseStatus, 200);
  assert.equal(typeof record.durationMs, 'number');
  assert.doesNotMatch(history.body, /must-not-be-stored|cHJpdmF0ZS1pbWFnZS1ieXRlcw==/);
});

test('protects AI request history with the backend administrator token', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/admin/ai-requests');
  assert.equal(response.status, 401, response.body);
});

test('signals when the server is connected but the upstream AI provider failed', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/chat', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ message: 'Hello', history: [], webSearch: false })
  });

  assert.match(String(response.status), /^(429|502|504)$/);
  const payload = JSON.parse(response.body);
  assert.equal(payload.provider, 'gemini');
  assert.match(String(payload.message || payload.error || ''), /server.*connected|AI provider/i);
});

test('retries transient Gemini interaction failures before succeeding', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const originalFetch = global.fetch;
  const attempts = [];
  global.fetch = async (...args) => {
    attempts.push(args[0]);
    if (attempts.length < 2) {
      return {
        ok: false,
        status: 503,
        headers: new Headers({ 'retry-after': '0' }),
        text: async () => JSON.stringify({ error: { message: 'temporary service issue' } })
      };
    }
    return {
      ok: true,
      status: 200,
      headers: new Headers(),
      text: async () => JSON.stringify({
        candidates: [{ content: { parts: [{ text: 'Recovered response' }] } }]
      })
    };
  };

  try {
    const response = await request(server, '/api/interactions/content', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: 'Bearer test-backend-token-32-characters'
      },
      body: JSON.stringify({ prompt: 'Recover from a transient failure', history: [], language: 'en-us', webSearch: false })
    });

    assert.equal(response.status, 200, response.body);
    assert.match(response.body, /Recovered response/);
    assert.equal(attempts.length, 2);
  } finally {
    global.fetch = originalFetch;
  }
});

test('limits repeated Gemini 5xx failures to one retry across chat endpoints', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let providerCalls = 0;
  global.fetch = async () => {
    providerCalls += 1;
    return new Response(JSON.stringify({ error: { message: 'temporary service issue' } }), {
      status: 503,
      headers: { 'Content-Type': 'application/json', 'Retry-After': '0' }
    });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'Bearer test-backend-token-32-characters'
  };
  const chat = await request(server, '/api/chat', {
    method: 'POST',
    headers,
    body: JSON.stringify({ message: 'Reply briefly', history: [] })
  });
  assert.equal(chat.status, 502, chat.body);
  assert.equal(providerCalls, 2);

  const interaction = await request(server, '/api/interactions/content', {
    method: 'POST',
    headers,
    body: JSON.stringify({ prompt: 'Reply briefly' })
  });
  assert.equal(interaction.status, 503, interaction.body);
  assert.equal(providerCalls, 4);

  const stream = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers,
    body: JSON.stringify({ message: 'Reply briefly', history: [] })
  });
  assert.equal(stream.status, 200, stream.body);
  assert.match(stream.body, /"status":502/);
  assert.equal(providerCalls, 6);
});

test('does not retry Gemini quota failures on interaction or streaming calls', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let providerCalls = 0;
  global.fetch = async () => {
    providerCalls += 1;
    return new Response(JSON.stringify({ error: { message: 'quota exhausted' } }), {
      status: 429,
      headers: { 'Content-Type': 'application/json' }
    });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'test-backend-token-32-characters'
  };
  const interaction = await request(server, '/api/interactions/content', {
    method: 'POST',
    headers,
    body: JSON.stringify({ prompt: 'Summarize this issue' })
  });
  assert.equal(interaction.status, 429, interaction.body);
  assert.equal(providerCalls, 1);

  const stream = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers,
    body: JSON.stringify({ message: 'Explain a difficult topic' })
  });
  assert.equal(stream.status, 200, stream.body);
  assert.match(stream.body, /"status":429/);
  assert.equal(providerCalls, 2);
});

test('validates authenticated streaming chat payloads before opening the stream', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/chat/stream', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ history: [] })
  });
  assert.equal(response.status, 400, response.body);
  assert.deepEqual(JSON.parse(response.body), { error: 'Message is required' });
});

test('accepts native requests without Origin and rejects unconfigured browser origins', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const homepage = await request(server, '/');
  assert.equal(homepage.status, 200, homepage.body);
  assert.match(homepage.headers['content-type'], /text\/html/);
  assert.match(homepage.body, /UNIS Assistant/);
  assert.match(homepage.body, /Backend service online/);

  const nativeHealth = await request(server, '/health');
  assert.equal(nativeHealth.status, 200);

  const browserHealth = await request(server, '/health', {
    headers: { Origin: 'https://untrusted.example' }
  });
  assert.equal(browserHealth.status, 403);
});

test('exposes a safe public config and connection status for authenticated clients', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const config = await request(server, '/api/config');
  assert.equal(config.status, 200, config.body);
  const configPayload = JSON.parse(config.body);
  assert.equal(typeof configPayload.publicBaseUrl, 'string');
  assert.equal(configPayload.backendTokenConfigured, true);
  assert.ok(!configPayload.hasOwnProperty('geminiApiKey'));

  const connect = await request(server, '/api/connect', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({
      deviceId: 'device-android-test',
      deviceName: 'UNIS Test Device',
      platform: 'android',
      appVersion: '1.0.0'
    })
  });
  assert.equal(connect.status, 200, connect.body);
  const connectPayload = JSON.parse(connect.body);
  assert.equal(connectPayload.deviceConnected, true);

  const status = await request(server, '/api/status', {
    headers: { Authorization: 'Bearer test-backend-token-32-characters' }
  });
  assert.equal(status.status, 200, status.body);
  const statusPayload = JSON.parse(status.body);
  assert.equal(statusPayload.connected, true);
  assert.equal(statusPayload.deviceConnected, true);
});

test('accepts chat messages and validates sender and message', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/messages', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ sender: 'alice', message: 'Hello UNIS', sessionId: 'chat-test-session' })
  });
  assert.equal(response.status, 201, response.body);
  const saved = JSON.parse(response.body);
  assert.equal(saved.success, true);
  assert.equal(saved.message.sender, 'alice');
  assert.equal(saved.message.message, 'Hello UNIS');
  assert.equal(saved.message.sessionId, 'chat-test-session');
  assert.equal(typeof saved.processingMs, 'number');

  const history = await request(server, '/api/messages?sessionId=chat-test-session', {
    headers: { Authorization: 'Bearer test-backend-token-32-characters' }
  });
  assert.equal(history.status, 200, history.body);
  assert.ok(JSON.parse(history.body).messages.some(message => message.id === saved.message.id));

  const invalid = await request(server, '/api/messages', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ sender: 'alice' })
  });
  assert.equal(invalid.status, 400, invalid.body);
});

test('protects media generation routes and validates prompts', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const unauthorized = await request(server, '/api/generate/image', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ prompt: 'A blue city' })
  });
  assert.equal(unauthorized.status, 401, unauthorized.body);

  const invalid = await request(server, '/api/generate/video', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ prompt: '   ' })
  });
  assert.equal(invalid.status, 400, invalid.body);
});

test('generates an inline image data URL for the Android media renderer', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let providerRequest;
  global.fetch = async (input, init) => {
    const requestUrl = typeof input === 'string' ? input : input.url;
    const requestBody = init?.body || (input instanceof Request ? await input.clone().text() : '');
    providerRequest = { url: requestUrl, body: JSON.parse(requestBody) };
    return new Response(JSON.stringify({
      id: 'test-image-interaction',
      status: 'completed',
      model: 'gemini-3.1-flash-image',
      output_text: 'Generated image',
      output_image: { type: 'image', mime_type: 'image/jpeg', data: 'aGVsbG8=' }
    }), { status: 200, headers: { 'Content-Type': 'application/json' } });
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/generate/image', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ prompt: 'A red apple on white' })
  });

  assert.equal(response.status, 200, response.body);
  const payload = JSON.parse(response.body);
  assert.equal(payload.dataUrl, 'data:image/jpeg;base64,aGVsbG8=');
  assert.equal(payload.mimeType, 'image/jpeg');
  assert.match(providerRequest.url, /\/interactions(?:\?|$)/);
  assert.equal(providerRequest.body.model, 'gemini-3.1-flash-image');
  assert.deepEqual(providerRequest.body.response_format, {
    type: 'image',
    mime_type: 'image/jpeg',
    aspect_ratio: '1:1',
    image_size: '1K'
  });
});

test('creates video tasks and exposes a polling status endpoint', async t => {
  const server = await startServer();
  t.after(() => server.close());
  const headers = {
    'Content-Type': 'application/json',
    Authorization: 'Bearer test-backend-token-32-characters'
  };
  const created = await request(server, '/api/generate/video', {
    method: 'POST',
    headers,
    body: JSON.stringify({ prompt: 'A short ocean sunset' })
  });
  assert.equal(created.status, 202, created.body);
  const task = JSON.parse(created.body);
  assert.equal(typeof task.taskId, 'string');
  assert.equal(task.status, 'pending');
  assert.match(task.statusUrl, new RegExp(`/api/generate/video/${task.taskId}$`));

  const status = await request(server, `/api/generate/video/${task.taskId}`, { headers });
  assert.equal(status.status, 200, status.body);
  const statusPayload = JSON.parse(status.body);
  assert.equal(statusPayload.taskId, task.taskId);
  assert.ok(['pending', 'failed', 'completed'].includes(statusPayload.status));
});

test('protects vision and validates camera image input', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const unauthorized = await request(server, '/api/vision', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ image: 'abc', mediaType: 'image/jpeg', prompt: 'Describe this' })
  });
  assert.equal(unauthorized.status, 401, unauthorized.body);

  const invalid = await request(server, '/api/vision', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ image: 'abc', mediaType: 'image/gif', prompt: 'Describe this' })
  });
  assert.equal(invalid.status, 400, invalid.body);
});

test('sends an attached image and prompt to Gemini vision', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let sentPayload;
  global.fetch = async (_url, options) => {
    sentPayload = JSON.parse(options.body);
    return {
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ candidates: [{ content: { parts: [{ text: 'A blue cup on a table.' }] } }] })
    };
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const response = await request(server, '/api/vision', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({
      prompt: 'What is in this photo?',
      image: Buffer.from('sample image bytes').toString('base64'),
      mediaType: 'image/jpeg',
      language: 'en-us'
    })
  });

  assert.equal(response.status, 200, response.body);
  assert.equal(JSON.parse(response.body).text, 'A blue cup on a table.');
  const userContent = sentPayload.contents[sentPayload.contents.length - 1];
  assert.equal(userContent.parts[0].text, 'What is in this photo?');
  assert.deepEqual(userContent.parts[1].inlineData, {
    mimeType: 'image/jpeg',
    data: Buffer.from('sample image bytes').toString('base64')
  });
});

test('sends multiple attached images with one prompt to Gemini vision', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let sentPayload;
  global.fetch = async (_url, options) => {
    sentPayload = JSON.parse(options.body);
    return {
      ok: true,
      status: 200,
      text: async () => JSON.stringify({ candidates: [{ content: { parts: [{ text: 'The images show two views of a bicycle.' }] } }] })
    };
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const firstImage = Buffer.from('first image bytes').toString('base64');
  const secondImage = Buffer.from('second image bytes').toString('base64');
  const response = await request(server, '/api/vision', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({
      prompt: 'Compare these photos.',
      images: [
        { image: firstImage, mediaType: 'image/jpeg' },
        { image: secondImage, mediaType: 'image/jpeg' }
      ],
      language: 'en-us'
    })
  });

  assert.equal(response.status, 200, response.body);
  const userContent = sentPayload.contents[sentPayload.contents.length - 1];
  assert.equal(userContent.parts[0].text, 'Compare these photos.');
  assert.deepEqual(userContent.parts.slice(1).map(part => part.inlineData), [
    { mimeType: 'image/jpeg', data: firstImage },
    { mimeType: 'image/jpeg', data: secondImage }
  ]);
});

test('rejects more than four attached images', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const response = await request(server, '/api/vision', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({
      prompt: 'Compare these photos.',
      images: Array.from({ length: 5 }, () => ({ image: 'aW1hZ2U=', mediaType: 'image/jpeg' }))
    })
  });

  assert.equal(response.status, 400, response.body);
  assert.match(JSON.parse(response.body).error, /one and four images/);
});

test('retries transient image search failures and reports provider rate limits', async t => {
  const server = await startServer();
  const originalFetch = global.fetch;
  let attempts = 0;
  let rateLimited = false;
  global.fetch = async requestUrl => {
    if (rateLimited) {
      return {
        ok: false,
        status: 429,
        headers: { get: name => name.toLowerCase() === 'retry-after' ? '30' : null }
      };
    }
    if (String(requestUrl).startsWith('https://upload.wikimedia.org/')) {
      return new Response(Buffer.from([0xff, 0xd8, 0xff, 0xd9]), {
        status: 200,
        headers: { 'content-type': 'image/jpeg', 'content-length': '4' }
      });
    }
    attempts += 1;
    if (attempts === 1) return { ok: false, status: 502, headers: { get: () => null } };
    return {
      ok: true,
      status: 200,
      json: async () => ({ query: { pages: {
        1: { title: 'File:Apple.jpg', imageinfo: [{ descriptionurl: 'https://commons.wikimedia.org/wiki/File:Apple.jpg', thumburl: 'https://upload.wikimedia.org/apple.jpg' }] }
      } } })
    };
  };
  t.after(() => {
    global.fetch = originalFetch;
    server.close();
  });

  const headers = { Authorization: 'Bearer test-backend-token-32-characters' };
  const recovered = await request(server, '/api/search/images?q=apple', { headers });
  assert.equal(recovered.status, 200, recovered.body);
  assert.equal(attempts, 2);
  const image = JSON.parse(recovered.body).images[0];
  assert.ok(image);
  const previewUrl = new URL(image.imageUrl);
  assert.equal(previewUrl.pathname, '/api/search/image');

  const preview = await request(server, previewUrl.pathname + previewUrl.search);
  assert.equal(preview.status, 200, preview.body);
  assert.match(preview.headers['content-type'], /^image\/jpeg/);
  assert.equal(preview.body.length, 4);

  const invalidSignature = await request(server,
    `/api/search/image?${new URLSearchParams({ url: 'https://upload.wikimedia.org/apple.jpg', sig: '0'.repeat(64) })}`);
  assert.equal(invalidSignature.status, 403);

  rateLimited = true;
  const limited = await request(server, '/api/search/images?q=apple', { headers });
  assert.equal(limited.status, 503, limited.body);
  assert.equal(limited.headers['retry-after'], '30');
  assert.equal(JSON.parse(limited.body).serverConnected, true);
});

test('exposes multimodal Gemini API routes and media asset management', async t => {
  const server = await startServer();
  t.after(() => server.close());

  const liveChat = await request(server, '/api/live/chat', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ sessionId: 'live-session', message: 'Explain the plan' })
  });
  assert.notEqual(liveChat.status, 401, liveChat.body);
  assert.ok(['200', '502', '503', '504'].includes(String(liveChat.status)), liveChat.body);

  const content = await request(server, '/api/interactions/content', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ prompt: 'Write a product launch brief', model: 'gemini-3.8-flash' })
  });
  assert.notEqual(content.status, 401, content.body);
  assert.ok(['200', '502', '503', '504'].includes(String(content.status)), content.body);

  const asset = await request(server, '/api/media/assets', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ action: 'register', asset: { id: 'demo-asset-1', type: 'video', name: 'demo.mp4' } })
  });
  assert.equal(asset.status, 200, asset.body);
  const assetPayload = JSON.parse(asset.body);
  assert.equal(assetPayload.ok, true);
  assert.equal(assetPayload.asset && assetPayload.asset.id, 'demo-asset-1');

  const toolCall = await request(server, '/api/media/tool', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Authorization: 'Bearer test-backend-token-32-characters'
    },
    body: JSON.stringify({ name: 'list_assets', arguments: {} })
  });
  assert.equal(toolCall.status, 200, toolCall.body);
  const toolPayload = JSON.parse(toolCall.body);
  assert.equal(toolPayload.ok, true);
  assert.equal(Array.isArray(toolPayload.result), true);
});

test('closes and removes the temporary SQLite audit database', () => {
  aiAuditStore.close();
  for (const suffix of ['', '-shm', '-wal']) {
    fs.rmSync(`${auditDatabasePath}${suffix}`, { force: true });
  }
  assert.equal(fs.existsSync(auditDatabasePath), false);
});
