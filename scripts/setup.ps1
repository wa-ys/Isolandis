$ErrorActionPreference = 'Stop'
Set-Location (Join-Path $PSScriptRoot '..')
$nsis = Join-Path $PWD '.stage/nsis'
$archive = Join-Path $PWD '.stage/nsis.7z'
New-Item -ItemType Directory -Force $nsis | Out-Null
if (!(Test-Path -LiteralPath $archive)) {
    Invoke-WebRequest 'https://github.com/electron-userland/electron-builder-binaries/releases/download/nsis-3.0.4.1/nsis-3.0.4.1.7z' -OutFile $archive
}
if ((Get-FileHash $archive).Hash -ne '9877DF902530F96357D13A7A31AE2B9DF67F48B11FFC9A1700A7C961574EC5FA') {throw 'Wrong compiler checksum'}
tar.exe -xf $archive -C $nsis
if ($LASTEXITCODE) {throw 'Extraction failed'}
$root = (Resolve-Path 'dist/Isolandis-win32-x64').Path
$files = Get-ChildItem -LiteralPath $root -Recurse -File
$dirs = Get-ChildItem -LiteralPath $root -Recurse -Directory | Sort-Object FullName -Descending
$remove = foreach ($file in $files) { 'Delete "$INSTDIR\' + $file.FullName.Substring($root.Length+1) + '"' }
$remove += foreach ($dir in $dirs) { 'RMDir "$INSTDIR\' + $dir.FullName.Substring($root.Length+1) + '"' }
$remove | Set-Content '.stage/uninstall.nsh' -Encoding ascii
$version = (Get-Content package.json -Raw | ConvertFrom-Json).version
& "$nsis/Bin/makensis.exe" /V2 "/DVERSION=$version" 'scripts/setup.nsi'
if ($LASTEXITCODE) {throw 'Installer compilation failed'}
