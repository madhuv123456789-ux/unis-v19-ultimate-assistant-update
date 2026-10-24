$ErrorActionPreference = 'Stop'

$envPath = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    throw "Local environment file not found: $envPath"
}

$endpointInput = Read-Host 'Azure AI Foundry resource endpoint (for example https://RESOURCE.openai.azure.com)'
$deployment = Read-Host 'Azure chat model deployment name'
$apiVersionInput = Read-Host 'Azure chat completions API version (press Enter for 2024-10-21)'
$apiVersion = if ([string]::IsNullOrWhiteSpace($apiVersionInput)) { '2024-10-21' } else { $apiVersionInput.Trim() }
$secureKey = Read-Host 'Azure AI API key (input hidden)' -AsSecureString
$keyPointer = [IntPtr]::Zero
$apiKey = $null

try {
    $endpoint = $null
    if (-not [Uri]::TryCreate($endpointInput.Trim(), [UriKind]::Absolute, [ref]$endpoint) -or
        $endpoint.Scheme -ne 'https' -or $endpoint.UserInfo -or $endpoint.Query -or $endpoint.Fragment -or $endpoint.AbsolutePath -ne '/') {
        throw 'Endpoint must be an HTTPS resource origin, without credentials, path, query, or fragment.'
    }
    if ($deployment.Trim() -notmatch '^[A-Za-z0-9._-]{1,128}$') {
        throw 'Deployment name may contain only letters, numbers, periods, underscores, and hyphens.'
    }
    if ($apiVersion -notmatch '^[A-Za-z0-9._-]{1,64}$') {
        throw 'API version is invalid.'
    }

    $keyPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
    $apiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPointer)
    if ([string]::IsNullOrWhiteSpace($apiKey)) {
        throw 'A non-empty Azure AI API key is required.'
    }

    $chatUri = '{0}/openai/deployments/{1}/chat/completions?api-version={2}' -f `
        $endpoint.GetLeftPart([UriPartial]::Authority), `
        [Uri]::EscapeDataString($deployment.Trim()), `
        [Uri]::EscapeDataString($apiVersion)
    $testBody = @{
        messages = @(
            @{ role = 'system'; content = 'Reply with exactly OK.' },
            @{ role = 'user'; content = 'Test connection.' }
        )
        max_tokens = 5
        stream = $false
    } | ConvertTo-Json -Depth 5 -Compress

    try {
        $testResult = Invoke-RestMethod -Uri $chatUri -Method Post -Headers @{
            'api-key' = $apiKey
        } -ContentType 'application/json' -Body $testBody -TimeoutSec 60
    } catch {
        $statusCode = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        if ($statusCode -eq 401 -or $statusCode -eq 403) {
            throw "Azure rejected the key (HTTP $statusCode). Check the API key and resource access."
        }
        if ($statusCode -eq 404) {
            throw 'Azure returned 404. Check the resource endpoint, deployment name, and API version.'
        }
        if ($statusCode -eq 429) {
            throw 'Azure returned 429. The deployment is reachable, but quota or rate limits prevent the connection test.'
        }
        if ($statusCode -ne 0) {
            throw "Azure chat completion validation failed with HTTP $statusCode."
        }
        throw 'Could not reach the Azure deployment over HTTPS. Check connectivity and the endpoint.'
    }

    if (-not $testResult.choices -or -not $testResult.choices[0].message.content) {
        throw 'Azure responded, but returned no chat completion text.'
    }

    $lines = [System.IO.File]::ReadAllLines($envPath)
    $keys = @('AZURE_AI_ENDPOINT', 'AZURE_AI_DEPLOYMENT', 'AZURE_AI_API_VERSION', 'AZURE_AI_API_KEY')
    foreach ($name in $keys) {
        if (@($lines | Where-Object { $_ -match "^$name=" }).Count -gt 1) {
            throw "Multiple $name settings found; refusing to modify the environment file."
        }
    }

    $values = @{
        AZURE_AI_ENDPOINT = $endpoint.GetLeftPart([UriPartial]::Authority)
        AZURE_AI_DEPLOYMENT = $deployment.Trim()
        AZURE_AI_API_VERSION = $apiVersion
        AZURE_AI_API_KEY = $apiKey
    }
    $updatedLines = [System.Collections.Generic.List[string]]::new()
    $seen = @{}
    foreach ($line in $lines) {
        $matchedName = $null
        foreach ($name in $keys) {
            if ($line -match "^$name=") {
                $matchedName = $name
                break
            }
        }
        if ($matchedName) {
            $updatedLines.Add("$matchedName=$($values[$matchedName])")
            $seen[$matchedName] = $true
        } else {
            $updatedLines.Add($line)
        }
    }
    foreach ($name in $keys) {
        if (-not $seen.ContainsKey($name)) {
            $updatedLines.Add("$name=$($values[$name])")
        }
    }

    [System.IO.File]::WriteAllLines($envPath, $updatedLines, [System.Text.UTF8Encoding]::new($false))
    Write-Host 'Azure AI Foundry endpoint and deployment validated; credentials saved to the ignored local .env file.'
    Write-Host 'Restart the UNIS backend service to enable online AI requests.'
} finally {
    if ($keyPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPointer)
    }
    $apiKey = $null
    if ($secureKey) {
        $secureKey.Dispose()
    }
}
