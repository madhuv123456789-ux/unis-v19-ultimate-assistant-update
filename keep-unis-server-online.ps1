[CmdletBinding()]
param(
    [ValidateRange(15, 300)]
    [int]$IntervalSeconds = 30
)

$ErrorActionPreference = 'Stop'
$projectRoot = $PSScriptRoot
$backendRoot = Join-Path $projectRoot 'unis-backend'
$config = @{}

foreach ($envPath in @((Join-Path $projectRoot '.env'), (Join-Path $backendRoot '.env'))) {
    if (-not (Test-Path $envPath)) { continue }
    foreach ($line in Get-Content $envPath) {
        $text = $line.Trim()
        if (-not $text -or $text.StartsWith('#')) { continue }
        $separator = $text.IndexOf('=')
        if ($separator -lt 1) { continue }
        $key = $text.Substring(0, $separator).Trim()
        $value = $text.Substring($separator + 1).Trim()
        if ($value.Length -ge 2 -and (($value.StartsWith('"') -and $value.EndsWith('"')) -or ($value.StartsWith("'") -and $value.EndsWith("'")))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
        $config[$key] = $value
    }
}

$backendUrl = $config['UNIS_BACKEND_URL']
if (-not $backendUrl) { $backendUrl = $config['PUBLIC_BASE_URL'] }
if (-not $backendUrl -or -not $backendUrl.StartsWith('https://')) {
    throw 'A valid HTTPS backend URL is missing from the project .env files.'
}
$port = 443
if ($config['PORT']) { $port = [int]$config['PORT'] }
$publicHealthUrl = $backendUrl.TrimEnd('/') + '/health'
$localHealthUrl = "https://localhost:$port/health"
$curl = Get-Command curl.exe -ErrorAction Stop

if (-not ('UnisPowerState' -as [type])) {
    Add-Type -TypeDefinition @'
using System.Runtime.InteropServices;
public static class UnisPowerState {
    [DllImport("kernel32.dll", SetLastError = true)]
    public static extern uint SetThreadExecutionState(uint executionState);
}
'@
}

$continuous = [Convert]::ToUInt32('2147483648')
$keepSystemAwake = [Convert]::ToUInt32('2147483649')
$waitHandle = [System.Threading.ManualResetEvent]::new($false)
$nextReport = [datetime]::MinValue

function Get-HealthStatus([string]$url) {
    $result = & $curl.Source --insecure --silent --show-error --max-time 8 --output NUL --write-out '%{http_code}' $url 2>$null
    if ($LASTEXITCODE -ne 0) { return 'unreachable' }
    $status = [string]$result
    if ($status -eq '200') { return 'healthy (200)' }
    return "HTTP $status"
}

Write-Host 'UNIS availability monitor active. Automatic system sleep is inhibited while this window stays open.'
Write-Host 'Press Ctrl+C to stop monitoring and release the sleep request.'

try {
    while ($true) {
        $powerResult = [UnisPowerState]::SetThreadExecutionState($keepSystemAwake)
        if ($powerResult -eq 0) { throw 'Windows could not register the keep-awake request.' }

        $localStatus = Get-HealthStatus $localHealthUrl
        $publicStatus = Get-HealthStatus $publicHealthUrl
        $now = Get-Date
        if ($now -ge $nextReport -or $localStatus -ne 'healthy (200)' -or $publicStatus -ne 'healthy (200)') {
            Write-Host ('{0}  local={1}  public={2}' -f $now.ToString('yyyy-MM-dd HH:mm:ss'), $localStatus, $publicStatus)
            $nextReport = $now.AddMinutes(5)
        }

        $waitHandle.WaitOne($IntervalSeconds * 1000) | Out-Null
    }
}
finally {
    [UnisPowerState]::SetThreadExecutionState($continuous) | Out-Null
    $waitHandle.Dispose()
    Write-Host 'UNIS availability monitor stopped; Windows sleep behavior is restored.'
}
