$ErrorActionPreference = "Stop"

$identity = [Security.Principal.WindowsIdentity]::GetCurrent()
$principal = [Security.Principal.WindowsPrincipal]::new($identity)
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw "Run this script in an elevated PowerShell window to add the private-network firewall rule."
}

function Test-PrivateIpv4([string]$Address) {
    $parts = $Address -split '\.'
    if ($parts.Count -ne 4) { return $false }
    foreach ($part in $parts) {
        $octet = 0
        if (-not [int]::TryParse($part, [ref]$octet) -or $octet -lt 0 -or $octet -gt 255) {
            return $false
        }
    }
    $first = [int]$parts[0]
    $second = [int]$parts[1]
    return $first -eq 10 -or
        ($first -eq 172 -and $second -ge 16 -and $second -le 31) -or
        ($first -eq 192 -and $second -eq 168)
}

$wifiAddress = Get-NetIPAddress -AddressFamily IPv4 |
    Where-Object { $_.InterfaceAlias -like "Wi-Fi*" -and (Test-PrivateIpv4 $_.IPAddress) } |
    Select-Object -First 1
if ($null -eq $wifiAddress) {
    throw "No private IPv4 address was found on a Wi-Fi adapter."
}

$profile = Get-NetConnectionProfile |
    Where-Object { $_.InterfaceIndex -eq $wifiAddress.InterfaceIndex } |
    Select-Object -First 1
if ($null -eq $profile -or $profile.NetworkCategory -ne "Private") {
    throw "For safety, mark this trusted Wi-Fi network as Private in Windows Settings, then rerun the script. Public networks are not opened."
}

$envPath = Join-Path $PSScriptRoot ".env"
if (-not (Test-Path -LiteralPath $envPath -PathType Leaf)) {
    throw "Create unis-backend\.env from .env.example and configure the existing backend credentials first."
}

$lines = [System.Collections.Generic.List[string]]::new()
$lines.AddRange([string[]][System.IO.File]::ReadAllLines($envPath))
$voipEnabled = $false
$backendTokenConfigured = $false
foreach ($line in $lines) {
    if ($line -match '^\s*VOIP_ENABLED\s*=\s*true\s*$') {
        $voipEnabled = $true
    }
    if ($line -match '^\s*BACKEND_TOKEN\s*=\s*(.+?)\s*$') {
        $value = $Matches[1].Trim('"', "'")
        $backendTokenConfigured = $value.Length -ge 32 -and $value -notmatch '^(PUT_|REPLACE_)'
    }
}
if (-not $voipEnabled) {
    throw "Set VOIP_ENABLED=true in .env before enabling local calls."
}
if (-not $backendTokenConfigured) {
    throw "Set a real BACKEND_TOKEN of at least 32 characters in .env before enabling local calls."
}

$updates = [ordered]@{
    LOCAL_CALLS_ENABLED = "true"
    LOCAL_CALLS_HOST = $wifiAddress.IPAddress
    LOCAL_CALLS_PORT = "8080"
}
foreach ($key in $updates.Keys) {
    $found = $false
    for ($index = 0; $index -lt $lines.Count; $index++) {
        if ($lines[$index] -match "^\s*$key\s*=") {
            $lines[$index] = "$key=$($updates[$key])"
            $found = $true
        }
    }
    if (-not $found) {
        $lines.Add("$key=$($updates[$key])")
    }
}

$ruleName = "UNIS local Wi-Fi calls"
$existingRule = Get-NetFirewallRule -DisplayName $ruleName -ErrorAction SilentlyContinue
if ($null -ne $existingRule) {
    $existingRule | Remove-NetFirewallRule
}
New-NetFirewallRule `
    -DisplayName $ruleName `
    -Direction Inbound `
    -Action Allow `
    -Protocol TCP `
    -LocalAddress $wifiAddress.IPAddress `
    -LocalPort 8080 `
    -RemoteAddress LocalSubnet `
    -Profile Private | Out-Null

[System.IO.File]::WriteAllLines(
    $envPath,
    $lines,
    [System.Text.UTF8Encoding]::new($false)
)

Write-Output "Local UNIS call signaling is configured for http://$($wifiAddress.IPAddress):8080."
Write-Output "Restart the existing UNIS backend process; leave its Cloudflare Tunnel and port 443 settings unchanged."
Write-Output "On both phones, select this URL in Local AI Call Handling and test it before enabling calling."
