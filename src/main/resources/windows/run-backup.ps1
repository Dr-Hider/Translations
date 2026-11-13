$ErrorActionPreference = 'Stop'
$config = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('__CONFIG__')) | ConvertFrom-Json
$partial = $null
try {
    Add-Type -AssemblyName System.Security
    $secret = [Security.Cryptography.ProtectedData]::Unprotect([Convert]::FromBase64String($config.password),
        $null, [Security.Cryptography.DataProtectionScope]::CurrentUser)
    try {
        $env:PGPASSWORD = [Text.Encoding]::UTF8.GetString($secret)
        $env:PGCONNECT_TIMEOUT = '10'
        $suffix = (Get-Date -Format 'yyyyMMdd_HHmmss') + '_' + [guid]::NewGuid().ToString('N').Substring(0,8)
        $archive = Join-Path $config.directory ('translations_' + $suffix + '.dump')
        $partial = $archive + '.partial'
        $dump = $config.pgDump
        $options = @('-h', $config.host, '-p', $config.port, '-U', $config.username, '-d', $config.database, '-w',
            '--format=custom', '--no-publications', '--no-subscriptions',
            '--exclude-table-data=replication_management.replicas', '--file', $partial)
        & $dump @options
        if ($LASTEXITCODE -ne 0) { throw 'Backup failed.' }
        [IO.File]::Move($partial, $archive)
    } finally {
        Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
        [Array]::Clear($secret, 0, $secret.Length)
    }
} catch {
    if ($partial -and [IO.File]::Exists($partial)) {
        [IO.File]::Delete($partial)
    }
    exit 1
}
exit 0
