$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'
[Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
Set-Location -LiteralPath $PSScriptRoot
$tools = Join-Path $PSScriptRoot '.tools'
$gradleVer = '9.2.1'
$javaVer = 21

# Cek versi dari file "release" di folder JDK
function Test-Jdk($dir) {
    if (-not $dir) { return $false }
    $rel = Join-Path $dir 'release'
    if (-not (Test-Path -LiteralPath (Join-Path $dir 'bin\javac.exe'))) { return $false }
    if (-not (Test-Path -LiteralPath $rel)) { return $false }
    return [bool](Select-String -LiteralPath $rel -Pattern "^JAVA_VERSION=`"$javaVer[\.`"]" -Quiet)
}

function Find-Jdk {
    $list = @($env:JAVA_HOME)
    $cmd = Get-Command javac.exe -ErrorAction SilentlyContinue
    if ($cmd) { $list += Split-Path (Split-Path $cmd.Source) }
    $roots = @(
        "$env:ProgramFiles\Java", "$env:ProgramFiles\Eclipse Adoptium", "$env:ProgramFiles\Microsoft",
        "$env:ProgramFiles\Zulu", "$env:ProgramFiles\Amazon Corretto", "$env:ProgramFiles\BellSoft",
        "$env:USERPROFILE\.jdks", "$env:USERPROFILE\.gradle\jdks", $tools
    )
    foreach ($r in $roots) {
        if (Test-Path -LiteralPath $r) {
            $list += Get-ChildItem -LiteralPath $r -Directory | ForEach-Object { $_.FullName }
        }
    }
    foreach ($d in $list) { if (Test-Jdk $d) { return $d } }
    return $null
}

try {
    New-Item -ItemType Directory -Force -Path $tools | Out-Null

    Write-Host "[1/3] Mencari Java $javaVer..." -ForegroundColor Cyan
    $jdk = Find-Jdk
    if (-not $jdk) {
        Write-Host "Tidak ketemu. Mengunduh JDK $javaVer portable (sekali saja)..."
        $zip = Join-Path $tools 'jdk.zip'
        $arch = if ($env:PROCESSOR_ARCHITECTURE -eq 'ARM64') { 'aarch64' } else { 'x64' }
        Invoke-WebRequest -UseBasicParsing -OutFile $zip -Uri "https://api.adoptium.net/v3/binary/latest/$javaVer/ga/windows/$arch/jdk/hotspot/normal/eclipse"
        Expand-Archive -LiteralPath $zip -DestinationPath $tools -Force
        Remove-Item -LiteralPath $zip
        $jdk = Find-Jdk
        if (-not $jdk) { throw "JDK $javaVer gagal disiapkan." }
    }
    Write-Host "Pakai Java: $jdk" -ForegroundColor Green
    $env:JAVA_HOME = $jdk
    $env:Path = "$jdk\bin;$env:Path"

    Write-Host "[2/3] Menyiapkan Gradle $gradleVer..." -ForegroundColor Cyan
    $gradle = Join-Path $tools "gradle-$gradleVer\bin\gradle.bat"
    if (-not (Test-Path -LiteralPath $gradle)) {
        $zip = Join-Path $tools 'gradle.zip'
        Invoke-WebRequest -UseBasicParsing -OutFile $zip -Uri "https://services.gradle.org/distributions/gradle-$gradleVer-bin.zip"
        Expand-Archive -LiteralPath $zip -DestinationPath $tools -Force
        Remove-Item -LiteralPath $zip
    }

    Write-Host "[3/3] Build jar (pertama kali bisa lama)..." -ForegroundColor Cyan
    $ErrorActionPreference = 'Continue'
    & $gradle build --no-daemon 2>&1 | ForEach-Object { "$_" } | Tee-Object -FilePath build-log.txt
    if ($LASTEXITCODE -ne 0) { throw "Build gagal. Kirim isi build-log.txt." }

    New-Item -ItemType Directory -Force -Path HASIL | Out-Null
    Get-ChildItem build\libs\*.jar | Where-Object { $_.Name -notlike '*-sources.jar' } | Copy-Item -Destination HASIL -Force
    Write-Host "SELESAI! Jar ada di folder HASIL." -ForegroundColor Green
    Start-Process explorer.exe (Join-Path $PSScriptRoot 'HASIL')
} catch {
    Write-Host "ERROR: $($_.Exception.Message)" -ForegroundColor Red
}
