$ErrorActionPreference = 'Stop'
$reports = Join-Path $PSScriptRoot reports
$result = 'GUI test stopped before completion.'
$install = Join-Path $env:ProgramFiles PicTsumu
$source = Join-Path $PSScriptRoot input.png
$destination = Join-Path $reports output
$started = Get-Date
$app = $null
$env:JAVA_HOME = Join-Path $PSScriptRoot 'Test Java'
$env:PICTSUMU_ENGINE_CLI = $null

function Wait-For($description, [scriptblock]$probe, [int]$seconds = 20) {
    $deadline = [datetime]::UtcNow.AddSeconds($seconds)
    do {
        $value = & $probe
        if ($value) { return $value }
        Start-Sleep -Milliseconds 250
    } while ([datetime]::UtcNow -lt $deadline)
    throw "Timed out waiting for $description."
}

function Get-TestProcesses {
    Get-Process -Name 'PicTsumu', 'picTsumuCli', 'pictsumu-renderer-cli', 'java', 'javaw' -ErrorAction SilentlyContinue |
        Where-Object {
            $_.Path -and ($_.Path.StartsWith("$install\", [StringComparison]::OrdinalIgnoreCase) -or
                $_.Path.StartsWith("$env:JAVA_HOME\bin\", [StringComparison]::OrdinalIgnoreCase)) -and
            $_.SessionId -eq $PIDSession -and $_.StartTime -ge $started
        }
}

function Click-Client([double]$x, [double]$y) {
    $client = [SmokeUi+Rect]::new()
    if (![SmokeUi]::GetClientRect($window.MainWindowHandle, [ref]$client) -or
        $client.Right -lt 780 -or $client.Bottom -lt 550) { throw 'Expected the default 800x600 app window.' }
    $point = [SmokeUi+Point]::new()
    $point.X = [int]($x * $client.Right)
    $point.Y = [int]$y
    if (![SmokeUi]::ClientToScreen($window.MainWindowHandle, [ref]$point) -or
        ![SmokeUi]::SetCursorPos($point.X, $point.Y)) { throw 'Cannot locate the app control.' }
    # A background launch can flash the taskbar instead of taking focus. Only
    # click through to a visible control belonging to this test's main window.
    $target = [SmokeUi]::WindowFromPoint($point)
    if ([SmokeUi]::GetAncestor($target, 2) -ne $window.MainWindowHandle) {
        throw 'Another window covers the PicTsumu control.'
    }
    [SmokeUi]::mouse_event(2, 0, 0, 0, [UIntPtr]::Zero)
    [SmokeUi]::mouse_event(4, 0, 0, 0, [UIntPtr]::Zero)
}

function Select-Tab([double]$x) {
    Click-Client $x 24
    # Allow Compose to replace the previous tab before clicking its contents.
    Start-Sleep -Milliseconds 1500
}

function Save-Screen($name) {
    $bounds = [Windows.Forms.Screen]::PrimaryScreen.Bounds
    $image = [Drawing.Bitmap]::new($bounds.Width, $bounds.Height)
    try {
        $graphics = [Drawing.Graphics]::FromImage($image)
        try { $graphics.CopyFromScreen($bounds.Location, [Drawing.Point]::Empty, $bounds.Size) }
        finally { $graphics.Dispose() }
        $image.Save((Join-Path $reports "$name.png"), [Drawing.Imaging.ImageFormat]::Png)
    } finally {
        $image.Dispose()
    }
}

try {
    Add-Type -AssemblyName System.Windows.Forms, System.Drawing
    Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class SmokeUi {
    [StructLayout(LayoutKind.Sequential)]
    public struct Rect { public int Left, Top, Right, Bottom; }
    [StructLayout(LayoutKind.Sequential)]
    public struct Point { public int X, Y; }
    [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
    [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
    [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr window);
    [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr window, out uint process);
    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    public static extern int GetWindowText(IntPtr window, System.Text.StringBuilder title, int size);
    [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr window, out Rect rect);
    [DllImport("user32.dll")] public static extern bool ClientToScreen(IntPtr window, ref Point point);
    [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
    [DllImport("user32.dll")] public static extern IntPtr WindowFromPoint(Point point);
    [DllImport("user32.dll")] public static extern IntPtr GetAncestor(IntPtr window, uint flags);
    [DllImport("user32.dll")] public static extern void mouse_event(uint flags, int x, int y, uint data, UIntPtr extra);
}
'@
    $null = [SmokeUi]::SetProcessDPIAware()
    $PIDSession = (Get-Process -Id $PID).SessionId
    $env:LOCALAPPDATA = Join-Path $PSScriptRoot data
    Remove-Item Env:PICTSUMU_ENGINE_CLI -ErrorAction SilentlyContinue
    $data = Join-Path $env:LOCALAPPDATA PicTsumu
    $sourceHash = (Get-FileHash -LiteralPath $source).Hash
    New-Item -ItemType Directory -Path "$data\preferences", $destination | Out-Null
    @{ desktopOutputFolder = $destination
       outImageFormat = 'Png' } | ConvertTo-Json |
        Set-Content -LiteralPath "$data\preferences\prefs-YXBw.json" -Encoding ASCII

    $app = Start-Process "$install\PicTsumu.exe" -WorkingDirectory $PSScriptRoot -PassThru
    "Launcher pid=$($app.Id) started=$($app.StartTime)" | Set-Content "$reports\processes.txt"
    $window = Wait-For 'PicTsumu window' {
        Get-TestProcesses | Where-Object { $_.MainWindowTitle -eq 'PicTsumu' } | Select-Object -First 1
    } 90
    if ($window.Path -ne "$env:JAVA_HOME\bin\javaw.exe") { throw "Unexpected GUI JVM: $($window.Path)" }
    $null = $window.Handle
    "Window pid=$($window.Id) started=$($window.StartTime)" | Add-Content "$reports\processes.txt"
    $null = [SmokeUi]::SetForegroundWindow($window.MainWindowHandle)
    $client = [SmokeUi+Rect]::new()
    $null = [SmokeUi]::GetClientRect($window.MainWindowHandle, [ref]$client)
    $nextClick = [datetime]::MinValue
    $picker = Wait-For 'image picker owned by PicTsumu' {
        $foreground = [SmokeUi]::GetForegroundWindow()
        [uint32]$processId = 0
        $null = [SmokeUi]::GetWindowThreadProcessId($foreground, [ref]$processId)
        # The native window may appear before Compose has drawn the empty cell.
        if (($foreground -eq $window.MainWindowHandle -or $processId -ne $window.Id) -and
            [datetime]::UtcNow -ge $nextClick) {
            Click-Client 0.5 (($client.Bottom + 96) / 2)
            $script:nextClick = [datetime]::UtcNow.AddSeconds(2)
            return
        }
        $title = [Text.StringBuilder]::new(256)
        $null = [SmokeUi]::GetWindowText($foreground, $title, $title.Capacity)
        if ($processId -eq $window.Id -and $title.ToString() -in @('Choose an image', [regex]::Unescape('\u753b\u50cf\u3092\u9078\u629e'))) {
            $foreground
        }
    } 45
    Start-Sleep -Milliseconds 750
    if ([SmokeUi]::GetForegroundWindow() -ne $picker) { throw 'Image picker lost focus.' }
    [Windows.Forms.Clipboard]::SetText($source)
    [Windows.Forms.SendKeys]::SendWait('^a^v{ENTER}')
    $null = Wait-For 'one imported image in the project' {
        if (Test-Path -LiteralPath "$data\project.json") {
            try { $project = Get-Content -LiteralPath "$data\project.json" -Raw | ConvertFrom-Json }
            catch { return }
            $cell = @($project.table.cells)
            if ($cell.Count -eq 1 -and $cell[0].sourceSize.width -eq 19 -and $cell[0].sourceSize.height -eq 13) {
                $true
            }
        }
    }
    if ((Get-FileHash -LiteralPath $source).Hash -ne $sourceHash) { throw 'Import changed the input image.' }
    $folders = Get-ItemProperty -LiteralPath 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Explorer\User Shell Folders'
    $downloads = $folders.'{374DE290-123F-4565-9164-39C4925E467B}'
    if (!$downloads) { $downloads = "$env:USERPROFILE\Downloads" }
    $downloads = [Environment]::ExpandEnvironmentVariables($downloads)
    $existing = @(Get-ChildItem -LiteralPath $downloads -File -Filter 'PicTsumu-*.zip').FullName
    Select-Tab 0.74
    Save-Screen advanced
    # First archive row, below the four help actions.
    Click-Client 0.5 364
    $archive = Wait-For 'GUI archive export' {
        Get-ChildItem -LiteralPath $downloads -File -Filter 'PicTsumu-*.zip' |
            Where-Object { $_.FullName -notin $existing }
    }
    if (@($archive).Count -ne 1) { throw 'Expected one new export.' }
    Copy-Item -LiteralPath $archive.FullName -Destination "$reports\export.zip"
    Select-Tab 0.42
    $output = Wait-For 'saved PNG' {
        # The button has no effect until the preview and save checks complete.
        $file = Get-ChildItem -LiteralPath $destination -File -Filter '*.png' | Select-Object -First 1
        if ($file) { return $file }
        Click-Client 0.58 72
        Start-Sleep -Milliseconds 750
    }
    Save-Screen saved
    $cliOutput = "$reports\cli output.png"
    $cli = Start-Process "$install\picTsumuCli.exe" -WorkingDirectory $PSScriptRoot -PassThru -WindowStyle Hidden `
        -ArgumentList '--optOut --inZip "reports\export.zip" "reports\cli output.png"' `
        -RedirectStandardOutput "$reports\cli.log" -RedirectStandardError "$reports\cli-error.log"
    try {
        $null = $cli.Handle
        "CLI pid=$($cli.Id) started=$($cli.StartTime)" | Add-Content "$reports\processes.txt"
        if (!$cli.WaitForExit(60000)) { throw 'CLI rendering timed out.' }
        if ($cli.ExitCode -ne 0) { throw "CLI failed with exit code $($cli.ExitCode)." }
    } finally { $cli.Dispose() }
    $expected = [Drawing.Bitmap]::new($source)
    try {
        foreach ($path in @($output.FullName, $cliOutput)) {
            $saved = [Drawing.Bitmap]::new($path)
            try {
                if ($saved.RawFormat.Guid -ne [Drawing.Imaging.ImageFormat]::Png.Guid -or
                    $saved.Size -ne $expected.Size) { throw "Unexpected output format or dimensions in $path." }
                for ($y = 0; $y -lt $expected.Height; $y++) {
                    for ($x = 0; $x -lt $expected.Width; $x++) {
                        if ($saved.GetPixel($x, $y).ToArgb() -ne $expected.GetPixel($x, $y).ToArgb()) {
                            throw "Output pixel ($x, $y) in $path differs from the input."
                        }
                    }
                }
            } finally { $saved.Dispose() }
        }
    } finally { $expected.Dispose() }
    (Get-FileHash -LiteralPath $output.FullName).Hash | Set-Content "$reports\output.sha256"
    $result = 'PASS'
} catch {
    $result = ($_ | Out-String)
    try { Save-Screen failure } catch { }
} finally {
    try {
        $processes = @(Get-TestProcesses)
        foreach ($process in $processes) {
            $null = $process.Handle
            "Cleanup pid=$($process.Id) started=$($process.StartTime)" | Add-Content "$reports\processes.txt"
            if (!$process.HasExited -and $process.MainWindowHandle -ne [IntPtr]::Zero) {
                $null = $process.CloseMainWindow()
            }
        }
        $deadline = [datetime]::UtcNow.AddSeconds(12)
        foreach ($process in $processes) {
            $remaining = [Math]::Max(0, [int]($deadline - [datetime]::UtcNow).TotalMilliseconds)
            if (!$process.WaitForExit($remaining) -and !$process.HasExited) {
                $process.Kill()
                $null = $process.WaitForExit(3000)
                $result = "$result`nPicTsumu required forced process cleanup."
            }
            $process.Dispose()
        }
        if (Get-TestProcesses) { throw 'A test application or renderer process remains alive.' }
    } catch {
        $result += "`nCleanup failed: $_"
    } finally {
        if ($app) { $app.Dispose() }
        $result | Set-Content -LiteralPath "$reports\ui-result.tmp"
        Move-Item -LiteralPath "$reports\ui-result.tmp" -Destination "$reports\ui-result.txt"
    }
}
