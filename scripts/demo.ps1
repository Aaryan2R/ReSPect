param(
    [ValidateSet("bundled", "redis-cli")]
    [string]$Client = "bundled"
)

$ErrorActionPreference = "Stop"
$jar = (Resolve-Path -LiteralPath "target\respect.jar").Path
$commandsFile = (Resolve-Path -LiteralPath "scripts\demo-commands.txt").Path
$listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, 0)
$listener.Start()
$port = ([System.Net.IPEndPoint]$listener.LocalEndpoint).Port
$listener.Stop()
$work = Join-Path $env:TEMP ("respect-demo-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $work | Out-Null
$aof = Join-Path $work "respect.aof"
$arguments = '-jar "' + $jar + '" --port ' + $port + ' --aof-file "' + $aof + '" --fsync always'
$server = Start-Process -FilePath "java" -ArgumentList $arguments -PassThru -NoNewWindow

function Invoke-DemoClient([string[]]$command) {
    if ($Client -eq "redis-cli") {
        & redis-cli --raw -h 127.0.0.1 -p $port @command
    }
    else {
        & java -jar $jar --cli --host 127.0.0.1 --port $port @command
    }
}

try {
    if ($Client -eq "redis-cli" -and -not (Get-Command redis-cli -ErrorAction SilentlyContinue)) {
        throw "redis-cli is not installed."
    }
    $ready = $false
    for ($attempt = 0; $attempt -lt 100; $attempt++) {
        $probe = [System.Net.Sockets.TcpClient]::new()
        try {
            $probe.Connect([System.Net.IPAddress]::Loopback, $port)
            $ready = $true
            break
        }
        catch {
            Start-Sleep -Milliseconds 100
        }
        finally {
            $probe.Dispose()
        }
    }
    if (-not $ready) { throw "Timed out waiting for server startup." }

    $deadline = [DateTimeOffset]::UtcNow.ToUnixTimeMilliseconds() + 60000
    $demoCommands = @(
        Get-Content -LiteralPath $commandsFile |
            Where-Object { -not [string]::IsNullOrWhiteSpace($_) -and -not $_.TrimStart().StartsWith("#") }
        "SET absolute value"
        "PEXPIREAT absolute $deadline"
        "TTL absolute"
        "QUIT"
    )
    Write-Output "Running the v1.0 command tour with $Client on port $port."
    foreach ($line in $demoCommands) { Write-Output "> $line" }
    if ($Client -eq "bundled") {
        $inputText = $demoCommands -join [Environment]::NewLine
        $inputText | & java -jar $jar --cli --host 127.0.0.1 --port $port
        if ($LASTEXITCODE -ne 0) { throw "Bundled CLI command tour failed with exit code $LASTEXITCODE." }
    }
    else {
        foreach ($line in $demoCommands) {
            Invoke-DemoClient ($line -split "\s+")
            if ($LASTEXITCODE -ne 0) { throw "redis-cli command failed: $line" }
        }
    }

    Write-Output "> HELLO 3 (expected v1.0 unsupported-command error)"
    $previousPreference = $ErrorActionPreference
    try {
        $ErrorActionPreference = "Continue"
        Invoke-DemoClient @("HELLO", "3")
        $helloExitCode = $LASTEXITCODE
    }
    finally {
        $ErrorActionPreference = $previousPreference
    }
    if ($helloExitCode -eq 0) { throw "HELLO 3 unexpectedly succeeded." }

    Write-Output "Demo complete."
    $global:LASTEXITCODE = 0
}
finally {
    $connections = @(Get-NetTCPConnection -LocalPort $port -State Listen -ErrorAction SilentlyContinue)
    foreach ($connection in $connections) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId = $($connection.OwningProcess)"
        if ($owner -and $owner.CommandLine.Contains($jar)) {
            Stop-Process -Id $connection.OwningProcess -Force
        }
    }
    if ($server -and -not $server.HasExited) {
        Stop-Process -Id $server.Id -Force -ErrorAction SilentlyContinue
    }
    Remove-Item -LiteralPath $work -Recurse -Force
}
