param(
    [Parameter(Mandatory)][string]$Package,
    [Parameter(Mandatory)][string]$ProductVersion,
    [Parameter(Mandatory)][string]$Report,
    [Parameter(Mandatory)][int]$OwnerPid
)

$ErrorActionPreference = 'Stop'
if (!$env:PICTSUMU_MSI_VM -or !$env:PICTSUMU_MSI_CHECKPOINT -or !$env:PICTSUMU_MSI_CREDENTIAL) {
    throw 'Set PICTSUMU_MSI_VM, PICTSUMU_MSI_CHECKPOINT and PICTSUMU_MSI_CREDENTIAL before testing.'
}
$credential = Import-Clixml -LiteralPath $env:PICTSUMU_MSI_CREDENTIAL
if ($credential -isnot [pscredential]) { throw 'Expected a PSCredential exported by this Windows user.' }
$vm = Get-VM -Name $env:PICTSUMU_MSI_VM
if (@($vm).Count -ne 1 -or $vm.Name -ne $env:PICTSUMU_MSI_VM) { throw 'Specify one exact VM name.' }
$checkpoint = Get-VMSnapshot -VMName $vm.Name -Name $env:PICTSUMU_MSI_CHECKPOINT
if (@($checkpoint).Count -ne 1 -or $checkpoint.Name -ne $env:PICTSUMU_MSI_CHECKPOINT) {
    throw 'Specify one exact checkpoint name.'
}
$owner = Get-Process -Id $OwnerPid
$null = $owner.Handle
$mutex = [Threading.Mutex]::new($false, "Global\PicTsumu-MSI-$($vm.Id)")
$session = $null
$ownsVm = $false
$passed = $false
$guestWork = 'C:\PicTsumuSmoke-' + [guid]::NewGuid().ToString('N')
$task = Split-Path -Leaf $guestWork

function Assert-Owner {
    if ($owner.HasExited -or (Test-Path -LiteralPath (Join-Path $Report 'cancel'))) {
        throw 'MSI test cancelled.'
    }
}

function Restore-TestVM {
    Restore-VMSnapshot -VMSnapshot $checkpoint -Confirm:$false
    $deadline = [datetime]::UtcNow.AddSeconds(45)
    do {
        $current = Get-VM -Id $vm.Id
        if ($current.ParentCheckpointId -eq $checkpoint.Id -and $current.State -eq $checkpoint.State) {
            return
        }
        Start-Sleep -Milliseconds 500
    } while ([datetime]::UtcNow -lt $deadline)
    throw "Checkpoint restore did not reach $($checkpoint.State)."
}

function Stop-TestVM {
    $current = Get-VM -Id $vm.Id
    # Guest reports have been copied. Discard this run before restoring the
    # checkpoint. A pending guest shutdown would block Hyper-V's TurnOff.
    if ($current.State -eq 'Saved') {
        Remove-VMSavedState -VM $current -Confirm:$false
    } elseif ($current.State -ne 'Off') {
        Stop-VM -VM $current -TurnOff -Force -Confirm:$false
    }
    if ((Get-VM -Id $vm.Id).State -ne 'Off') { throw 'The MSI test VM did not stop.' }
}

$locked = $false
try {
    try { $locked = $mutex.WaitOne(0) } catch [Threading.AbandonedMutexException] { $locked = $true }
    if (!$locked) { throw 'Another MSI test owns this VM.' }
    Assert-Owner
    if ((Get-VM -Id $vm.Id).State -ne 'Off') { throw 'The dedicated MSI test VM must be off.' }
    $ownsVm = $true
    Restore-TestVM
    if ((Get-VM -Id $vm.Id).State -ne 'Running') { Start-VM -VM (Get-VM -Id $vm.Id) }

    $deadline = [datetime]::UtcNow.AddMinutes(2)
    do {
        Assert-Owner
        try { $session = New-PSSession -VMId $vm.Id -Credential $credential } catch {
            if ($_.CategoryInfo.Category -in @('AuthenticationError', 'PermissionDenied') -or
                $_.Exception.Message -match 'credential|0x8007052e|\u8cc7\u683c\u60c5\u5831') { throw }
            if ([datetime]::UtcNow -ge $deadline) { throw }
            Start-Sleep -Seconds 3
        }
    } until ($session)

    Invoke-Command -Session $session -ArgumentList $guestWork -ScriptBlock {
        param($work)
        $os = Get-ItemProperty 'HKLM:\SOFTWARE\Microsoft\Windows NT\CurrentVersion'
        if ($os.EditionID -notin @('Core', 'CoreSingleLanguage') -or [int]$os.CurrentBuildNumber -lt 22000 -or
            $env:PROCESSOR_ARCHITECTURE -ne 'AMD64') { throw 'Expected Windows 11 Home x64.' }
        Write-Host "Testing Windows 11 $($os.EditionID) build $($os.CurrentBuildNumber).$($os.UBR)"
        New-Item -ItemType Directory -Path "$work\reports" | Out-Null
    }
    # Provide an external Java in the disposable VM, separate from the MSI and its install tree.
    $testJava = Join-Path ([IO.Path]::GetTempPath()) $task
    try {
        & jlink.exe --add-modules java.desktop,java.logging,jdk.crypto.ec --no-header-files --no-man-pages --output $testJava
        if ($LASTEXITCODE -ne 0) { throw 'Cannot prepare the test JVM.' }
        Copy-Item -LiteralPath $testJava -Destination "$guestWork\Test Java" -Recurse -ToSession $session
    } finally {
        if (Test-Path -LiteralPath $testJava) { Remove-Item -LiteralPath $testJava -Recurse -Force }
    }
    Copy-Item -LiteralPath $Package -Destination "$guestWork\package.msi" -ToSession $session
    Copy-Item -LiteralPath "$PSScriptRoot\exercise-app.ps1" -Destination $guestWork -ToSession $session
    Copy-Item -LiteralPath "$PSScriptRoot\..\fixtures\rgb8-adam7.png" -Destination "$guestWork\input.png" -ToSession $session
    Assert-Owner

    $job = Invoke-Command -Session $session -AsJob -FilePath "$PSScriptRoot\guest-msi.ps1" `
        -ArgumentList $guestWork, $task, $ProductVersion
    try {
        $deadline = [datetime]::UtcNow.AddMinutes(11)
        while ($job.State -in @('NotStarted', 'Running')) {
            Assert-Owner
            if ([datetime]::UtcNow -ge $deadline) { throw 'MSI test guest timed out.' }
            $null = Wait-Job $job -Timeout 2
        }
        Receive-Job $job
        if ($job.State -ne 'Completed') { throw "Guest test ended in state $($job.State)." }
        $passed = $true
    } finally {
        Remove-Job $job -Force
    }
} finally {
    try {
        if ($session) {
            try {
                Copy-Item -Path "$guestWork\reports" -Destination $Report -Recurse -FromSession $session -ErrorAction Stop
            } catch {
                if ($passed) { throw }
                Write-Warning "Could not collect guest reports: $_"
            } finally {
                Remove-PSSession $session
            }
        }
    } finally {
        try {
            if ($ownsVm) {
                Stop-TestVM
                Restore-TestVM
                Stop-TestVM
            }
        } finally {
            if ($locked) { $mutex.ReleaseMutex() }
            $mutex.Dispose()
            $owner.Dispose()
        }
    }
}
Write-Host 'Windows 11 Home MSI test passed. The test VM is off.'
