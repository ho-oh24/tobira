# Builds a release APK (personal or oss edition) and publishes it to GitHub Releases.
# Run it after the commit is pushed.
# Usage: pwsh -File scripts\release.ps1 -Notes "<what changed>" [-Edition auto|personal|oss] [-Repo owner/name]
param(
    [Parameter(Mandatory)][string]$Notes,
    [ValidateSet('auto', 'personal', 'oss')][string]$Edition = 'auto',
    [string]$Repo = ''
)
$ErrorActionPreference = 'Stop'

function Resolve-GitHubRepo([string]$gitDir) {
    $remoteUrl = (git -C $gitDir remote get-url origin 2>$null)
    if ($remoteUrl -match 'github\.com[:/]([^/]+/[^/.]+?)(\.git)?$') {
        return $Matches[1]
    }
    throw "Could not determine GitHub owner/repo from origin remote of $gitDir. Pass -Repo owner/name."
}

function Assert-CleanAndPushed([string]$gitDir, [string]$label) {
    if (git -C $gitDir status --porcelain) { throw "$label has uncommitted changes" }
    git -C $gitDir fetch origin --tags
    if (-not (git -C $gitDir branch -r --list 'origin/*' --contains HEAD)) {
        throw "$label HEAD is not on origin: push it first"
    }
}

$root = Split-Path $PSScriptRoot -Parent
$personalDir = Join-Path $root 'personal'
$hasPersonal = Test-Path (Join-Path $personalDir 'src\main\AndroidManifest.xml')

$resolvedEdition = if ($Edition -eq 'auto') {
    if ($hasPersonal) { 'personal' } else { 'oss' }
} else {
    $Edition
}

if ($resolvedEdition -eq 'personal' -and -not $hasPersonal) {
    throw 'personal/ is missing: the personal edition cannot be built'
}

if (-not (Get-Command gh -ErrorAction SilentlyContinue)) {
    throw 'GitHub CLI (gh) was not found in PATH'
}

Assert-CleanAndPushed $root 'The main repository'
$hasPersonalGit = $resolvedEdition -eq 'personal' -and (Test-Path (Join-Path $personalDir '.git'))
if ($hasPersonalGit) {
    Assert-CleanAndPushed $personalDir 'personal/'
}

$targetDir = if ($hasPersonalGit) { $personalDir } else { $root }
$targetRepo = if ($Repo) { $Repo } else { Resolve-GitHubRepo $targetDir }
$targetSha = (git -C $targetDir rev-parse HEAD).Trim()

$versionCountBase = 2
$rootCount = [int](git -C $root rev-list --count HEAD)
$personalCount = if ($hasPersonalGit) { [int](git -C $personalDir rev-list --count HEAD) } else { 0 }
$version = "0.2.$($versionCountBase + $rootCount + $personalCount)"

$existingSha = gh api "repos/$targetRepo/git/ref/tags/v$version" --jq '.object.sha' 2>$null
if ($LASTEXITCODE -eq 0 -and $existingSha) {
    Write-Host "v$version is already released on $targetRepo."
    exit 0
}

$assembleTask = if ($resolvedEdition -eq 'personal') { 'assemblePersonalRelease' } else { 'assembleOssRelease' }

try {
    & (Join-Path $root 'gradlew.bat') -p $root --console=plain $assembleTask
    if ($LASTEXITCODE -ne 0) { throw "$assembleTask failed" }

    if ($resolvedEdition -eq 'personal') {
        # Keep the asset name of earlier releases so Obtainium picks it up seamlessly.
        $apkDir = Join-Path $root 'app\build\outputs\apk\personal\release'
        $apk = Join-Path $apkDir 'app-release.apk'
        Copy-Item (Join-Path $apkDir 'app-personal-release.apk') $apk -Force
    } else {
        $apkDir = Join-Path $root 'app\build\outputs\apk\oss\release'
        $builtApk = Join-Path $apkDir 'app-oss-release.apk'
        if (-not (Test-Path $builtApk)) {
            throw 'app-oss-release.apk was not produced (check oss release signing configuration)'
        }
        $apk = Join-Path $apkDir "tobira-v$version.apk"
        Copy-Item $builtApk $apk -Force
    }

    & gh release create "v$version" $apk --repo $targetRepo --target $targetSha --title "v$version" --notes $Notes
    if ($LASTEXITCODE -ne 0) { throw 'gh release create failed' }
    Write-Host "Released v$version ($resolvedEdition) to $targetRepo."
}
finally {
    & (Join-Path $root 'gradlew.bat') -p $root --stop | Out-Null
}
