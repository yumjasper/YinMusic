param([Parameter(Mandatory=$true)][string]$NotesFile)
$ErrorActionPreference='Stop'
if (-not $env:GH_TOKEN) { throw 'Set GH_TOKEN in this process using an authorized GitHub credential; never commit it.' }
$Root=Split-Path -Parent $PSScriptRoot
$Remote='https://github.com/yumjasper/YinMusic.git'
$RepoApi='https://api.github.com/repos/yumjasper/YinMusic'
$version=ConvertFrom-StringData (Get-Content -LiteralPath "$Root/version.properties" -Raw)
$tag="v$($version.versionName)"
$name="YinMusic-$($version.versionName)-code$($version.versionCode)-formal-arm64-v8a.apk"
$apk=Join-Path "$Root/release-output" $name
$checks=Join-Path "$Root/release-output" 'SHA256SUMS'
if (-not (Test-Path -LiteralPath $apk -PathType Leaf) -or -not (Test-Path -LiteralPath $checks -PathType Leaf)) {throw 'Missing signed release assets'}
$hash=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLower()
& python "$PSScriptRoot/verify_release.py" $apk --sha256 $hash
if ($LASTEXITCODE -ne 0) {throw 'Official signature, package, ABI, version or alignment failed'}
$checksumText=([IO.File]::ReadAllText($checks)).Trim()
if ($checksumText -ne "$hash  $name") {throw 'SHA256SUMS mismatch'}
$gitStatus=& git -C $Root status --porcelain
if ($LASTEXITCODE -ne 0 -or $gitStatus) {throw 'Publish only a clean committed tree'}
$origin=(& git -C $Root remote get-url origin).Trim()
if ($origin -ne $Remote) {throw 'Wrong origin'}
$commit=(& git -C $Root rev-parse HEAD).Trim()
$reachable=(& git -C $Root ls-remote origin refs/heads/main)
if ($LASTEXITCODE -ne 0 -or -not ($reachable -match "^$commit\s+refs/heads/main$")) {throw 'Commit must match remote main'}
$headers=@{'Authorization'="Bearer $env:GH_TOKEN";'Accept'='application/vnd.github+json';'User-Agent'='YinMusic-release';'X-GitHub-Api-Version'='2022-11-28'}
$metadata=Invoke-RestMethod -Uri $RepoApi -Headers $headers -TimeoutSec 30
if ($metadata.full_name -ne 'yumjasper/YinMusic' -or $metadata.archived -or -not $metadata.permissions.push) {throw 'Repository identity/write authorization mismatch'}
if (& git -C $Root ls-remote --tags origin "refs/tags/$tag") {throw 'Do not overwrite an existing version tag. Publish a new version instead.'}
$existing=Invoke-RestMethod -Uri "$RepoApi/releases?per_page=100" -Headers $headers -TimeoutSec 30
if ($existing | Where-Object {$_.tag_name -eq $tag}) {throw 'Release already exists; inspect/resume draft manually rather than overwriting'}
$notes=[IO.File]::ReadAllText((Resolve-Path -LiteralPath $NotesFile).Path)
$payload=@{tag_name=$tag;target_commitish=$commit;name="YinMusic $($version.versionName)";body=$notes;draft=$true;prerelease=$false;make_latest='false'} | ConvertTo-Json
$release=Invoke-RestMethod -Method Post -Uri "$RepoApi/releases" -Headers $headers -ContentType 'application/json' -Body $payload -TimeoutSec 60
if (-not $release.draft -or $release.tag_name -ne $tag) {throw 'Expected a new draft release'}
$uploadBase=$release.upload_url -replace '\{.*\}$',''
if ($uploadBase -notmatch '^https://uploads\.github\.com/repos/yumjasper/YinMusic/releases/[0-9]+/assets$') {throw 'Unexpected upload target'}
foreach ($path in @($apk,$checks)) {
  $assetName=[IO.Path]::GetFileName($path)
  $asset=Invoke-RestMethod -Method Post -Uri "$uploadBase`?name=$([Uri]::EscapeDataString($assetName))" -Headers $headers -ContentType 'application/octet-stream' -InFile $path -TimeoutSec 600
  $actual=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLower()
  if ($asset.name -ne $assetName -or $asset.state -ne 'uploaded' -or $asset.size -ne (Get-Item -LiteralPath $path).Length -or $asset.digest -ne "sha256:$actual") {
    throw 'Uploaded asset digest or size mismatch; draft left unpublished'
  }
}
$verified=Invoke-RestMethod -Uri "$RepoApi/releases/$($release.id)" -Headers $headers -TimeoutSec 30
if (@($verified.assets).Count -ne 2 -or -not $verified.draft) {throw 'Unexpected release state; do not publish'}
$result=Invoke-RestMethod -Method Patch -Uri "$RepoApi/releases/$($release.id)" -Headers $headers -ContentType 'application/json' -Body '{"draft":false,"prerelease":false,"make_latest":"true"}' -TimeoutSec 60
if ($result.draft -or $result.prerelease -or $result.tag_name -ne $tag) {throw 'Release publication not confirmed'}
Write-Output $result.html_url
