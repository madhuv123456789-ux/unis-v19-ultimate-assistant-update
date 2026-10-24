# GitHub Serverless Workspace

A static application hosted on Cloudflare Pages that uses GitHub OAuth, GitHub REST APIs, GitHub Releases/LFS, and GitHub Actions for deployment. It contains no traditional third-party backend service and no Gemini API key.

## Architecture

- **Frontend:** Cloudflare Pages static site (`public/`).
- **Repository storage:** GitHub Repository REST API and Octokit.js.
- **Large assets:** GitHub Releases and Git LFS. Use a release asset URL for browser downloads and LFS for large repository files.
- **Authentication:** GitHub OAuth device flow. Tokens remain in memory for the browser session only.
- **Background work:** GitHub Actions scheduled cron, manual dispatch, and `repository_dispatch` events.
- **Deployment:** GitHub Actions deploys the static `public/` directory to Cloudflare Pages. GitHub Pages is not the production host.
- **Secrets:** The Cloudflare Pages API token is stored as a GitHub Actions secret. Public OAuth and repository settings are GitHub Actions variables. No secret is committed.

## Required setup

1. Create a GitHub OAuth App for device flow and record its client ID.
2. Create a Cloudflare Pages project named `unis-workspace`.
3. Create a Cloudflare API token with **Cloudflare Pages: Edit** permission, scoped to the intended Cloudflare account.
4. In the GitHub repository, configure these Actions variables:
   - `GITHUB_OAUTH_CLIENT_ID`: OAuth App client ID.
   - `GITHUB_TARGET_REPOSITORY`: target repository owner/name. If omitted, the workflow deploys the repository containing this project.
   - `CLOUDFLARE_ACCOUNT_ID`: Cloudflare account ID.
   - `CLOUDFLARE_PAGES_PROJECT`: Cloudflare Pages project name (`unis-workspace`).
5. Add the API token as the GitHub Actions secret `CLOUDFLARE_API_TOKEN`.
6. Configure `GITHUB_API_TOKEN` as a fine-grained token with the required repository contents and releases permissions wherever the application is deployed.
7. Run **Deploy Cloudflare Pages** from GitHub Actions once to publish the site to Cloudflare. Verify the `*.pages.dev` URL, then disable GitHub Pages in repository settings.

The workflow is at `.github/workflows/deploy-cloudflare-pages.yml` at the repository root and builds on pushes to `main` that touch `github-serverless/`. Set the production branch for the Cloudflare Pages project to `main`. Do not put the Cloudflare API token in a workflow variable, build variable, or the static site.

## Local development

```powershell
cd github-serverless
Copy-Item .env.example .env
npm install
npm run dev
```

Set `GITHUB_REPOSITORY`, `GITHUB_API_TOKEN`, and the OAuth client ID in `.env`. The file is ignored by Git.

To safely configure or rotate the local repository token, run
`.\configure-github-token.ps1` from PowerShell in this directory. It prompts
for the token without echoing it, verifies account and repository write access,
and writes the credential only to the ignored `.env` file.

## Workflow invocation

Manual: open Actions and select **GitHub Workspace Backend**.
Scheduled: the workflow runs daily at 09:00 UTC.
Repository dispatch: send an authenticated event from a trusted repository or service.

## Security rules

- Use fine-grained PATs with minimum permissions.
- Never expose a client secret in the browser.
- Never persist OAuth access tokens in local storage.
- Never commit `.env`, `.env.local`, generated artifacts, or secrets.
- Validate event payloads and enforce rate limits before API calls.
- Rotate any existing exposed key immediately and remove it from the Git history if necessary.
- The application does not use Gemini or any other third-party AI key.

## Production notes

The current static client cannot safely own an OAuth client secret or persistent API process. The serverless local API is optional for local development. For production repository mutations, use a trusted GitHub Actions workflow or a protected serverless function with secure secret storage. Cloudflare Pages hosts only the static frontend; it is not a persistent backend.
