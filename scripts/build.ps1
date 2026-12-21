# Standalone NEMESIS Windows PowerShell build for GearVoice (zero HMG-API).
param(
    [string]$AndroidHome = $env:ANDROID_HOME,
    [string]$SignKey = ""
)

$ErrorActionPreference = "Stop"
$Root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path
$Version = "0.5.1"
$PkgId = "digilog.gear-voice"

if (-not $AndroidHome) {
    throw "Set ANDROID_HOME or pass -AndroidHome"
}
# The APK is signed with the Digilog-ELM author key. Its public certificate stays in the source tree: updates only
# install over an app signed with the same certificate, so never replace either.
if (-not $SignKey) { $SignKey = Join-Path $Root "keys\digilog-elm-author.key" }
$SignCert = Join-Path $Root "signing\digilog-elm.x509.pem"
if (-not (Test-Path $SignKey)) { throw "Digilog-ELM key missing: $SignKey (never generate a new key)" }

$BtDir = Get-ChildItem (Join-Path $AndroidHome "build-tools") | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
$PlatDir = Get-ChildItem (Join-Path $AndroidHome "platforms") | Sort-Object Name -Descending | Select-Object -First 1 -ExpandProperty FullName
$AndroidJar = Join-Path $PlatDir "android.jar"
$Aapt = Join-Path $BtDir "aapt.exe"
$ZipAlign = Join-Path $BtDir "zipalign.exe"
$D8Jar = Join-Path $BtDir "lib\d8.jar"
$ApkSignerJar = Join-Path $BtDir "lib\apksigner.jar"

$Build = Join-Path $Root "build"
$Dist = Join-Path $Root "dist"
if (Test-Path $Build) { Remove-Item $Build -Recurse -Force }
New-Item -ItemType Directory -Force -Path $Build, $Dist | Out-Null

function Write-LfFile([string]$Src, [string]$Dst) {
    New-Item -ItemType Directory -Force -Path (Split-Path $Dst -Parent) | Out-Null
    $txt = [System.IO.File]::ReadAllText($Src, [System.Text.UTF8Encoding]::new($false))
    $txt = $txt.Replace("`r`n", "`n").Replace("`r", "`n")
    [System.IO.File]::WriteAllText($Dst, $txt, [System.Text.UTF8Encoding]::new($false))
}

function Make-FatZip([string]$SrcDir, [string]$OutZip) {
    if (Test-Path $OutZip) { Remove-Item $OutZip -Force }
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    [System.IO.Compression.ZipFile]::CreateFromDirectory($SrcDir, $OutZip, [System.IO.Compression.CompressionLevel]::Optimal, $false)
}

# The app must never read or write a volume, nor the ambient light's brightness/mode
$banned = '(getStream|setStream|adjust|[gs]etMaster)[A-Za-z]*Volume *\(|"(set|get|adjust)[A-Za-z]*Volume"|setSMLConfiguration|setAmbientLight'
$hits = Get-ChildItem (Join-Path $Root "app\java"), (Join-Path $Root "svc\java") -Recurse -Filter "*.java" | Select-String -CaseSensitive -Pattern $banned
if ($hits) { $hits; throw "volume / brightness call found" }

$Sc = Join-Path $Build "svc-classes"
New-Item -ItemType Directory -Force -Path $Sc | Out-Null

$svcSrc = Get-ChildItem (Join-Path $Root "svc\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }
& javac --release 8 -encoding UTF-8 -Xlint:-options -nowarn -cp $AndroidJar -d $Sc @svcSrc
if ($LASTEXITCODE -ne 0) { throw "javac svc failed" }
& jar cf (Join-Path $Build "svc-input.jar") -C $Sc .

$Ns = Join-Path $Build "nemesis-pkg"
New-Item -ItemType Directory -Force -Path (Join-Path $Ns "app"), (Join-Path $Ns "svc"), (Join-Path $Ns "bin"), (Join-Path $Ns "scripts") | Out-Null
$SvcDexDir = Join-Path $Build "svc-dex"
New-Item -ItemType Directory -Force -Path $SvcDexDir | Out-Null
& java -Xmx1024M -cp $D8Jar com.android.tools.r8.D8 --release --min-api 19 --lib $AndroidJar --output $SvcDexDir (Join-Path $Build "svc-input.jar")
Make-FatZip $SvcDexDir (Join-Path $Ns "svc\gear-voice-svc.jar")

$Aw = Join-Path $Build "app"
New-Item -ItemType Directory -Force -Path (Join-Path $Aw "gen"), (Join-Path $Aw "classes"), (Join-Path $Aw "dex"), (Join-Path $Root "app\assets") | Out-Null
& $Aapt package -f -m -J (Join-Path $Aw "gen") -S (Join-Path $Root "app\res") -A (Join-Path $Root "app\assets") -M (Join-Path $Root "app\AndroidManifest.xml") -I $AndroidJar -F (Join-Path $Aw "base.apk")
$appSrc = @(Get-ChildItem (Join-Path $Root "app\java") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName }) + @(Get-ChildItem (Join-Path $Aw "gen") -Recurse -Filter "*.java" | ForEach-Object { $_.FullName })
& javac --release 8 -encoding UTF-8 -Xlint:-options -nowarn -cp $AndroidJar -d (Join-Path $Aw "classes") @appSrc
& jar cf (Join-Path $Aw "app-input.jar") -C (Join-Path $Aw "classes") .
& java -Xmx1024M -cp $D8Jar com.android.tools.r8.D8 --release --min-api 19 --lib $AndroidJar --output (Join-Path $Aw "dex") (Join-Path $Aw "app-input.jar")

