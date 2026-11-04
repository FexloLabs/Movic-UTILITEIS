$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$javaBin = Split-Path -Parent (Get-Command javac.exe -ErrorAction Stop).Source
$compiler = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
if (-not (Test-Path -LiteralPath $compiler)) { throw 'The Windows .NET Framework C# compiler is required.' }
$build = Join-Path $project ('build\portable-injector-' + [guid]::NewGuid().ToString('N'))
$classes = Join-Path $build 'classes'
$payload = Join-Path $build 'payload'
New-Item -ItemType Directory -Path $classes, $payload -Force | Out-Null
& (Join-Path $javaBin 'javac.exe') --release 21 --add-modules jdk.attach -encoding UTF-8 -d $classes (Join-Path $PSScriptRoot 'ModInjector.java')
if ($LASTEXITCODE -ne 0) { throw 'Java compilation failed.' }
& (Join-Path $javaBin 'jar.exe') --create --file (Join-Path $payload 'injector.jar') --main-class ModInjector -C $classes .
if ($LASTEXITCODE -ne 0) { throw 'JAR packaging failed.' }
& (Join-Path $javaBin 'jlink.exe') --add-modules java.base,jdk.attach --strip-debug --no-header-files --no-man-pages --compress=zip-6 --output (Join-Path $payload 'runtime')
if ($LASTEXITCODE -ne 0) { throw 'Runtime packaging failed.' }
Add-Type -AssemblyName System.IO.Compression.FileSystem
$archive = Join-Path $build 'payload.zip'
[IO.Compression.ZipFile]::CreateFromDirectory($payload, $archive, [IO.Compression.CompressionLevel]::Optimal, $false)
$output = Join-Path $project 'OperaInstaller.exe'
& $compiler /nologo /target:exe /platform:x64 /optimize+ /reference:System.IO.Compression.dll /reference:System.IO.Compression.FileSystem.dll "/resource:$archive,payload.zip" "/out:$output" (Join-Path $PSScriptRoot 'PortableLauncher.cs')
if ($LASTEXITCODE -ne 0) { throw 'EXE compilation failed.' }
Get-Item -LiteralPath $output | Select-Object FullName, Length
