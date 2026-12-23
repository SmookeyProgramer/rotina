# PowerShell 7 no Windows x64. O aplicativo empacotado usa apenas as bibliotecas do Windows.
[CmdletBinding()]
param([switch]$SemRede,[switch]$SomentePortatil,[switch]$Verificar)
$ErrorActionPreference='Stop'
$dev=Join-Path $env:LOCALAPPDATA 'RotinaDev'
$rust=Join-Path $dev 'rust'
if(Test-Path -LiteralPath "$rust\bin\cargo.exe"){
    $env:CARGO_HOME="$rust\cargo-home"
    $env:CARGO_TARGET_DIR="$rust\target"
    $env:PATH="$rust\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$rust\bin;$rust\mingw64\bin;$env:PATH"
}
$env:PATH="$env:PATH;$dev\wix314"
$env:CARGO_BUILD_JOBS=2
Push-Location -LiteralPath $PSScriptRoot
try {
    $opcoes = @('--release','--locked')
    if ($SemRede) { $opcoes += '--offline' }
    if($Verificar -and (Get-Printer -Name 'Microsoft Print to PDF' -ErrorAction SilentlyContinue)){
        & cargo.exe test @opcoes -- --include-ignored
    } else {
        & cargo.exe test @opcoes
    }
    if($LASTEXITCODE){throw 'Falha nos testes do Rust.'}
    & cargo.exe build @opcoes
    if($LASTEXITCODE){throw 'Falha ao compilar o Rotina.'}
    $versao = (Select-String -Path Cargo.toml -Pattern '^version = "([^"]+)"').Matches[0].Groups[1].Value
    $destino = Join-Path $PSScriptRoot "dist\$versao"
    $alvo = if($env:CARGO_TARGET_DIR){$env:CARGO_TARGET_DIR}else{Join-Path $PSScriptRoot 'target'}
    [void](New-Item -ItemType Directory -Force -Path $destino)
    $bin=Join-Path $destino 'Rotina.exe'
    Copy-Item -LiteralPath "$alvo\release\rotina.exe" -Destination $bin -Force
    Compress-Archive -LiteralPath $bin -DestinationPath "$destino\Rotina-Windows-x64.zip" -Force
    if(!$SomentePortatil){
        & candle.exe -nologo -arch x64 "-dVersao=$versao" "-dBinario=$bin" -out "$alvo\Rotina.wixobj" Rotina.wxs
        if($LASTEXITCODE){throw 'Falha ao ler a configuração do instalador.'}
        & light.exe -nologo -spdb -out "$destino\Rotina-$versao.msi" "$alvo\Rotina.wixobj"
        if($LASTEXITCODE){throw 'Falha ao criar o instalador MSI.'}
    }
    if($Verificar){
        & "$PSScriptRoot\Verificar-Pacotes.ps1" -Versao $versao -SomentePortatil:$SomentePortatil
    }
    Write-Output "Executável em $bin"
} finally {Pop-Location}
