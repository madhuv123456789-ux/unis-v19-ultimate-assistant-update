$ErrorActionPreference = 'Stop'

$envPath = Join-Path $PSScriptRoot '.env'
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    throw "Local environment file not found: $envPath"
}

$accountId = (Read-Host 'Cloudflare account ID').Trim()
if ($accountId -notmatch '^[a-fA-F0-9]{32}$') {
    throw 'Cloudflare account ID must be a 32-character hexadecimal ID.'
}

$modelInput = Read-Host 'Workers AI model ID (press Enter for @cf/meta/llama-3.3-70b-instruct-fp8-fast)'
$model = if ([string]::IsNullOrWhiteSpace($modelInput)) {
    '@cf/meta/llama-3.3-70b-instruct-fp8-fast'
} else {
    $modelInput.Trim()
}
if ($model -notmatch '^@[\w.-]+/[\w./-]+$' -or $model.Contains('..')) {
    throw 'Workers AI model ID is invalid.'
}

$secureToken = Read-Host 'Cloudflare Workers AI API token (input hidden)' -AsSecureString
$tokenPointer = [IntPtr]::Zero
$apiToken = $null
try {
    $tokenPointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secureToken)
    $apiToken = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($tokenPointer)
    if ([string]::IsNullOrWhiteSpace($apiToken)) {
        throw 'A non-empty Cloudflare API token is required.'
    }

    $verifyUri = "https://api.cloudflare.com/client/v4/accounts/$accountId/tokens/verify"
    try {
        $verification = Invoke-RestMethod -Uri $verifyUri -Method Get -Headers @{
            Authorization = "Bearer $apiToken"
        } -TimeoutSec 20
    } catch {
        $statusCode = if ($_.Exception.Response) { [int]$_.Exception.Response.StatusCode } else { 0 }
        if ($statusCode -eq 401) {
            throw 'Cloudflare rejected the token (HTTP 401). Create a fresh account API token with Workers AI - Read and Workers AI - Edit permissions, then paste its value at the hidden prompt.'
        }
        if ($statusCode -eq 403) {
            throw 'Cloudflare denied token verification (HTTP 403). Check the account API token and its permissions.'
        }
        if ($statusCode -ne 0) {
            throw "Cloudflare token verification failed with HTTP $statusCode."
        }
        throw 'Could not verify the Cloudflare API token over HTTPS.'
    }
    if ($verification.success -ne $true -or $verification.result.status -ne 'active') {
        throw 'Cloudflare did not confirm that the API token is active.'
    }

    $keys = @('CLOUDFLARE_AI_ACCOUNT_ID', 'CLOUDFLARE_AI_API_TOKEN', 'CLOUDFLARE_AI_MODEL')
    $lines = [System.IO.File]::ReadAllLines($envPath)
    foreach ($name in $keys) {
        if (@($lines | Where-Object { $_ -match "^$name=" }).Count -gt 1) {
            throw "Multiple $name settings found; refusing to modify the environment file."
        }
    }
    $values = @{
        CLOUDFLARE_AI_ACCOUNT_ID = $accountId.ToLowerInvariant()
        CLOUDFLARE_AI_API_TOKEN = $apiToken
        CLOUDFLARE_AI_MODEL = $model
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
    Write-Host 'Cloudflare confirmed the replacement API token is active; settings saved only to the ignored local .env file.'
    Write-Host 'The token is verified, but account/model permissions and AI quota are checked separately when the app sends its next AI request.'

    $backendTask = Get-ScheduledTask -TaskName 'UNIS Backend' -ErrorAction SilentlyContinue
    if ($backendTask) {
        if ($backendTask.State -eq 'Running') {
            Stop-ScheduledTask -TaskName 'UNIS Backend'
            $stopDeadline = (Get-Date).AddSeconds(20)
            do {
                Start-Sleep -Milliseconds 250
                $backendTask = Get-ScheduledTask -TaskName 'UNIS Backend'
            } while ($backendTask.State -eq 'Running' -and (Get-Date) -lt $stopDeadline)
            if ($backendTask.State -eq 'Running') {
                throw 'New token was saved, but the backend task did not stop. Restart the UNIS Backend task manually.'
            }
        }
        Start-ScheduledTask -TaskName 'UNIS Backend'
        $startDeadline = (Get-Date).AddSeconds(20)
        do {
            Start-Sleep -Milliseconds 250
            $backendTask = Get-ScheduledTask -TaskName 'UNIS Backend'
        } while ($backendTask.State -ne 'Running' -and (Get-Date) -lt $startDeadline)
        if ($backendTask.State -ne 'Running') {
            throw 'New token was saved, but the backend task did not start. Check Task Scheduler and start UNIS Backend manually.'
        }
        Write-Host 'UNIS Backend restarted with the replacement token.'
    } else {
        Write-Warning 'Replacement token was saved, but the UNIS Backend scheduled task was not found. Restart the backend manually.'
    }
} finally {
    if ($tokenPointer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($tokenPointer)
    }
    $apiToken = $null
    if ($secureToken) {
        $secureToken.Dispose()
    }
}
