# Runs the parser, exporter, and widget model checks on the JVM.
# Set JAVA_HOME, ANDROID_HOME, XUST_JSON_JAR (or pass -Jdk, -Sdk, -JsonJar, -XmlJar).
[CmdletBinding()]
param(
    [string]$Jdk = $env:JAVA_HOME,
    [string]$Sdk = $(if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { $env:ANDROID_SDK_ROOT }),
    [string]$JsonJar = $env:XUST_JSON_JAR,
    [string]$XmlJar
)
$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$classes = Join-Path $root 'build\importer-checks'
$source = Join-Path $root 'app\src\main\java\cn\sanmajiao\xustschedule'
if (-not $Jdk) { throw 'Pass the JDK 17 directory as -Jdk or set JAVA_HOME.' }
if (-not $XmlJar) {
    if (-not $Sdk) { throw 'Pass the Android SDK directory as -Sdk or pass -XmlJar.' }
    $cmdlineTools = Join-Path $Sdk 'cmdline-tools'
    $XmlJar = Get-ChildItem -LiteralPath $cmdlineTools -Filter 'kxml2-*.jar' -Recurse -File -ErrorAction SilentlyContinue |
        Select-Object -First 1 -ExpandProperty FullName
}
if (-not $XmlJar -or -not (Test-Path -LiteralPath $XmlJar -PathType Leaf)) {
    throw 'Pass a KXML2 JAR containing org.xmlpull.v1 as -XmlJar.'
}
if (-not $JsonJar -or -not (Test-Path -LiteralPath $JsonJar -PathType Leaf)) {
    throw 'Pass an org.json JVM implementation as -JsonJar or set XUST_JSON_JAR.'
}
$javac = Join-Path $Jdk 'bin\javac.exe'
$java = Join-Path $Jdk 'bin\java.exe'
if (-not (Test-Path -LiteralPath $javac -PathType Leaf)) { throw 'Pass the JDK 17 directory as -Jdk.' }
New-Item -ItemType Directory -Path $classes -Force | Out-Null
$libs = "$JsonJar;$XmlJar"
$moduleNames = 'Schedule.java', 'Importer.java', 'SchoolProfile.java', 'XustSchoolProfile.java', 'PeriodTimes.java', 'TimetableWeek.java', 'PortalCapture.java', 'PortalJson.java', 'AppRelease.java', 'ExamSchedule.java', 'ExamGrid.java', 'ClassQuietSchedule.java', 'TimetableExporter.java', 'ScheduleWidgetModel.java'
$sources = @($moduleNames | ForEach-Object { Join-Path $source $_ })
$sources += Join-Path $PSScriptRoot 'ImporterChecks.java'
& $javac -encoding UTF-8 -cp $libs -d $classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Importer check compilation failed.' }
Push-Location $root
try {
    & $java -cp "$classes;$libs" cn.sanmajiao.xustschedule.ImporterChecks
    if ($LASTEXITCODE -ne 0) { throw 'Importer checks failed.' }
} finally {
    Pop-Location
}
