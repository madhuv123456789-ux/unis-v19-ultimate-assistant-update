import { readFile, writeFile } from 'node:fs/promises';
import { resolve } from 'node:path';

const root = resolve(import.meta.dirname, '..');
const configPath = resolve(root, 'public/config.js');
const template = await readFile(configPath, 'utf8');
const clientId = process.env.GITHUB_OAUTH_CLIENT_ID;
const repository = process.env.GITHUB_TARGET_REPOSITORY || process.env.GITHUB_REPOSITORY;

if (!clientId || !repository) {
  throw new Error('GITHUB_OAUTH_CLIENT_ID and GITHUB_TARGET_REPOSITORY (or GITHUB_REPOSITORY) are required to build the static site.');
}
if (!/^[\w.-]+\/[\w.-]+$/.test(repository)) throw new Error('GITHUB_REPOSITORY must use owner/name format.');

const output = template
  .replaceAll('__GITHUB_OAUTH_CLIENT_ID__', clientId)
  .replaceAll('__GITHUB_REPOSITORY__', repository);
await writeFile(configPath, output);
console.log('Generated static GitHub configuration.');
