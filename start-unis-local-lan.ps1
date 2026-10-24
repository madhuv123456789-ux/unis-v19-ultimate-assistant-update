param(
    [string]$BindAddress = ''
)

$ErrorActionPreference = 'Stop'

function Test-PrivateIPv4([string]$Address) {
    $parsed = $null
    if (-not [System.Net.IPAddress]::TryParse($Address, [ref]$parsed) -or
        $parsed.AddressFamily -ne [System.Net.Sockets.AddressFamily]::InterNetwork) {
        return $false
    }

    $octets = $Address.Split('.') | ForEach-Object { [int]$_ }
    return $octets[0] -eq 10 -or
        ($octets[0] -eq 172 -and $octets[1] -ge 16 -and $octets[1] -le 31) -or
        ($octets[0] -eq 192 -and $octets[1] -eq 168)
}

if (-not $BindAddress) {
    $BindAddress = Get-NetIPAddress -AddressFamily IPv4 -AddressState Preferred |
        Where-Object { $_.InterfaceAlias -match 'Wi-?Fi' -and (Test-PrivateIPv4 $_.IPAddress) } |
        Select-Object -First 1 -ExpandProperty IPAddress
}

if (-not (Test-PrivateIPv4 $BindAddress)) {
    throw 'Use -BindAddress with the PC private Wi-Fi IPv4 address, for example 192.168.1.20.'
}

try {
    $models = Invoke-RestMethod -Uri 'http://127.0.0.1:1234/v1/models' -TimeoutSec 3
} catch {
    throw 'Start the LM Studio local server on 127.0.0.1:1234 and load a model before starting this backend.'
}

if (-not $models.data -or $models.data.Count -lt 1) {
    throw 'Load a model in LM Studio before starting the UNIS backend.'
}

$env:PORT = '8080'
$env:BIND_HOST = $BindAddress
$env:LOCAL_LAN_HTTP = 'true'
$env:LOCAL_AI_PROVIDER = 'lmstudio'
$env:LMSTUDIO_ENABLED = 'true'
$env:LMSTUDIO_BASE_URL = 'http://127.0.0.1:1234/v1'
$env:LMSTUDIO_MODEL = ''

Write-Host "UNIS local AI backend: http://${BindAddress}:8080"
Write-Host 'Keep the phone and PC on the same trusted Wi-Fi. Press Ctrl+C to stop.'

Push-Location (Join-Path $PSScriptRoot 'unis-backend')
try {
    npm.cmd start
} finally {
    Pop-Location
}