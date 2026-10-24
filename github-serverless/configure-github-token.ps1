$ErrorActionPreference = 'Stop'

$envPath = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    throw "Local environment file not found: $envPath"
}

$lines = [System.IO.File]::ReadAllLines($envPath)
$repositoryLine = $lines | Where-Object { $_ -match '^GITHUB_REPOSITORY=' } | Select-Object -First 1
if (-not $repositoryLine) {
    throw 'GITHUB_REPOSITORY is not configured in github-serverless/.env.'
}

$repository = $repositoryLine.Substring('GITHUB_REPOSITORY='.Length).Trim()
if ($repository -notmatch '^[\w.-]+/[\w.-]+$') {
    throw 'GITHUB_REPOSITORY must use owner/name format.'
}

$secureToken = Read-Host 'Enter the replacement GitHub token (input hidden)' -AsSecureString
$tokenPointer = [IntPtr]::Zero
$token = $null

try {
    $tokenPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureToken)
    $token = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($tokenPointer)
    if ([string]::IsNullOrWhiteSpace($token)) {
        throw 'A non-empty GitHub token is required.'
    }

    $headers = @{
        Authorization = "Bearer $token"
        Accept = 'application/vnd.github+json'
        'X-GitHub-Api-Version' = '2022-11-28'
        'User-Agent' = 'unis-github-token-setup'
    }
    $user = Invoke-RestMethod -Uri 'https://api.github.com/user' -Headers $headers -Method Get
    $repo = Invoke-RestMethod -Uri "https://api.github.com/repos/$repository" -Headers $headers -Method Get
    if (-not $repo.permissions.push) {
        throw "The authenticated account does not have write access to $repository."
    }

    $tokenLines = @($lines | Where-Object { $_ -match '^GITHUB_API_TOKEN=' })
    if ($tokenLines.Count -gt 1) {
        throw 'Multiple GITHUB_API_TOKEN settings found; refusing to modify the environment file.'
    }

    $escapedToken = $token.Replace('\', '\\')
    $updatedLines = [System.Collections.Generic.List[string]]::new()
    $updated = $false
    foreach ($line in $lines) {
        if ($line -match '^GITHUB_API_TOKEN=') {
            $updatedLines.Add("GITHUB_API_TOKEN=$escapedToken")
            $updated = $true
        } else {
            $updatedLines.Add($line)
        }
    }
    if (-not $updated) {
        $updatedLines.Add("GITHUB_API_TOKEN=$escapedToken")
    }

    [System.IO.File]::WriteAllLines($envPath, $updatedLines, [System.Text.UTF8Encoding]::new($false))
    Write-Host "GitHub token validated for $($user.login) and $($repo.full_name), then saved to the ignored local .env file."
} catch {
    if ($_.Exception.Response -and $_.Exception.Response.StatusCode.value__ -eq 401) {
        throw 'GitHub rejected the token. Check that the replacement token is valid and has not expired.'
    }
    throw
} finally {
    if ($tokenPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($tokenPointer)
    }
    $token = $null
    if ($secureToken) {
        $secureToken.Dispose()
    }
}