Copy-Item (Join-Path $Aw "base.apk") (Join-Path $Aw "unsigned.apk") -Force
Add-Type -AssemblyName System.IO.Compression.FileSystem
$apkZip = [System.IO.Compression.ZipFile]::Open((Join-Path $Aw "unsigned.apk"), [System.IO.Compression.ZipArchiveMode]::Update)
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apkZip, (Join-Path $Aw "dex\classes.dex"), "classes.dex") | Out-Null
$apkZip.Dispose()

& $ZipAlign -f 4 (Join-Path $Aw "unsigned.apk") (Join-Path $Aw "aligned.apk")
$OutApk = Join-Path $Ns "app\GearVoice.apk"
$Pk8 = [System.IO.Path]::GetTempFileName() # never below $Root
try {
    [System.IO.File]::WriteAllBytes($Pk8, [System.Convert]::FromBase64String((Get-Content $SignKey -Raw)))
    & java -Xmx1024M -jar $ApkSignerJar sign --key $Pk8 --cert $SignCert --min-sdk-version 19 --v1-signing-enabled true --v1-signer-name DIGILOG --v2-signing-enabled false --v3-signing-enabled false --out $OutApk (Join-Path $Aw "aligned.apk")
    if ($LASTEXITCODE -ne 0) { throw "signing failed" }
} finally {
    Remove-Item $Pk8 -Force
}

$metaText = [System.IO.File]::ReadAllText((Join-Path $Root "nemesis\NEMESIS.data.in"), [System.Text.UTF8Encoding]::new($false)).Replace("@VERSION@", $Version).Replace("`r`n", "`n")
[System.IO.File]::WriteAllText((Join-Path $Ns "NEMESIS.data"), $metaText, [System.Text.UTF8Encoding]::new($false))
Copy-Item (Join-Path $Root "nemesis\icon.png") (Join-Path $Ns "icon.png") -Force
Write-LfFile (Join-Path $Root "nemesis\bin\run-svc.sh") (Join-Path $Ns "bin\run-svc.sh")
Write-LfFile (Join-Path $Root "nemesis\bin\open.sh") (Join-Path $Ns "bin\open.sh")
foreach ($s in @("preinstall.sh", "postinstall.sh", "preuninstall.sh")) {
    Write-LfFile (Join-Path $Root "nemesis\scripts\$s") (Join-Path $Ns "scripts\$s")
}

$NPkg = Join-Path $Dist "GearVoice-$Version-nemesis-package.zip"
Make-FatZip $Ns $NPkg

$St = Join-Path $Build "nemesis-usb"
New-Item -ItemType Directory -Force -Path (Join-Path $St "packages") | Out-Null
Copy-Item $NPkg (Join-Path $St "packages\$PkgId.zip") -Force
$usbMeta = "[nemesis]`nversion=1.0`ntype=install`npath=packages/$PkgId.zip`n"
[System.IO.File]::WriteAllText((Join-Path $St "NEMESIS.data"), $usbMeta, [System.Text.UTF8Encoding]::new($false))
Write-LfFile (Join-Path $Root "README_KO.txt") (Join-Path $St "README_KO.txt")
Write-LfFile (Join-Path $Root "README.txt") (Join-Path $St "README.txt")
$NZip = Join-Path $Dist "GearVoice-$Version-nemesis-usb.zip"
Make-FatZip $St $NZip

# The same package without the list icon, for a NEMESIS older than 1.17
$Ni = Join-Path $Build "noicon-pkg"
$Si = Join-Path $Build "noicon-usb"
Copy-Item $Ns $Ni -Recurse
Copy-Item $St $Si -Recurse
Remove-Item (Join-Path $Ni "icon.png")
$niMeta = ($metaText -replace '(?m)^favicon=.*\n', '') -replace '(?m)^version=1\.2$', 'version=1.1'
[System.IO.File]::WriteAllText((Join-Path $Ni "NEMESIS.data"), $niMeta, [System.Text.UTF8Encoding]::new($false))
Make-FatZip $Ni (Join-Path $Si "packages\$PkgId.zip")
$IZip = Join-Path $Dist "GearVoice-$Version-noicon-nemesis-usb.zip"
Make-FatZip $Si $IZip

$Rs = Join-Path $Build "recovery-usb"
New-Item -ItemType Directory -Force -Path $Rs | Out-Null
foreach ($f in @("NEMESIS.data", "NEMESIS.sh", "README_KO.txt")) {
    Write-LfFile (Join-Path $Root "recovery\$f") (Join-Path $Rs $f)
}
$RZip = Join-Path $Dist "GearVoice-$Version-recovery-usb.zip"
Make-FatZip $Rs $RZip

$Ht = Join-Path $Build "host-test-classes"
New-Item -ItemType Directory -Force -Path $Ht | Out-Null
& javac --release 8 -encoding UTF-8 -Xlint:-options -nowarn -cp "$Sc;$(Join-Path $Aw 'classes');$AndroidJar" -d $Ht (Join-Path $Root "tests\host\GearVoiceHostTest.java")
& java -cp "$Ht;$Sc;$(Join-Path $Aw 'classes');$AndroidJar" com.digilog.gearvoice.svc.GearVoiceHostTest
if ($LASTEXITCODE -ne 0) { throw "host tests failed" }

Write-Host "BUILD SUCCEEDED (v$Version standalone)"
Write-Host "  Package:  $NPkg"
Write-Host "  USB ZIP:  $NZip"
Write-Host "  No icon:  $IZip"
Write-Host "  Recovery: $RZip"
