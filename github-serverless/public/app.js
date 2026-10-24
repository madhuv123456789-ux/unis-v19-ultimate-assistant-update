const config = window.GITHUB_APP_CONFIG;
const state = { token: null, editingId: null, repository: config.repository };
const $ = (selector) => document.querySelector(selector);
const elements = {
  connect: $('#connectButton'), oauthStatus: $('#oauthStatus'), apiStatus: $('#apiStatus'),
  create: $('#createButton'), form: $('#itemForm'), title: $('#itemTitle'), content: $('#itemContent'),
  list: $('#itemList'), releases: $('#releaseList'), message: $('#message'), dialog: $('#oauthDialog'), authorize: $('#authorizeButton')
};

function showMessage(text, kind = 'success') {
  elements.message.textContent = text;
  elements.message.style.color = kind === 'error' ? '#ff9eae' : '#58e7ff';
}

async function api(path, options = {}) {
  if (!state.token) throw new Error('Connect GitHub first.');
  const response = await fetch(`${config.apiBaseUrl}${path}`, {
    ...options,
    headers: { Accept: 'application/vnd.github+json', Authorization: `Bearer ${state.token}`, 'X-GitHub-Api-Version': '2022-11-28', ...(options.headers || {}) }
  });
  const data = await response.json().catch(() => ({}));
  if (!response.ok) throw new Error(data.message || `GitHub API request failed (${response.status})`);
  return data;
}

function setConnected(connected) {
  elements.oauthStatus.textContent = connected ? 'Connected' : 'Not connected';
  elements.connect.textContent = connected ? 'Disconnect' : 'Connect GitHub';
  elements.create.disabled = !connected;
}

function encodeBase64(value) {
  const bytes = new TextEncoder().encode(value);
  let binary = '';
  bytes.forEach((byte) => { binary += String.fromCharCode(byte); });
  return btoa(binary);
}

async function requestDeviceCode() {
  const response = await fetch('https://github.com/login/device/code', {
    method: 'POST',
    headers: { Accept: 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' },
    body: new URLSearchParams({ client_id: config.oauthClientId, scope: 'repo' })
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error_description || data.error || 'Unable to start GitHub authorization.');
  return data;
}

async function pollDeviceToken(deviceCode) {
  while (true) {
    await new Promise((resolve) => setTimeout(resolve, 5000));
    const response = await fetch('https://github.com/login/oauth/access_token', {
      method: 'POST', headers: { Accept: 'application/json', 'Content-Type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({ client_id: config.oauthClientId, device_code: deviceCode, grant_type: 'urn:ietf:params:oauth:grant-type:device_code' })
    });
    const data = await response.json();
    if (data.access_token) return data.access_token;
    if (data.error === 'authorization_pending') continue;
    if (data.error === 'slow_down') { await new Promise((resolve) => setTimeout(resolve, 5000)); continue; }
    throw new Error(data.error_description || data.error || 'GitHub authorization failed.');
  }
}

async function beginConnection() {
  if (state.token) { state.token = null; setConnected(false); showMessage('GitHub session ended.'); return; }
  elements.authorize.disabled = true;
  elements.authorize.textContent = 'Authorizing…';
  try {
    const device = await requestDeviceCode();
    showMessage(`Open ${device.user_code} on github.com and authorize the application.`);
    state.token = await pollDeviceToken(device.device_code);
    setConnected(true);
    await loadRepository();
    showMessage('GitHub connection established for this browser session.');
  } catch (error) { showMessage(error.message, 'error'); }
  finally { elements.authorize.disabled = false; elements.authorize.textContent = 'Authorize'; }
}

async function loadRepository() {
  try {
    elements.apiStatus.textContent = 'Loading';
    const repo = await api(`/repos/${state.repository}`);
    document.title = `${repo.name} · GitHub Workspace`;
    elements.apiStatus.textContent = 'Connected';
    const items = await api(`/repos/${state.repository}/contents?ref=${encodeURIComponent(repo.default_branch)}`);
    renderItems(items.filter((item) => item.type === 'file'));
    const releases = await api(`/repos/${state.repository}/releases?per_page=10`);
    renderReleases(releases);
  } catch (error) {
    elements.apiStatus.textContent = 'Unavailable';
    showMessage(error.message, 'error');
  }
}

function renderItems(items) {
  elements.list.innerHTML = '';
  if (!items.length) { elements.list.innerHTML = '<div class="empty">No files found.</div>'; return; }
  for (const item of items) {
    const card = document.createElement('article');
    card.className = 'item-card';
    card.innerHTML = `<h3>${escapeHtml(item.name)}</h3><div class="item-meta">${item.size} bytes · ${item.path}</div><p>${escapeHtml(item.download_url ? 'Use the Raw Content API for the complete file.' : 'Content is available through the GitHub API.')}</p><div class="button-row"><button class="secondary-button" data-open="${item.path}">Open</button><button class="danger-button" data-delete="${item.path}">Delete</button></div>`;
    elements.list.append(card);
  }
}

function renderReleases(releases) {
  elements.releases.innerHTML = '';
  if (!releases.length) { elements.releases.innerHTML = '<div class="empty">No releases.</div>'; return; }
  for (const release of releases) {
    const card = document.createElement('article');
    card.className = 'release-card';
    card.innerHTML = `<h3>${escapeHtml(release.name || release.tag_name)}</h3><div class="release-meta">${escapeHtml(release.tag_name)} · ${new Date(release.published_at).toLocaleDateString()}</div><div class="button-row">${release.assets.map((asset) => `<a class="secondary-button" href="${asset.browser_download_url}">Download ${escapeHtml(asset.name)}</a>`).join('')}</div>`;
    elements.releases.append(card);
  }
}

function escapeHtml(value) { return String(value).replace(/[&<>'"]/g, (char) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', "'": '&#39;', '"': '&quot;' })[char]); }

function resetForm() { state.editingId = null; elements.form.hidden = true; elements.title.value = ''; elements.content.value = ''; }

async function saveItem(event) {
  event.preventDefault();
  if (!state.token) return showMessage('Connect GitHub first.', 'error');
  try {
    const path = elements.title.value.trim().replace(/^\/+/, '');
    const payload = { message: state.editingId ? 'Update content' : 'Create content', content: encodeBase64(elements.content.value), encoding: 'base64' };
    await api(`/repos/${state.repository}/contents/${encodeURIComponent(path)}`, { method: state.editingId ? 'PUT' : 'PUT', body: JSON.stringify({ ...payload, path }) });
    showMessage('Content saved through the GitHub REST API.');
    resetForm(); await loadRepository();
  } catch (error) { showMessage(error.message, 'error'); }
}

elements.connect.addEventListener('click', beginConnection);
elements.create.addEventListener('click', () => { resetForm(); elements.form.hidden = false; elements.title.focus(); });
elements.form.addEventListener('submit', saveItem);
$('#cancelForm').addEventListener('click', resetForm);
elements.authorize.addEventListener('click', beginConnection);
elements.list.addEventListener('click', async (event) => {
  const deletePath = event.target.dataset.delete;
  if (!deletePath) return;
  try { await api(`/repos/${state.repository}/contents/${encodeURIComponent(deletePath)}`, { method: 'DELETE', body: JSON.stringify({ message: 'Delete content' }) }); showMessage('Item deleted.'); await loadRepository(); }
  catch (error) { showMessage(error.message, 'error'); }
});

setConnected(false);
