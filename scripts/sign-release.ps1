param(
  [Parameter(Mandatory=$true)][string]$Keystore,
  [Parameter(Mandatory=$true)][string]$Alias,
  [switch]$SkipBuild,
  [switch]$Offline
)
$ErrorActionPreference = 'Stop'
$Root = Split-Path -Parent $PSScriptRoot
$Signer = '92692c6da45e1a38f3c4c53c104303391803539a11b60e55be6139ec74320694'
if (-not $env:ANDROID_HOME) { throw 'Set ANDROID_HOME' }
if (-not $env:YIN_KEYSTORE_PASSWORD -or -not $env:YIN_KEY_PASSWORD) {
  throw 'Set YIN_KEYSTORE_PASSWORD and YIN_KEY_PASSWORD only in this process; never commit them.'
}
if (-not (Test-Path -LiteralPath $Keystore -PathType Leaf)) { throw 'Keystore not found' }
$version = ConvertFrom-StringData (Get-Content -LiteralPath (Join-Path $Root 'version.properties') -Raw)
$BuildTools = Join-Path $env:ANDROID_HOME 'build-tools/36.0.0'
$ReleaseOutput = Join-Path $Root 'release-output'
$Unsigned = Join-Path $Root 'app/build/outputs/apk/release/app-release-unsigned.apk'
$File = "YinMusic-$($version.versionName)-code$($version.versionCode)-formal-arm64-v8a.apk"
$Aligned = Join-Path $ReleaseOutput 'aligned-unsigned.apk'
$Signed = Join-Path $ReleaseOutput $File
if (Test-Path -LiteralPath $Signed) { throw 'Release already exists; do not overwrite a published artifact' }
if (-not $SkipBuild) {
  $Args = @(':app:assembleRelease', '-PyinAbi=arm64-v8a', '--console=plain')
  if ($Offline) { $Args += '--offline' }
  Push-Location $Root
  try { & .\gradlew.bat @Args; if ($LASTEXITCODE -ne 0) { throw 'Build failed' } }
  finally { Pop-Location }
}
New-Item -ItemType Directory -Force -Path $ReleaseOutput | Out-Null
& "$BuildTools/zipalign.exe" -f -P 16 4 $Unsigned $Aligned
if ($LASTEXITCODE -ne 0) { throw 'Zip alignment failed' }
& "$BuildTools/apksigner.bat" sign --ks $Keystore --ks-key-alias $Alias --ks-pass env:YIN_KEYSTORE_PASSWORD --key-pass env:YIN_KEY_PASSWORD --out $Signed $Aligned
if ($LASTEXITCODE -ne 0) { throw 'Signature failed' }
& python "$PSScriptRoot/verify_release.py" $Signed --sdk $env:ANDROID_HOME
if ($LASTEXITCODE -ne 0) { throw 'Signed release validation failed' }
$digest = (Get-FileHash -LiteralPath $Signed -Algorithm SHA256).Hash.ToLower()
[IO.File]::WriteAllText((Join-Path $ReleaseOutput 'SHA256SUMS'), "$digest  $File`n", [Text.UTF8Encoding]::new($false))
Write-Output "Verified official release: $File"
