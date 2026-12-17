param([string]$Work, [string]$Task, [string]$ProductVersion)

$ErrorActionPreference = 'Stop'
$install = Join-Path $env:ProgramFiles PicTsumu
$reports = Join-Path $Work reports
$registry = 'HKLM:\SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall'

function Get-Product {
    Get-ItemProperty "$registry\*" | Where-Object DisplayName -eq PicTsumu
}

function Invoke-Installer($verb, $target, $phase) {
    $process = Start-Process "$env:SystemRoot\System32\msiexec.exe" -PassThru -WindowStyle Hidden `
        -ArgumentList "$verb `"$target`" /qn /norestart /L*v `"$reports\$phase.log`""
    try {
        Write-Host "$phase pid=$($process.Id) started=$($process.StartTime)"
        if (!$process.WaitForExit(120000)) { throw "Windows Installer timed out during $phase." }
        if ($process.ExitCode -ne 0) { throw "Windows Installer returned $($process.ExitCode) during $phase." }
    } finally {
        $process.Dispose()
    }
}

if ((Get-Product) -or (Test-Path -LiteralPath $install)) { throw 'Checkpoint already has PicTsumu installed.' }
$loginDeadline = [datetime]::UtcNow.AddSeconds(45)
do {
    $user = (Get-CimInstance Win32_ComputerSystem).UserName
    if ($user) { break }
    Start-Sleep -Seconds 1
} while ([datetime]::UtcNow -lt $loginDeadline)
if (!$user) { throw 'The test checkpoint must provide an unlocked local desktop session.' }
$acl = Get-Acl -LiteralPath $Work
$acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new(
    $user, 'Modify', 'ContainerInherit,ObjectInherit', 'None', 'Allow'))
Set-Acl -LiteralPath $Work -AclObject $acl

Invoke-Installer '/i' "$Work\package.msi" install
$product = @(Get-Product)
if ($product.Count -ne 1 -or $product[0].DisplayVersion -ne $ProductVersion -or
    $product[0].PSChildName -notmatch '^\{[0-9A-Fa-f-]{36}\}$' -or
    !(Test-Path -LiteralPath "$install\PicTsumu.exe" -PathType Leaf) -or
    !(Test-Path -LiteralPath "$install\picTsumuCli.exe" -PathType Leaf)) {
    throw "Expected one machine-wide PicTsumu $ProductVersion registration and both launchers."
}
if ((Test-Path "$install\runtime") -or (Get-ChildItem $install -Recurse -Filter jvm.dll) -or
    !(Test-Path "$install\Launch4j.txt") -or !(Test-Path "$install\cli\picTsumuCli.jar")) {
    throw 'Expected an external JVM, the Launch4j notice and a separate CLI JAR.'
}
try {
    $action = New-ScheduledTaskAction -Execute "$PSHOME\powershell.exe" `
        -Argument "-NoProfile -STA -NonInteractive -WindowStyle Hidden -ExecutionPolicy Bypass -File `"$Work\exercise-app.ps1`""
    $principal = New-ScheduledTaskPrincipal -UserId $user -LogonType Interactive -RunLevel Limited
    $settings = New-ScheduledTaskSettingsSet -ExecutionTimeLimit ([timespan]::FromMinutes(5))
    Register-ScheduledTask -TaskName $Task -Action $action -Principal $principal -Settings $settings | Out-Null
    Start-ScheduledTask -TaskName $Task
    $deadline = [datetime]::UtcNow.AddMinutes(5)
    while (!(Test-Path -LiteralPath "$reports\ui-result.txt")) {
        if ([datetime]::UtcNow -ge $deadline) { throw 'The interactive GUI test timed out.' }
        Start-Sleep -Seconds 1
    }
    $result = Get-Content -LiteralPath "$reports\ui-result.txt" -Raw
    if ($result.Trim() -ne 'PASS') { throw "Interactive GUI test failed: $result" }
    while ((Get-ScheduledTask -TaskName $Task).State -eq 'Running') {
        if ([datetime]::UtcNow -ge $deadline) { throw 'The interactive task did not exit.' }
        Start-Sleep -Milliseconds 250
    }
    if ((Get-ScheduledTaskInfo -TaskName $Task).LastTaskResult -ne 0) {
        throw 'The interactive task returned a nonzero exit code.'
    }
} finally {
    try {
        $scheduled = Get-ScheduledTask -TaskName $Task -ErrorAction SilentlyContinue
        if ($scheduled) {
            if ($scheduled.State -eq 'Running') { Stop-ScheduledTask -TaskName $Task }
            Unregister-ScheduledTask -TaskName $Task -Confirm:$false
        }
    } finally {
        Invoke-Installer '/x' $product[0].PSChildName uninstall
    }
}
if ((Get-Product) -or (Test-Path -LiteralPath $install)) { throw 'Uninstall left a registration or installation directory.' }
$output = @(Get-ChildItem -LiteralPath "$reports\output" -Filter '*.png' -File)
if ($output.Count -ne 1 -or (Get-FileHash -LiteralPath $output[0].FullName).Hash -ne
    (Get-Content -LiteralPath "$reports\output.sha256").Trim()) { throw 'Saved PNG changed during uninstall.' }
Write-Host 'PASS install, GUI import, ZIP export, GUI and CLI PNG output, uninstall and PNG retention.'
