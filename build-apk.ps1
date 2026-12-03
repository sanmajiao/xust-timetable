[CmdletBinding()]
param(
    [string]$SdkHome,
    [string]$JdkHome,
    [string]$GradleExe,
    [string]$OutputPath,
    [switch]$Offline,
    [string]$PdfPluginOutputPath
)

$ErrorActionPreference = 'Stop'

if (!$SdkHome) { $SdkHome = $env:ANDROID_HOME }
if (!$SdkHome) { $SdkHome = $env:ANDROID_SDK_ROOT }
if (!$SdkHome) {
    throw 'Android SDK path not set. Pass -SdkHome <path> or set ANDROID_HOME / ANDROID_SDK_ROOT.'
}
if (!$JdkHome) { $JdkHome = $env:JAVA_HOME }
if (!$GradleExe) { $GradleExe = $env:GRADLE_EXE }
if (!$GradleExe) { $GradleExe = Join-Path $PSScriptRoot 'gradlew.bat' }
if ($OutputPath) { $OutputPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($OutputPath) }
if ($PdfPluginOutputPath) { $PdfPluginOutputPath = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($PdfPluginOutputPath) }

$changes = @{}
$SdkHome = (Resolve-Path -LiteralPath $SdkHome).ProviderPath
if (!(Test-Path (Join-Path $SdkHome 'platforms\android-35\android.jar'))) {
    throw "Android SDK Platform 35 was not found in $SdkHome."
}
$changes['ANDROID_HOME'] = $SdkHome
$changes['ANDROID_SDK_ROOT'] = $SdkHome
if ($JdkHome) { $changes['JAVA_HOME'] = (Resolve-Path -LiteralPath $JdkHome).ProviderPath }

if (Test-Path -LiteralPath $GradleExe) {
    $GradleExe = (Resolve-Path -LiteralPath $GradleExe).ProviderPath
}
$gradleArgs = @('--no-daemon', '--console=plain', ':app:assemblePreview')
if ($PdfPluginOutputPath) { $gradleArgs += ':pdfplugin:assemblePreview' }
if ($Offline) { $gradleArgs += '--offline' }
$previous = @{}

Push-Location -LiteralPath $PSScriptRoot
try {
    foreach ($name in $changes.Keys) {
        $previous[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
        [Environment]::SetEnvironmentVariable($name, $changes[$name], 'Process')
    }
    & $GradleExe @gradleArgs
    if ($LASTEXITCODE -ne 0) { throw "Gradle failed with exit code $LASTEXITCODE." }

    $builtApk = Join-Path $PSScriptRoot 'app\build\outputs\apk\preview\app-preview.apk'
    if (!(Test-Path -LiteralPath $builtApk -PathType Leaf)) { throw "APK was not produced at $builtApk." }
    if ($OutputPath -and $OutputPath -ne $builtApk) {
        New-Item -ItemType Directory -Path (Split-Path -Parent $OutputPath) -Force | Out-Null
        Copy-Item -LiteralPath $builtApk -Destination $OutputPath -Force
        Write-Output $OutputPath
    } else {
        Write-Output $builtApk
    }

    if ($PdfPluginOutputPath) {
        $pluginApk = Join-Path $PSScriptRoot 'pdfplugin\build\outputs\apk\preview\pdfplugin-preview.apk'
        if (!(Test-Path -LiteralPath $pluginApk -PathType Leaf)) { throw "APK was not produced at $pluginApk." }
        if ($PdfPluginOutputPath -ne $pluginApk) {
            New-Item -ItemType Directory -Path (Split-Path -Parent $PdfPluginOutputPath) -Force | Out-Null
            Copy-Item -LiteralPath $pluginApk -Destination $PdfPluginOutputPath -Force
        }
        Write-Output $PdfPluginOutputPath
    }
} finally {
    Pop-Location
    foreach ($name in $previous.Keys) {
        [Environment]::SetEnvironmentVariable($name, $previous[$name], 'Process')
    }
}
