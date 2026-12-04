[CmdletBinding()]
param(
    [string]$Test,
    [switch]$UseConfiguredDatabase
)

$ErrorActionPreference = 'Stop'
$previousPassword = [Environment]::GetEnvironmentVariable('DB_PASSWORD', 'Process')
$previousUrl = [Environment]::GetEnvironmentVariable('DB_URL', 'Process')
$previousUsername = [Environment]::GetEnvironmentVariable('DB_USERNAME', 'Process')
$previousMysqlPassword = [Environment]::GetEnvironmentVariable('MYSQL_PWD', 'Process')
$mysqlServer = $null
$mysqlReady = $false
$securePassword = $null
$testExitCode = 1

Push-Location $PSScriptRoot
try {
    if (-not $UseConfiguredDatabase -and -not $Test) {
        $serverCommand = Get-Command mysqld.exe -ErrorAction SilentlyContinue
        $serverPath = if ($serverCommand) { $serverCommand.Source } else {
            Get-ChildItem "$env:ProgramFiles\MySQL\MySQL Server *\bin\mysqld.exe" -ErrorAction SilentlyContinue |
                Sort-Object FullName -Descending | Select-Object -First 1 -ExpandProperty FullName
        }
        if (-not $serverPath) {
            throw 'MySQL Server not found. Install MySQL Server or use -UseConfiguredDatabase with DB_URL, DB_USERNAME and DB_PASSWORD.'
        }
        $mysqlBin = Split-Path $serverPath
        $mysqlClient = Join-Path $mysqlBin 'mysql.exe'
        $mysqlAdmin = Join-Path $mysqlBin 'mysqladmin.exe'
        $verifyDir = Join-Path ([IO.Path]::GetTempPath()) ('warehouse-mysql-test-' + [guid]::NewGuid().ToString('N'))
        New-Item -ItemType Directory -Path $verifyDir | Out-Null
        $verifyData = Join-Path $verifyDir 'data'

        # Import schema only into a new server on a separate loopback port.
        $listener = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback, 0)
        $listener.Start()
        $verifyPort = $listener.LocalEndpoint.Port
        $listener.Stop()

        & $serverPath --no-defaults --initialize-insecure "--datadir=$verifyData" "--log-error=$verifyDir\initialize.log"
        if ($LASTEXITCODE -ne 0) { throw "MySQL initialization failed. See $verifyDir\initialize.log" }
        $serverArgs = @('--no-defaults', ('--datadir="' + $verifyData + '"'), "--port=$verifyPort",
            '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-log-bin',
            ('--log-error="' + $verifyDir + '\server.log"'))
        $mysqlServer = Start-Process -FilePath $serverPath -ArgumentList $serverArgs -WindowStyle Hidden -PassThru
        $clientArgs = @('--no-defaults', '--protocol=TCP', '--host=127.0.0.1', "--port=$verifyPort", '--user=root')
        for ($attempt = 0; $attempt -lt 60; $attempt++) {
            $mysqlServer.Refresh()
            if ($mysqlServer.HasExited) { throw "Temporary MySQL exited. See $verifyDir\server.log" }
            $ping = Start-Process -FilePath $mysqlAdmin -ArgumentList ($clientArgs + @('ping', '--silent')) `
                -WindowStyle Hidden -Wait -PassThru -RedirectStandardOutput "$verifyDir\ping.out" -RedirectStandardError "$verifyDir\ping.err"
            if ($ping.ExitCode -eq 0) { $mysqlReady = $true; break }
            Start-Sleep -Seconds 1
        }
        if (-not $mysqlReady) { throw "Temporary MySQL did not start. See $verifyDir\server.log" }

        # Match the application's configured non-empty password setting without
        # ever reusing a credential from the user's local MySQL instance.
        $verificationPassword = [guid]::NewGuid().ToString('N')
        "ALTER USER 'root'@'localhost' IDENTIFIED BY '$verificationPassword';" |
            & $mysqlClient @clientArgs
        if ($LASTEXITCODE -ne 0) { throw 'Could not configure the isolated MySQL account.' }
        $env:MYSQL_PWD = $verificationPassword
        $env:DB_PASSWORD = $verificationPassword

        $schemaPath = (Join-Path (Split-Path $PSScriptRoot) 'docs\warehouse_db.sql').Replace('\', '/')
        # Batch input stops on SQL errors; preserve Vietnamese text in Windows PowerShell.
        $previousOutputEncoding = $OutputEncoding
        try {
            $OutputEncoding = [Text.UTF8Encoding]::new($false)
            (Get-Content -LiteralPath $schemaPath -Raw -Encoding UTF8) -replace '\bwarehouse_db\b', 'warehouse_db_test' |
                & $mysqlClient @clientArgs --default-character-set=utf8mb4
        } finally {
            $OutputEncoding = $previousOutputEncoding
        }
        if ($LASTEXITCODE -ne 0) { throw 'Schema import into temporary MySQL failed.' }
        $env:DB_URL = "jdbc:mysql://127.0.0.1:$verifyPort/warehouse_db_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&characterEncoding=UTF-8"
        $env:DB_USERNAME = 'root'
        Write-Host "Testing with isolated MySQL on port $verifyPort. Diagnostics: $verifyDir"
    } elseif ($UseConfiguredDatabase -and [string]::IsNullOrEmpty($previousPassword)) {
        $databaseUser = if ($env:DB_USERNAME) { $env:DB_USERNAME } else { 'root' }
        $securePassword = Read-Host "MySQL password for $databaseUser (local tests)" -AsSecureString
        $credential = [System.Management.Automation.PSCredential]::new($databaseUser, $securePassword)
        $env:DB_PASSWORD = $credential.GetNetworkCredential().Password
        $credential = $null
    }

    $mavenArgs = @('-B', '-ntp')
    if ($Test) {
        $mavenArgs += @("-Dtest=$Test", 'test')
    } else {
        if ($env:DB_URL -notmatch '^jdbc:mysql://[^/]+/warehouse_db_test(?:\?|$)') {
            throw 'Full integration tests require DB_URL pointing to warehouse_db_test. Use the default temporary database or configure a dedicated test database.'
        }
        if (-not $env:DB_USERNAME) { $env:DB_USERNAME = 'root' }
        $mavenArgs += @('-Pmysql-integration', 'clean', 'verify')
    }

    & .\mvnw.cmd @mavenArgs
    $testExitCode = $LASTEXITCODE
} finally {
    if ($null -ne $mysqlServer) {
        $mysqlServer.Refresh()
        if (-not $mysqlServer.HasExited) {
            if ($mysqlReady) {
                & $mysqlAdmin @clientArgs shutdown
                if ($LASTEXITCODE -ne 0) { Stop-Process -Id $mysqlServer.Id -ErrorAction SilentlyContinue }
            } else {
                Stop-Process -Id $mysqlServer.Id -ErrorAction SilentlyContinue
            }
        }
    }
    [Environment]::SetEnvironmentVariable('DB_PASSWORD', $previousPassword, 'Process')
    [Environment]::SetEnvironmentVariable('DB_URL', $previousUrl, 'Process')
    [Environment]::SetEnvironmentVariable('DB_USERNAME', $previousUsername, 'Process')
    [Environment]::SetEnvironmentVariable('MYSQL_PWD', $previousMysqlPassword, 'Process')
    if ($null -ne $securePassword) {
        $securePassword.Dispose()
    }
    Pop-Location
}

exit $testExitCode
