[Console]::OutputEncoding = [Text.Encoding]::UTF8
$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'

function Encode-Utf8([string]$value) {
    [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($value))
}

$scheduler = New-Object -ComObject 'Schedule.Service'
$scheduler.Connect()
$root = $scheduler.GetFolder('\')
$name = $env:TRANSLATIONS_TASK_NAME
$marker = 'TranslationsDesktopBackup:'
$task = $null
try {
    $task = $root.GetTask($name)
} catch {
    if ($_.Exception.HResult -ne -2147024894) { throw }
}
if ($task -and !$task.Definition.RegistrationInfo.Description.StartsWith($marker)) {
    throw 'Task name is already in use.'
}

switch ($env:TRANSLATIONS_TASK_OPERATION) {
    'status' {
        if (!$task) { exit 0 }
        $definition = $task.Definition
        $nextRun = $task.NextRunTime
        $lastRun = $task.LastRunTime
        $state = switch ($task.State) {
            1 { 'Выключено' }
            2 { 'Ожидает запуска' }
            3 { 'Включено' }
            4 { 'Выполняется' }
            default { 'Состояние неизвестно' }
        }
        $result = if ($task.State -eq 4) { 'Выполняется' }
                  elseif ($lastRun.Year -le 2000 -or $task.LastTaskResult -eq 267011) { 'Ещё не запускалось' }
                  elseif ($task.LastTaskResult -eq 0) { 'Копия создана' }
                  else { 'Копию создать не удалось' }
        $next = if ($nextRun.Year -gt 2000) { $nextRun.ToString('dd.MM.yyyy HH:mm') } else { 'Не запланирован' }
        $definition.RegistrationInfo.Description.Substring($marker.Length)
        Encode-Utf8 $state
        Encode-Utf8 $next
        Encode-Utf8 $result
    }
    { $_ -eq 'create' -or $_ -eq 'update' } {
        if ($_ -eq 'create' -and $task) { throw 'Task already exists.' }
        if ($_ -eq 'update' -and !$task) { throw 'Task was removed.' }
        if ($task -and $task.State -eq 4) { throw 'Task is running.' }

        Add-Type -AssemblyName System.Security
        $credential = [Text.Encoding]::UTF8.GetBytes($env:TRANSLATIONS_TASK_PASSWORD)
        try {
            $encrypted = [Convert]::ToBase64String([Security.Cryptography.ProtectedData]::Protect(
                $credential, $null, [Security.Cryptography.DataProtectionScope]::CurrentUser))
        }
        finally {
            Remove-Item Env:TRANSLATIONS_TASK_PASSWORD
            [Array]::Clear($credential, 0, $credential.Length)
        }

        $configuration = @{
            host = $env:TRANSLATIONS_TASK_HOST
            port = [int]$env:TRANSLATIONS_TASK_PORT
            database = $env:TRANSLATIONS_TASK_DATABASE
            username = $env:TRANSLATIONS_TASK_USERNAME
            directory = $env:TRANSLATIONS_TASK_DIRECTORY
            pgDump = $env:TRANSLATIONS_TASK_PG_DUMP
            password = $encrypted
        } | ConvertTo-Json -Compress
        $script = [Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($env:TRANSLATIONS_TASK_BACKUP_SCRIPT))
        $script = $script.Replace('__CONFIG__', (Encode-Utf8 $configuration))
        $encoded = [Convert]::ToBase64String([Text.Encoding]::Unicode.GetBytes($script))
        $arguments = '-NoProfile -NonInteractive -WindowStyle Hidden -EncodedCommand ' + $encoded

        $user = [Security.Principal.WindowsIdentity]::GetCurrent().User.Value
        $shell = [Security.SecurityElement]::Escape((Join-Path $PSHOME 'powershell.exe'))
        $description = $marker + $env:TRANSLATIONS_TASK_DESCRIPTION
        $start = (Get-Date -Format 'yyyy-MM-dd') + 'T' + $env:TRANSLATIONS_TASK_TIME + ':00'
        $calendar = $env:TRANSLATIONS_TASK_CALENDAR
        $xml = @"
<Task version="1.2" xmlns="http://schemas.microsoft.com/windows/2004/02/mit/task">
  <RegistrationInfo><Description>$description</Description></RegistrationInfo>
  <Triggers><CalendarTrigger><StartBoundary>$start</StartBoundary><Enabled>true</Enabled>$calendar</CalendarTrigger></Triggers>
  <Principals><Principal id="BackupUser"><UserId>$user</UserId><LogonType>InteractiveToken</LogonType><RunLevel>LeastPrivilege</RunLevel></Principal></Principals>
  <Settings><MultipleInstancesPolicy>IgnoreNew</MultipleInstancesPolicy><DisallowStartIfOnBatteries>false</DisallowStartIfOnBatteries><StopIfGoingOnBatteries>false</StopIfGoingOnBatteries><StartWhenAvailable>true</StartWhenAvailable><ExecutionTimeLimit>PT1H</ExecutionTimeLimit></Settings>
  <Actions Context="BackupUser"><Exec><Command>$shell</Command><Arguments>$arguments</Arguments></Exec></Actions>
</Task>
"@
        $flags = if ($_ -eq 'create') { 2 } else { 4 }
        $null = $root.RegisterTask($name, $xml, $flags, $user, $null, 3, $null)
    }
    'delete' {
        if ($task) {
            if ($task.State -eq 4) { throw 'Task is running.' }
            $root.DeleteTask($name, 0)
        }
    }
    'start' {
        if (!$task) { throw 'Task does not exist.' }
        $null = $task.Run($null)
    }
    default { throw 'Unknown operation.' }
}
exit 0
