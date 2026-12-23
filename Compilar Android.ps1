# Execute no PowerShell 7 a partir da pasta do projeto.
[CmdletBinding()]
param(
    [switch] $SemRede,
    [switch] $ApenasDependencias,
    [switch] $Otimizado,
    [string] $PastaTemporaria = (Join-Path $env:LOCALAPPDATA 'RotinaDev')
)

$ErrorActionPreference = 'Stop'
$jdk = Join-Path $env:LOCALAPPDATA 'RotinaDev\jdk17.0.21_1'
if (-not $env:JAVA_HOME -and (Test-Path -LiteralPath "$jdk\bin\javac.exe")) {
    $env:JAVA_HOME = $jdk
}
if (-not $env:ANDROID_HOME) {
    foreach ($opcao in @("$env:LOCALAPPDATA\Android\Sdk", "$env:LOCALAPPDATA\RotinaDev\sdk")) {
        if (Test-Path -LiteralPath "$opcao\platforms\android-36\android.jar") {
            $env:ANDROID_HOME = $opcao
            break
        }
    }
}
if (-not $ApenasDependencias -and
        (-not $env:ANDROID_HOME -or -not (Test-Path -LiteralPath "$env:ANDROID_HOME\platforms\android-36\android.jar"))) {
    throw 'Configure ANDROID_HOME e instale a plataforma 36 e Build Tools 35.0.0 conforme o README.'
}

# O plugin do Android verifica o caminho antes de avaliar o build no Windows.
$base = [IO.Path]::GetFullPath($PastaTemporaria)
if ($base -match '[^\x00-\x7F]') { throw 'Indique -PastaTemporaria com um caminho sem acentos.' }
$trabalho = Join-Path $base ("rotina-" + [guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $trabalho -Force)
foreach ($arquivo in @('settings.gradle','build.gradle','gradle.properties','gradlew.bat','gradle')) {
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot $arquivo) -Destination $trabalho -Recurse
}
foreach ($modulo in @('core','android')) {
    $destino = Join-Path $trabalho $modulo
    [void](New-Item -ItemType Directory -Path $destino)
    Copy-Item -LiteralPath "$PSScriptRoot\$modulo\build.gradle","$PSScriptRoot\$modulo\src" -Destination $destino -Recurse
}
$parametros = @('--console=plain','--max-workers=1','-PcomAndroid=true')
if ($SemRede) { $parametros += '--offline' }
if ($ApenasDependencias) {
    $parametros += @(':android:dependencies','--configuration','debugRuntimeClasspath')
} else {
    $parametros += @(':core:test',':android:testDebugUnitTest',':android:lintDebug',':android:assembleDebug')
    if ($Otimizado) { $parametros += ':android:assembleEnsaio' }
}
Push-Location -LiteralPath $trabalho
try {
    & .\gradlew.bat @parametros
    if ($LASTEXITCODE -ne 0) { throw "Falha no Gradle. Confira os detalhes em $trabalho." }
    if (-not $ApenasDependencias) {
        $saida = "$PSScriptRoot\android\build"
        $pastas = @('outputs\apk\debug','reports','test-results')
        if ($Otimizado) { $pastas += 'outputs\apk\ensaio' }
        foreach ($pasta in $pastas) {
            [void](New-Item -ItemType Directory -Path "$saida\$pasta" -Force)
            Copy-Item -Path "$trabalho\android\build\$pasta\*" -Destination "$saida\$pasta" -Recurse -Force
        }
        Write-Output "APK de desenvolvimento em $saida\outputs\apk\debug\android-debug.apk"
        if ($Otimizado) { Write-Output "APK otimizado de teste em $saida\outputs\apk\ensaio\android-ensaio.apk" }
    }
} finally {
    Pop-Location
    Write-Output "Pasta de compilação local em $trabalho"
}
