import 'dotenv/config';
import express from 'express';
import { createServer } from 'node:http';
import { fileURLToPath } from 'node:url';
import { Octokit } from '@octokit/rest';

const port = Number(process.env.PORT || 4173);
const bindHost = process.env.BIND_HOST || '127.0.0.1';
const repository = process.env.GITHUB_REPOSITORY;
const branch = process.env.GITHUB_BRANCH || 'main';
const token = process.env.GITHUB_API_TOKEN || '';
const app = express();

if (!repository) throw new Error('GITHUB_REPOSITORY is required.');
const octokit = token ? new Octokit({ auth: token, baseUrl: 'https://api.github.com', userAgent: 'github-serverless-workspace' }) : null;
app.disable('x-powered-by');
app.use(express.json({ limit: '1mb' }));
app.use(express.static('public', { extensions: ['html'] }));

function isValidRepository(value) { return /^[\w.-]+\/[\w.-]+$/.test(value); }
function requireRepository(req, res, next) {
  if (!isValidRepository(repository)) return res.status(400).json({ error: 'Invalid repository configuration.' });
  next();
}

app.get('/api/health', requireRepository, (_req, res) => res.json({ status: 'ok', repository, branch, timestamp: new Date().toISOString() }));
app.get('/api/health/details', requireRepository, (_req, res) => res.json({ status: 'ok', repository, branch, aiConfigured: false, localMode: true, timestamp: new Date().toISOString() }));
app.get('/api/ai/health', requireRepository, (_req, res) => res.json({ status: 'ok', onlineAvailable: false, providerConfigured: false, localMode: true, repository, branch, timestamp: new Date().toISOString() }));
app.post('/api/ai/orchestrate', requireRepository, (req, res) => {
  const message = String(req.body?.message || '').trim();
  const answer = message ? `Local mode is active. I can help with this request: ${message}` : 'Local mode is active and ready for your request.';
  res.json({ success: true, answer, source: 'local-mode', language: req.body?.language || 'en', timestamp: new Date().toISOString() });
});
function requireToken(_req, res, next) {
  if (!octokit) return res.status(503).json({ error: 'GITHUB_API_TOKEN is not configured.' });
  next();
}
app.get('/api/repository', requireRepository, requireToken, async (_req, res, next) => {
  try {
    const { data } = await octokit.rest.repos.get({ owner: repository.split('/')[0], repo: repository.split('/')[1] });
    res.json({ name: data.name, full_name: data.full_name, default_branch: data.default_branch, html_url: data.html_url });
  } catch (error) { next(error); }
});
app.get('/api/contents', requireRepository, requireToken, async (req, res, next) => {
  try {
    const [owner, repo] = repository.split('/');
    const { data } = await octokit.rest.repos.getContent({ owner, repo, path: req.query.path || '', ref: req.query.ref || branch });
    res.json(Array.isArray(data) ? data : [data]);
  } catch (error) { next(error); }
});
app.put('/api/contents/*splat', requireRepository, requireToken, async (req, res, next) => {
  try {
    const [owner, repo] = repository.split('/');
    const path = req.params.splat;
    const current = await octokit.rest.repos.getContent({ owner, repo, path, ref: branch }).catch(() => null);
    const payload = { owner, repo, path, message: req.body.message || `Update ${path}`, content: req.body.content, encoding: req.body.encoding || 'utf8', branch };
    if (current) payload.sha = current.data.sha;
    const { data } = await octokit.rest.repos.createOrUpdateFileContents(payload);
    res.status(201).json(data);
  } catch (error) { next(error); }
});
app.delete('/api/contents/*splat', requireRepository, requireToken, async (req, res, next) => {
  try {
    const [owner, repo] = repository.split('/');
    const path = req.params.splat;
    const { data } = await octokit.rest.repos.getContent({ owner, repo, path, ref: branch });
    await octokit.rest.repos.deleteFile({ owner, repo, path, sha: data.sha, message: req.body.message || `Delete ${path}`, branch });
    res.status(204).send();
  } catch (error) { next(error); }
});
app.get('/api/releases', requireRepository, requireToken, async (_req, res, next) => {
  try { const { data } = await octokit.rest.repos.listReleases({ owner: repository.split('/')[0], repo: repository.split('/')[1], per_page: 10 }); res.json(data); }
  catch (error) { next(error); }
});
app.get('/api/releases/:tag/assets/:name', requireRepository, requireToken, async (req, res, next) => {
  try {
    const [owner, repo] = repository.split('/');
    const asset = (await octokit.rest.repos.listReleaseAssets({ owner, repo, release_id: (await octokit.rest.repos.getReleaseByTag({ owner, repo, tag: req.params.tag })).data.id })).data.find((item) => item.name === req.params.name);
    if (!asset) return res.status(404).json({ error: 'Release asset not found.' });
    const stream = await octokit.rest.repos.downloadReleaseAsset({ owner, repo, asset_id: asset.id, headers: { accept: 'application/octet-stream' } });
    res.setHeader('Content-Type', asset.content_type || 'application/octet-stream');
    res.setHeader('Content-Disposition', `attachment; filename="${asset.name}"`);
    stream.data.pipe(res);
  } catch (error) { next(error); }
});
app.use((error, _req, res, _next) => {
  const status = error.status || 500;
  console.error(error);
  res.status(status).json({ error: status >= 500 ? 'Internal server error.' : error.message });
});

const server = createServer(app);
if (process.argv[1] === fileURLToPath(import.meta.url)) {
  server.listen(port, bindHost, () => console.log(`GitHub Workspace API listening on http://${bindHost}:${port}`));
}

export { app, octokit, server };
