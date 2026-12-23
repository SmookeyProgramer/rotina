# PowerShell 7. Gera um APK local de ensaio com o certificado de desenvolvimento já existente.
[CmdletBinding()]
param(
    [switch]$SemRede,
    [switch]$SoRust,
    [switch]$SoInterface,
    [string]$Chave = "$env:USERPROFILE\.android\debug.keystore",
    [string]$Ndk = $env:ANDROID_NDK_HOME
)
$ErrorActionPreference='Stop'
$dev=Join-Path $env:LOCALAPPDATA 'RotinaDev'
$rust=Join-Path $dev 'rust'
if (Test-Path "$rust\bin\cargo.exe") {
    $env:PATH="$rust\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$rust\bin;$rust\mingw64\bin;$env:PATH"
    $env:CARGO_HOME="$rust\cargo-home"
    $env:CARGO_TARGET_DIR="$rust\target"
}
if (!$env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR="$PSScriptRoot\target" }
if (!$env:JAVA_HOME) { $env:JAVA_HOME="$dev\jdk17.0.21_1" }
if (!$env:ANDROID_HOME) { $env:ANDROID_HOME="$dev\sdk" }
if (!$Ndk) {
    $Ndk="$env:ANDROID_HOME\ndk\28.2.13676358"
    if (!(Test-Path $Ndk)) { $Ndk="$dev\mobile\android-ndk-r28c" }
}
$llvm="$Ndk\toolchains\llvm\prebuilt\windows-x86_64\bin"
$buildTools="$env:ANDROID_HOME\build-tools\35.0.0"
$android="$env:ANDROID_HOME\platforms\android-36\android.jar"
$env:PATH="$env:JAVA_HOME\bin;$buildTools;$env:PATH"
$env:CARGO_BUILD_JOBS='2'
$targets=@(
    @('arm64-v8a','aarch64-linux-android','aarch64-linux-android'),
    @('armeabi-v7a','armv7-linux-androideabi','armv7a-linux-androideabi'),
    @('x86_64','x86_64-linux-android','x86_64-linux-android')
)
function Assert-RotinaBuild([string]$Step) {
    if ($LASTEXITCODE -ne 0) { throw "Falha em $Step (código $LASTEXITCODE)." }
}
Push-Location -LiteralPath $PSScriptRoot
try {
    $work=Join-Path $dev ("mobile\build-"+[guid]::NewGuid().ToString('N'))
    [void](New-Item -ItemType Directory -Path $work -Force)
    if (!$SoInterface) {
        if (!(Test-Path "$llvm\clang.exe")) { throw 'Configure ANDROID_NDK_HOME para o Android NDK r28c.' }
        $flags=@('--locked')
        if ($SemRede) { $flags+='--offline' }
        & cargo.exe test --lib @flags
        Assert-RotinaBuild 'testes Rust'
        foreach ($item in $targets) {
            $abi,$target,$cc=$item
            $key=$target.Replace('-','_')
            $prefix="CARGO_TARGET_$($key.ToUpperInvariant())"
            Set-Item "env:CC_$key" "$llvm\clang.exe"
            Set-Item "env:AR_$key" "$llvm\llvm-ar.exe"
            Set-Item "env:CFLAGS_$key" "--target=$($cc)26"
            Set-Item "env:$($prefix)_LINKER" "$llvm\clang.exe"
            Set-Item "env:$($prefix)_RUSTFLAGS" "-C link-arg=--target=$($cc)26 -C link-arg=-Wl,-z,max-page-size=16384"
            & cargo.exe build --release --target $target @flags
            Assert-RotinaBuild "compilação de $abi"
            $so="$env:CARGO_TARGET_DIR\$target\release\librotina.so"
            $symbols=& "$llvm\llvm-readelf.exe" --dyn-syms --wide $so
            Assert-RotinaBuild "símbolos de $abi"
            if (!($symbols -match 'Java_br_com_rotina_android_RotinaActivity_dispatch')) { throw "JNI ausente em $abi" }
            $loads=& "$llvm\llvm-readelf.exe" --program-headers --wide $so | Where-Object {$_ -match '^\s*LOAD\s'}
            if (!$loads -or ($loads | Where-Object { [Convert]::ToInt64(($_.Trim() -split '\s+')[-1],16) -lt 16384 })) { throw "Alinhamento ELF incorreto em $abi" }
            Write-Output "JNI e alinhamento ELF de $abi conferidos."
            [void](New-Item -ItemType Directory -Path "$work\lib\$abi" -Force)
            Copy-Item -LiteralPath $so -Destination "$work\lib\$abi\librotina.so"
        }
    }
    if (!$SoRust) {
        if (!(Test-Path -LiteralPath $android)) { throw 'Plataforma Android 36 ausente.' }
        [void](New-Item -ItemType Directory -Path "$work\classes","$work\dex")
        Copy-Item -LiteralPath '.\android','.\res','.\AndroidManifest.xml' -Destination $work -Recurse
        $sources=(Get-ChildItem -LiteralPath "$work\android" -Filter '*.java').FullName
        & javac.exe -encoding UTF-8 -source 1.8 -target 1.8 -bootclasspath "$buildTools\core-lambda-stubs.jar;$android" -d "$work\classes" @sources
        Assert-RotinaBuild 'adaptador Android'
        & jar.exe cf "$work\bridge.jar" -C "$work\classes" .
        Assert-RotinaBuild 'classes da interface'
        & d8.bat --release --min-api 26 --lib $android --output "$work\dex" "$work\bridge.jar"
        Assert-RotinaBuild 'DEX'
        & aapt2.exe compile --dir "$work\res" -o "$work\recursos.zip"
        Assert-RotinaBuild 'recursos'
        & aapt2.exe link -I $android --manifest "$work\AndroidManifest.xml" -o "$work\raw.apk" "$work\recursos.zip"
        Assert-RotinaBuild 'manifesto'
        if (!$SoInterface) {
            if (!(Test-Path -LiteralPath $Chave)) {throw 'Indique o certificado de desenvolvimento com -Chave.'}
            $apk=[IO.Compression.ZipFile]::Open("$work\raw.apk",'Update')
            try {
                [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk,"$work\dex\classes.dex",'classes.dex')
                foreach ($item in $targets) {
                    $path="lib/$($item[0])/librotina.so"
                    [void][IO.Compression.ZipFileExtensions]::CreateEntryFromFile($apk,"$work/$path",$path)
                }
            } finally { $apk.Dispose() }
            & zipalign.exe -P 16 -f 4 "$work\raw.apk" "$work\aligned.apk"
            Assert-RotinaBuild 'alinhamento do APK'
            & apksigner.bat sign --ks $Chave --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$work\Rotina.apk" "$work\aligned.apk"
            Assert-RotinaBuild 'assinatura local'
            & apksigner.bat verify --verbose --print-certs "$work\Rotina.apk"
            Assert-RotinaBuild 'verificação do certificado'
            & zipalign.exe -c -P 16 4 "$work\Rotina.apk"
            Assert-RotinaBuild 'verificação do APK'
            $info=& aapt2.exe dump badging "$work\Rotina.apk"
            Assert-RotinaBuild 'metadados do APK'
            if (!($info -match "package: name='br.com.rotina.android' versionCode='8'") -or
                !($info -match 'launchable-activity:.*RotinaActivity') -or ($info -match 'uses-permission:')) {throw 'Manifesto inesperado.'}
            $output=Join-Path $PSScriptRoot 'dist'
            [void](New-Item -ItemType Directory -Path $output -Force)
            $final=Join-Path $output 'Rotina-Android-Rust-0.7.0.apk'
            Copy-Item -LiteralPath "$work\Rotina.apk" -Destination $final -Force
            (Get-FileHash -LiteralPath $final).Hash | Set-Content "$final.sha256" -Encoding ascii
            Write-Output "APK de ensaio em $final"
        }
    }
} finally {
    Pop-Location
    Write-Output "Arquivos intermediários em $work"
}
