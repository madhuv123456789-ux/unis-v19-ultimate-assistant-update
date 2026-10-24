$ErrorActionPreference = 'Stop'

$envPath = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    throw "Local environment file not found: $envPath"
}

$modelInput = Read-Host 'Gemini model (press Enter for gemini-flash-lite-latest)'
$model = if ([string]::IsNullOrWhiteSpace($modelInput)) {
    'gemini-flash-lite-latest'
} else {
    $modelInput.Trim()
}
if ($model -notmatch '^gemini-[A-Za-z0-9._-]+$') {
    throw 'Gemini model name is invalid.'
}

$secureKey = Read-Host 'Gemini API key (input hidden)' -AsSecureString
$keyPointer = [IntPtr]::Zero
$apiKey = $null
try {
    $keyPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureKey)
    $apiKey = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($keyPointer)
    if ([string]::IsNullOrWhiteSpace($apiKey)) {
        throw 'A non-empty Gemini API key is required.'
    }

    $testUri = "https://generativelanguage.googleapis.com/v1beta/models/$([Uri]::EscapeDataString($model)):generateContent"
    $body = @{
        contents = @(
            @{ role = 'user'; parts = @(@{ text = 'Reply with exactly OK.' }) }
        )
        generationConfig = @{ maxOutputTokens = 8 }
    } | ConvertTo-Json -Depth 6 -Compress
    try {
        $result = Invoke-RestMethod -Uri $testUri -Method Post -Headers @{
            'x-goog-api-key' = $apiKey
        } -ContentType 'application/json' -Body $body -TimeoutSec 45
    } catch {
        $statusCode = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        if ($statusCode -eq 400 -or $statusCode -eq 401 -or $statusCode -eq 403) {
            throw "Google rejected the Gemini key or request (HTTP $statusCode). Create/copy a Gemini API key in Google AI Studio, and check that the model is available to that key."
        }
        if ($statusCode -eq 404) {
            throw "Gemini returned 404 for model '$model'. Check the model name in the Google AI Studio model list."
        }
        if ($statusCode -eq 429) {
            throw 'Gemini accepted the key, but its quota or rate limit prevented the connection test.'
        }
        if ($statusCode -ne 0) {
            throw "Gemini validation failed with HTTP $statusCode."
        }
        throw 'Could not reach the Gemini API over HTTPS.'
    }

    $responseText = (@($result.candidates) | ForEach-Object {
        @($_.content.parts) | ForEach-Object { [string]$_.text }
    }) -join ''
    if ([string]::IsNullOrWhiteSpace($responseText)) {
        throw 'Gemini responded but returned no text. Check model access and API key restrictions.'
    }

    $keys = @('GEMINI_API_KEY', 'GEMINI_MODEL', 'GEMINI_FALLBACK_ON_PROVIDER_FAILURE')
    $lines = [System.IO.File]::ReadAllLines($envPath)
    foreach ($name in $keys) {
        if (@($lines | Where-Object { $_ -match "^\s*$name=" }).Count -gt 1) {
            throw "Multiple $name settings found; refusing to modify the environment file."
        }
    }
    $values = @{
        GEMINI_API_KEY = $apiKey
        GEMINI_MODEL = $model
        GEMINI_FALLBACK_ON_PROVIDER_FAILURE = 'true'
    }
    $updatedLines = [System.Collections.Generic.List[string]]::new()
    $seen = @{}
    foreach ($line in $lines) {
        $matchedName = $null
        foreach ($name in $keys) {
            if ($line -match "^\s*$name=") {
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
    Write-Host 'Gemini connection validated; key saved only in the ignored local .env file.'
    Write-Host 'Gemini fallback is enabled for primary-provider rate limits and outages.'
    Write-Host 'Restart the UNIS Backend scheduled task to enable the fallback for the mobile app.'
} finally {
    if ($keyPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($keyPointer)
    }
    $apiKey = $null
    if ($secureKey) {
        $secureKey.Dispose()
    }
}
