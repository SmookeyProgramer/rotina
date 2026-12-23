# Confere o pacote final sem instalar nem conectar dispositivos.
[CmdletBinding()]
param(
    [string]$Apk = "$PSScriptRoot\dist\Rotina-Android-Rust-0.6.0.apk",
    [string]$Anterior = "",
    [string]$Ndk = $env:ANDROID_NDK_HOME
)
$ErrorActionPreference='Stop'
$dev=Join-Path $env:LOCALAPPDATA 'RotinaDev'
if (!$env:JAVA_HOME) { $env:JAVA_HOME="$dev\jdk17.0.21_1" }
if (!$env:ANDROID_HOME) { $env:ANDROID_HOME="$dev\sdk" }
if (!$Ndk) {
    $Ndk="$env:ANDROID_HOME\ndk\28.2.13676358"
    if (!(Test-Path $Ndk)) { $Ndk="$dev\mobile\android-ndk-r28c" }
}
$llvm="$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin"
$tools="$env:ANDROID_HOME\build-tools\35.0.0"
$env:PATH="$env:JAVA_HOME\bin;$tools;$env:PATH"
$Apk=(Resolve-Path -LiteralPath $Apk).Path
$work=Join-Path $dev ("mobile\conferencia-"+[guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $work -Force)
function Get-RotinaCertificate([string]$Path) {
    $result=& apksigner.bat verify --print-certs $Path
    if ($LASTEXITCODE) { throw 'O APK não passou na verificação de assinatura.' }
    $digest=$result | Select-String 'Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})'
    if (!$digest) { throw 'Certificado de assinatura ausente.' }
    return $digest.Matches[0].Groups[1].Value
}
$hash=(Get-FileHash -LiteralPath $Apk).Hash
if ($hash -ne (Get-Content -LiteralPath "$Apk.sha256" -Raw).Trim()) { throw 'Hash diferente do registrado no empacotamento.' }
$report=@("Rotina Android 0.6.0 · APK local de ensaio","SHA-256 $hash")
$certificate=Get-RotinaCertificate $Apk
$report+='Assinatura verificada.'
if ($Anterior -and (Test-Path -LiteralPath $Anterior)) {
    $old=(Resolve-Path -LiteralPath $Anterior).Path
    if ((Get-RotinaCertificate $old) -ne $certificate) { throw 'O certificado é diferente do APK anterior. Preserve o aplicativo instalado.' }
    $legacy=& aapt2.exe dump badging $old
    $packageLine=$legacy | Select-String "^package: name='br.com.rotina.android' versionCode='(\d+)'"
    if ($LASTEXITCODE -or !$packageLine -or [int]$packageLine.Matches[0].Groups[1].Value -ge 7) { throw 'O APK de referência deve ser uma versão anterior do Rotina.' }
    $report+='Identificador e certificado conferem com o APK de referência.'
}
$info=& aapt2.exe dump badging $Apk
if ($LASTEXITCODE -or !($info -match "package: name='br.com.rotina.android' versionCode='7'") -or
    !($info -match 'launchable-activity:.*RotinaActivity') -or ($info -match '^uses-permission')) { throw 'Revise o manifesto do APK.' }
$report+=$info | Where-Object {$_ -match '^(package:|sdkVersion:|targetSdkVersion:|native-code:|launchable-activity:|minSdkVersion:)'}
& zipalign.exe -c -P 16 4 $Apk
if ($LASTEXITCODE) { throw 'Alinhamento ZIP inválido.' }
$zip=[IO.Compression.ZipFile]::OpenRead($Apk)
try {
    $abis=@{'arm64-v8a'='AArch64';'armeabi-v7a'='ARM';'x86_64'='X86-64'}
    if (@($zip.Entries | Where-Object { $_.FullName -like 'lib/*' }).Count -ne 3) {throw 'Quantidade inesperada de bibliotecas.'}
    $dex=$zip.GetEntry('classes.dex')
    if (!$dex) { throw 'Adaptador Android ausente.' }
    $br=[IO.BinaryReader]::new($dex.Open())
    try { $strings=[Text.Encoding]::ASCII.GetString($br.ReadBytes($dex.Length)) }
    finally { $br.Dispose() }
    if ($strings -notmatch 'Lbr/com/rotina/android/RotinaActivity;' -or $strings -notmatch 'dispatch' -or
        $strings -match 'Lbr/com/rotina/(core/|android/telas/)') { throw 'Adaptador Android inesperado.' }
    foreach ($abi in $abis.Keys | Sort-Object) {
        $entry=$zip.GetEntry("lib/$abi/librotina.so")
        if (!$entry) { throw "Biblioteca ausente para $abi." }
        $path=Join-Path $work "$abi.so"
        [IO.Compression.ZipFileExtensions]::ExtractToFile($entry,$path)
        $elf=& "$llvm\llvm-readelf.exe" --file-header --program-headers --dyn-syms --dynamic --wide $path
        if ($LASTEXITCODE -or !($elf -match "Machine:.*$($abis[$abi])") -or !($elf -match 'Java_br_com_rotina_android_RotinaActivity_dispatch')) { throw "Verifique o ponto de entrada em $abi." }
        $loads=@($elf | Where-Object {$_ -match '^\s*LOAD\s'})
        if (!$loads.Count -or ($loads | Where-Object { [Convert]::ToInt64(($_.Trim() -split '\s+')[-1],16) -lt 16384 })) {throw "Alinhamento ELF inválido para $abi."}
        $libraries=($elf | Where-Object {$_ -match '\(NEEDED\)'} | ForEach-Object {($_ -split '\[|\]')[-2]})
        if ($libraries | Where-Object {$_ -notin @('libc.so','libdl.so','libm.so','liblog.so','libandroid.so')}) {throw "Dependência nativa inesperada em $abi."}
        $report+="$abi · $($entry.Length) bytes · JNI confirmado · ELF alinhado a 16 KiB · $($libraries -join ', ')"
    }
} finally { $zip.Dispose() }
$report+='Sem permissões solicitadas no manifesto. O ensaio não instala o aplicativo nem valida o hardware.'
$report | Set-Content -LiteralPath (Join-Path (Split-Path -Parent $Apk) 'Verificacao.txt') -Encoding utf8
$report
