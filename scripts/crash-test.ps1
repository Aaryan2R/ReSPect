param(
    [string]$JarPath = "target\respect.jar"
)

$ErrorActionPreference = "Stop"
$jar = (Resolve-Path -LiteralPath $JarPath).Path
$probeInfo = [System.Diagnostics.ProcessStartInfo]::new()
$probeInfo.FileName = (Get-Command java.exe -ErrorAction Stop).Source
$probeInfo.Arguments = "-XshowSettings:properties -version"
$probeInfo.UseShellExecute = $false
$probeInfo.RedirectStandardOutput = $true
$probeInfo.RedirectStandardError = $true
$probe = [System.Diagnostics.Process]::new()
$probe.StartInfo = $probeInfo
[void]$probe.Start()
$probeOutput = $probe.StandardError.ReadToEnd() + $probe.StandardOutput.ReadToEnd()
$probe.WaitForExit()
$probe.Dispose()
$javaHomeProperty = $probeOutput -split "`r?`n" |
    Where-Object { $_ -match '^\s*java\.home\s*=' } | Select-Object -First 1
if (-not $javaHomeProperty) { throw "Could not resolve the JDK home from java." }
$javaHome = ($javaHomeProperty -split "=", 2)[1].Trim()
$java = Join-Path $javaHome "bin\java.exe"
if (-not (Test-Path -LiteralPath $java)) { throw "JDK executable not found: $java" }
$work = Join-Path $env:TEMP ("respect-crash-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $work | Out-Null
$aof = Join-Path $work "respect.aof"
$server = $null
$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$listener.Start()
$port = ([System.Net.IPEndPoint]$listener.LocalEndpoint).Port
$listener.Stop()

function Read-RespLine([System.IO.Stream]$stream) {
    $bytes = [System.Collections.Generic.List[byte]]::new()
    while ($true) {
        $value = $stream.ReadByte()
        if ($value -lt 0) { throw "Server closed before completing the reply." }
        if ($value -eq 10) { break }
        if ($value -ne 13) { $bytes.Add([byte]$value) }
    }
    return [System.Text.Encoding]::UTF8.GetString($bytes.ToArray())
}

function Send-Inline([int]$targetPort, [string]$command) {
    $client = [System.Net.Sockets.TcpClient]::new()
    try {
        $client.Connect([System.Net.IPAddress]::Loopback, $targetPort)
        $stream = $client.GetStream()
        $request = [System.Text.Encoding]::ASCII.GetBytes($command + "`r`n")
        $stream.Write($request, 0, $request.Length)
        $stream.Flush()
        $header = Read-RespLine $stream
        if ($header.StartsWith("$")) {
            $length = [int]$header.Substring(1)
            if ($length -lt 0) { return $null }
            $payload = [byte[]]::new($length)
            $offset = 0
            while ($offset -lt $length) {
                $read = $stream.Read($payload, $offset, $length - $offset)
                if ($read -le 0) { throw "Server closed during a bulk reply." }
                $offset += $read
            }
            return [System.Text.Encoding]::UTF8.GetString($payload)
        }
        return $header
    }
    finally {
        $client.Dispose()
    }
}

function Start-RespectServer {
    $arguments = '-jar "' + $jar + '" --port ' + $port + ' --aof-file "' + $aof + '" --fsync always'
    $process = Start-Process -FilePath $java -ArgumentList $arguments -PassThru -NoNewWindow
    for ($attempt = 0; $attempt -lt 100; $attempt++) {
        if ($process.HasExited) { throw "Server exited during startup." }
        try {
            if ((Send-Inline $port "PING") -eq "+PONG") { return $process }
        }
        catch {
            Start-Sleep -Milliseconds 100
        }
    }
    throw "Timed out waiting for server startup."
}

function Stop-RespectServer($process) {
    if ($null -ne $process) {
        $listener = Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue |
            Select-Object -First 1
        $processId = if ($null -ne $listener) { $listener.OwningProcess } else { $process.Id }
        if ($null -ne $listener) {
            $owner = Get-CimInstance Win32_Process -Filter "ProcessId = $processId"
            if ($null -eq $owner -or -not $owner.CommandLine.Contains($jar)) {
                throw "Refusing to stop unexpected process $processId on port $port."
            }
        }
        Stop-Process -Id $processId -Force -ErrorAction SilentlyContinue
        if ($process.Id -ne $processId) {
            Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
        }
        for ($attempt = 0; $attempt -lt 50; $attempt++) {
            if (-not (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)) { break }
            Start-Sleep -Milliseconds 100
        }
        if (Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue) {
            throw "Could not stop test server process $processId."
        }
        $process.Dispose()
    }
}

try {
    $server = Start-RespectServer
    if ((Send-Inline $port "SET durable acknowledged") -ne "+OK") {
        throw "Could not write the crash-test value."
    }
    Stop-RespectServer $server
    $server = $null

    $server = Start-RespectServer
    if ((Send-Inline $port "GET durable") -ne "acknowledged") {
        throw "AOF replay did not restore the value after a forced process crash."
    }
    Write-Output "PASS: AOF recovery restored the value after a forced process crash."
}
finally {
    try {
        Stop-RespectServer $server
    }
    finally {
        Remove-Item -LiteralPath $work -Recurse -Force
    }
}
