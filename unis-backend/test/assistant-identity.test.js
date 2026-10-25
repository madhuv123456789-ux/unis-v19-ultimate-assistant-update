const assert = require('node:assert/strict');
const test = require('node:test');
const {
  IDENTITY_INSTRUCTION,
  getIdentityInstruction,
  getIdentityResponse,
  normalizeAssistantName
} = require('../assistant-identity');

test('answers identity and developer questions with the UNIS project facts', () => {
  assert.equal(getIdentityResponse('Who are you?'), 'I’m UNIS, your personal AI assistant.');
  assert.equal(
    getIdentityResponse('Who developed you?'),
    'I’m UNIS, developed by Madhu Veeragattu at Anithyagah Tech Solutions.'
  );
  assert.equal(
    getIdentityResponse('What company created you?'),
    'I’m UNIS, developed by Madhu Veeragattu at Anithyagah Tech Solutions.'
  );
  assert.equal(
    getIdentityResponse('Who is your developer who builds you?'),
    'I’m UNIS, developed by Madhu Veeragattu at Anithyagah Tech Solutions.'
  );
  assert.match(getIdentityResponse('Are you Meta AI?'), /I’m UNIS/u);
  assert.match(getIdentityResponse('Who are you and who built you?'), /Anithyagah Tech Solutions/u);
});

test('answers common Hindi, Telugu, and Tamil identity questions in the same language', () => {
  assert.match(getIdentityResponse('आप कौन हैं?'), /मैं UNIS हूँ/u);
  assert.match(getIdentityResponse('आपको किसने बनाया?', 'hi-IN'), /Madhu Veeragattu/u);
  assert.match(getIdentityResponse('మీరు ఎవరు?'), /నేను UNIS/u);
  assert.match(getIdentityResponse('మీ డెవలపర్ ఎవరు?'), /Anithyagah Tech Solutions/u);
  assert.match(getIdentityResponse('mee developer evaru?', 'te-IN'), /Madhu Veeragattu/u);
  assert.match(getIdentityResponse('நீங்கள் யார்?'), /நான் UNIS/u);
  assert.match(getIdentityResponse('உங்கள் டெவலப்பர் யார்?'), /Madhu Veeragattu/u);
});

test('uses the selected voice gender for Telugu self-identification', () => {
  assert.equal(
    getIdentityResponse('మీరు ఎవరు?', 'te-IN', 2),
    'నేను UNIS, మీ వ్యక్తిగత AI సహాయకుడిని.'
  );
  assert.equal(
    getIdentityResponse('మీరు ఎవరు?', 'te-IN', 1),
    'నేను UNIS, మీ వ్యక్తిగత AI సహాయకురాలిని.'
  );
  assert.equal(
    getIdentityResponse('మీరు ఎవరు?', 'te-IN'),
    'నేను UNIS, మీ వ్యక్తిగత AI సహాయకురాలిని.'
  );
});

test('uses a validated custom display name without changing developer identity', () => {
  assert.equal(getIdentityResponse('Who are you?', 'en-US', undefined, 'Lilis'), 'I’m Lilis, your personal AI assistant.');
  assert.equal(
    getIdentityResponse('Who developed you?', 'en-US', undefined, 'Lilis'),
    'I’m Lilis, developed by Madhu Veeragattu at Anithyagah Tech Solutions.'
  );
  assert.match(getIdentityResponse('మీరు ఎవరు?', 'te-IN', 2, 'Lilis'), /నేను Lilis/u);
  assert.equal(normalizeAssistantName('  Lilis   Assistant  '), 'Lilis Assistant');
  assert.equal(normalizeAssistantName('x'.repeat(31)), 'UNIS');
  assert.match(getIdentityInstruction('Lilis'), /"Lilis"/u);
  assert.match(getIdentityInstruction('Lilis'), /UNIS app was developed/u);
});

test('does not intercept ordinary questions or expose provider identity in its guidance', () => {
  assert.equal(getIdentityResponse('What can you do?'), null);
  assert.equal(getIdentityResponse('Who developed the Android app?'), null);
  assert.match(IDENTITY_INSTRUCTION, /Anithyagah Tech Solutions/u);
  assert.match(IDENTITY_INSTRUCTION, /Do not substitute the underlying AI model/u);
});
