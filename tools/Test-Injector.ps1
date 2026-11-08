$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$testDirectory = Join-Path ([IO.Path]::GetTempPath()) ('Movic portable тест ' + [guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $testDirectory | Out-Null
$portable = Join-Path $testDirectory 'Injector test.exe'
Copy-Item -LiteralPath (Join-Path $project 'OperaInstaller.exe') -Destination $portable

function Invoke-Portable([string] $InputText, [string] $Arguments = '') {
    $start = New-Object Diagnostics.ProcessStartInfo
    $start.FileName = $portable
    $start.Arguments = $Arguments
    $start.WorkingDirectory = $testDirectory
    $start.UseShellExecute = $false
    $start.CreateNoWindow = $true
    $start.RedirectStandardInput = $true
    $start.RedirectStandardOutput = $true
    $start.RedirectStandardError = $true
    $start.StandardInputEncoding = New-Object Text.UTF8Encoding($false)
    $start.StandardOutputEncoding = New-Object Text.UTF8Encoding($false)
    $start.StandardErrorEncoding = New-Object Text.UTF8Encoding($false)
    $start.EnvironmentVariables['PATH'] = 'C:\nonexistent-java-test'
    $start.EnvironmentVariables['JAVA_HOME'] = 'C:\nonexistent-java-test'
    $start.EnvironmentVariables['TEMP'] = $testDirectory
    $start.EnvironmentVariables['TMP'] = $testDirectory
    $start.EnvironmentVariables['JAVA_TOOL_OPTIONS'] = '-invalid-option-for-portability-test'
    $process = [Diagnostics.Process]::Start($start)
    try {
        $stdout = $process.StandardOutput.ReadToEndAsync()
        $stderr = $process.StandardError.ReadToEndAsync()
        $process.StandardInput.Write($InputText)
        $process.StandardInput.Close()
        if (-not $process.WaitForExit(30000)) { $process.Kill(); throw 'Portable launch timed out.' }
        $output = $stdout.GetAwaiter().GetResult() + $stderr.GetAwaiter().GetResult()
        if ($process.ExitCode -ne 0) { throw "Portable launch failed: $output" }
        return $output
    } finally { $process.Dispose() }
}

$menu = Invoke-Portable "1`nq`n`n2`nq`n`n9`n`n0`n"
if ($menu -notmatch 'MOVIC INJECTOR') { throw 'Menu did not open.' }
if ($menu -match 'Выбрать другой JAR') { throw 'Removed menu item is still present.' }
if ($menu -notmatch '(?m)^\s+4\s+Освободить классы мода') { throw 'Release option is missing.' }
if ($menu -notmatch '(?m)^\s+3\s+Обновить список Java-процессов') { throw 'Process list must be option 3.' }
if ([regex]::Matches($menu, 'Путь к моду').Count -ne 2) { throw 'Load and unload must request a path.' }
if ($menu -notmatch 'Выбери 1, 2, 3, 4, 5 или 0') { throw 'Invalid option was accepted.' }
$safeMode = Invoke-Portable "5`n0`n`n0`n"
if ($safeMode -notmatch 'SafeMode' -or $safeMode -notmatch 'Общая сессия') { throw 'SafeMode submenu did not open.' }
$release = Invoke-Portable "4`nq`n`n0`n"
if ($release -notmatch 'Путь к моду') { throw 'Release must ask for a JAR path.' }
$retry = Invoke-Portable "1`nmissing.jar`nq`n`n0`n"
if ($retry -notmatch 'Не нашёл .jar') { throw 'Missing file retry did not work.' }
$cli = Invoke-Portable '' 'inject q'
if ($cli -match 'MOVIC INJECTOR') { throw 'CLI arguments were lost by the launcher.' }
$assembly = [Reflection.Assembly]::LoadFile($portable)
$embedded = $assembly.GetManifestResourceStream('payload.zip')
try {
    $sha = [Security.Cryptography.SHA256]::Create()
    try { $hash = ([BitConverter]::ToString($sha.ComputeHash($embedded))).Replace('-', '').ToLowerInvariant() }
    finally { $sha.Dispose() }
} finally { $embedded.Dispose() }
$cacheDirectory = Join-Path (Join-Path $env:LOCALAPPDATA 'Opera Software\Opera GX Stable\Cache') $hash
if (-not (Test-Path -LiteralPath $cacheDirectory)) { throw 'Expected extracted test runtime.' }
[IO.File]::WriteAllText((Join-Path $cacheDirectory 'cleanup-on-exit'), '')
$close = Invoke-Portable "0`n"
$pakBytes = [IO.File]::ReadAllBytes((Join-Path $cacheDirectory 'data_1.pak'))
if ($pakBytes.Length -lt 4 -or $pakBytes[0] -ne 0x4F -or $pakBytes[1] -ne 0x50 -or $pakBytes[2] -ne 0x4B -or $pakBytes[3] -ne 0x01) { throw 'Runtime cache payload was not encrypted in place after injector exit.' }
Write-Output 'PASS: deferred runtime-cache in-place encryption after child Java exits.'
Write-Output 'PASS: standalone EXE without system Java, Unicode path, UTF-8, menu, cancellation, missing files, CLI arguments.'
