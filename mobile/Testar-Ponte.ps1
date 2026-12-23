# Ensaio de integração da biblioteca JNI com a JVM local, sem usar a agenda pessoal.
$ErrorActionPreference='Stop'
$dev=Join-Path $env:LOCALAPPDATA 'RotinaDev'
$rust="$dev\rust"
if (Test-Path "$rust\bin\cargo.exe") {
    $env:PATH="$rust\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$rust\bin;$rust\mingw64\bin;$env:PATH"
    $env:CARGO_HOME="$rust\cargo-home"
    $env:CARGO_TARGET_DIR="$rust\target"
}
if (!$env:CARGO_TARGET_DIR){$env:CARGO_TARGET_DIR="$PSScriptRoot\target"}
if (!$env:JAVA_HOME){$env:JAVA_HOME="$dev\jdk17.0.21_1"}
$work=Join-Path $dev ("mobile\jni-"+[guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $work -Force)
Push-Location -LiteralPath $PSScriptRoot
try {
    & cargo.exe build --lib --locked --offline
    if($LASTEXITCODE){throw 'Erro na compilação local da biblioteca Rust.'}
    & "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -d $work '.\tests\RotinaActivity.java'
    if($LASTEXITCODE){throw 'Erro ao compilar o ensaio da ponte.'}
    foreach($etapa in 1,2){
        $opcoes=@('-cp',$work,'br.com.rotina.android.RotinaActivity',"$env:CARGO_TARGET_DIR\debug\rotina.dll",$work)
        if($etapa -eq 2){$opcoes+='reabrir'}
        & "$env:JAVA_HOME\bin\java.exe" @opcoes
        if($LASTEXITCODE){throw "Falha no ensaio JNI $etapa."}
    }
    Write-Output "Ensaio fictício em $work"
} finally { Pop-Location }
