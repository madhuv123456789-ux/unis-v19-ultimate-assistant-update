[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^https://[^/]+$')]
    [string]$PublicHostname,
    [string]$TunnelConfig = "$env:USERPROFILE\.cloudflared\config.yml",
    [ValidateRange(1, 65535)]
    [int]$BackendPort = 443,
    [ValidateRange(5, 300)]
    [int]$RestartDelaySeconds = 5
)

$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$backendRoot = Join-Path $PSScriptRoot 'unis-backend'
$envFile = Join-Path $backendRoot '.env'
$cloudflared = Get-Command cloudflared -ErrorAction SilentlyContinue
$node = Get-Command node -ErrorAction SilentlyContinue

if (-not $cloudflared) { throw 'cloudflared is not installed or is not on PATH.' }
if (-not $node) { throw 'Node.js is not installed or is not on PATH.' }
if (-not (Test-Path $TunnelConfig)) { throw "Cloudflare Tunnel config not found: $TunnelConfig" }
if (-not (Test-Path $envFile)) { throw "Backend environment file not found: $envFile" }
if ($PublicHostname -match 'ngrok') { throw 'The public hostname must not use ngrok. Use a Cloudflare-managed HTTPS hostname.' }
if ($PublicHostname -match '(?i)example\.com') { throw 'Replace api.example.com with a real hostname managed in your Cloudflare account.' }

$env:PORT = [string]$BackendPort
$env:BIND_HOST = '127.0.0.1'
$env:PUBLIC_BASE_URL = $PublicHostname.TrimEnd('/')
$env:CORS_ORIGINS = $env:PUBLIC_BASE_URL
$env:UNIS_PUBLIC_BACKEND_URL = $env:PUBLIC_BASE_URL
$env:UNIS_BACKEND_URL = $env:PUBLIC_BASE_URL

$nodeProcess = $null
$tunnelProcess = $null

function Stop-ChildProcesses {
    foreach ($process in @($nodeProcess, $tunnelProcess)) {
        if ($process -and -not $process.HasExited) {
            Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
        }
    }
    $script:nodeProcess = $null
    $script:tunnelProcess = $null
}

function Start-Backend {
    Write-Host "Starting UNIS backend on localhost:$BackendPort" -ForegroundColor Cyan
    return Start-Process -FilePath $node.Source -ArgumentList 'server.js' -WorkingDirectory $backendRoot -PassThru -WindowStyle Minimized
}

function Start-Tunnel {
    Write-Host "Starting Cloudflare Tunnel for $PublicHostname" -ForegroundColor Cyan
    return Start-Process -FilePath $cloudflared.Source -ArgumentList @('--config', $TunnelConfig, 'tunnel', 'run') -WorkingDirectory (Split-Path $TunnelConfig) -PassThru -WindowStyle Minimized
}

Write-Host 'UNIS Cloudflare Tunnel supervisor active.' -ForegroundColor Green
Write-Host "Public URL: $($env:PUBLIC_BASE_URL)"
Write-Host 'Press Ctrl+C to stop the backend and tunnel.'

try {
    while ($true) {
        if (-not $nodeProcess -or $nodeProcess.HasExited) {
            if ($nodeProcess) { Write-Warning "Backend exited with code $($nodeProcess.ExitCode); restarting." }
            $nodeProcess = Start-Backend
        }
        if (-not $tunnelProcess -or $tunnelProcess.HasExited) {
            if ($tunnelProcess) { Write-Warning "Cloudflare Tunnel exited with code $($tunnelProcess.ExitCode); restarting." }
            $tunnelProcess = Start-Tunnel
        }
        Start-Sleep -Seconds $RestartDelaySeconds
    }
}
finally {
    Stop-ChildProcesses
    Write-Host 'UNIS Cloudflare Tunnel supervisor stopped.'
}
