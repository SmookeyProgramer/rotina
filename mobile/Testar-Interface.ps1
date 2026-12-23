# Ensaio de interface real (Views e Activity) sobre o Android simulado pelo Robolectric.
# As classes de teste ficam fora do APK e os bancos são criados pelo ambiente isolado.
[CmdletBinding()]
param([ValidateSet(26,34)][int[]]$Api=@(26,34),[switch]$SemRede,[switch]$Capturas)
$ErrorActionPreference='Stop'
$dev=Join-Path $env:LOCALAPPDATA 'RotinaDev'
$rust=Join-Path $dev 'rust'
$qa=Join-Path $dev 'mobile\qa'
$cache=if($env:GRADLE_USER_HOME){$env:GRADLE_USER_HOME}else{"$env:USERPROFILE\.gradle"}
$cache=Join-Path $cache 'caches\modules-2\files-2.1'
if(!$env:JAVA_HOME){$env:JAVA_HOME="$dev\jdk17.0.21_1"}
if(!$env:ANDROID_HOME){$env:ANDROID_HOME="$dev\sdk"}
if(Test-Path "$rust\bin\cargo.exe"){
    $env:PATH="$rust\lib\rustlib\x86_64-pc-windows-gnu\bin\self-contained;$rust\bin;$rust\mingw64\bin;$env:PATH"
    $env:CARGO_HOME="$rust\cargo-home"
    $env:CARGO_TARGET_DIR="$rust\target"
}
if(!$env:CARGO_TARGET_DIR){$env:CARGO_TARGET_DIR="$PSScriptRoot\target"}
$libs="$qa\libs-4.13"
[void](New-Item -ItemType Directory -Path $libs -Force)
$platforms=@{34='14-robolectric-10818077';26='8.0.0_r4-robolectric-r1'}
function Get-RotinaTestDependency([string]$Group,[string]$Name,[string]$Version,[string]$Ext='jar'){
    $file="$Name-$Version.$Ext"
    $output=if($Name -eq 'android-all'){Join-Path $qa $file}else{Join-Path $libs $file}
    if(!(Test-Path -LiteralPath $output)){
        $cached=Get-ChildItem "$cache\$Group\$Name\$Version\*\$file" -File -ErrorAction SilentlyContinue | Select-Object -First 1
        if($cached){
            Copy-Item -LiteralPath $cached.FullName -Destination $output
        } elseif($SemRede){throw "Falta a dependência de teste $file. Execute uma vez sem -SemRede."}
        else{
            $repo=if($Group.StartsWith('androidx.')){'https://dl.google.com/dl/android/maven2'}else{'https://repo.maven.apache.org/maven2'}
            $url="$repo/$($Group.Replace('.','/'))/$Name/$Version/$file"
            $expected=(curl.exe -fsSL "$url.sha1").Trim()
            curl.exe -fsSL --retry 2 -o "$output.download" $url
            if($LASTEXITCODE -or (Get-FileHash "$output.download" -Algorithm SHA1).Hash -ne $expected){throw "Verifique a origem de $file."}
            [IO.File]::Move("$output.download",$output)
        }
    }
    if($Ext -eq 'aar'){
        $zip=[IO.Compression.ZipFile]::OpenRead($output)
        try {[IO.Compression.ZipFileExtensions]::ExtractToFile($zip.GetEntry('classes.jar'),"$libs\$Name-$Version.jar",$true)}
        finally {$zip.Dispose()}
    }
}
foreach($sdk in (@(34)+$Api|Sort-Object -Descending -Unique)){
    Get-RotinaTestDependency org.robolectric android-all $platforms[$sdk]
}
foreach($name in 'annotations','junit','nativeruntime','pluginapi','plugins-maven-dependency-resolver','resources','robolectric','sandbox','shadowapi','shadows-framework','utils','utils-reflector'){
    Get-RotinaTestDependency org.robolectric $name '4.13'
}
foreach ($name in 'asm','asm-analysis','asm-commons','asm-tree','asm-util'){
    Get-RotinaTestDependency org.ow2.asm $name '9.7'
}
Get-RotinaTestDependency junit junit '4.13.2'
Get-RotinaTestDependency org.hamcrest hamcrest-core '1.3'
Get-RotinaTestDependency com.google.guava guava '31.1-jre'
Get-RotinaTestDependency com.google.guava failureaccess '1.0.1'
Get-RotinaTestDependency com.google.auto.value auto-value-annotations '1.11.0'
Get-RotinaTestDependency com.google.errorprone error_prone_annotation '2.19.1'
Get-RotinaTestDependency com.google.code.findbugs jsr305 '3.0.2'
Get-RotinaTestDependency javax.annotation javax.annotation-api '1.3.2'
Get-RotinaTestDependency javax.inject javax.inject '1'
Get-RotinaTestDependency org.bouncycastle bcprov-jdk18on '1.78.1'
Get-RotinaTestDependency org.conscrypt conscrypt-openjdk-uber '2.5.2'
Get-RotinaTestDependency com.almworks.sqlite4java sqlite4java '1.0.392'
Get-RotinaTestDependency com.ibm.icu icu4j '75.1'
Get-RotinaTestDependency androidx.test monitor '1.7.1' aar
Get-RotinaTestDependency androidx.test.espresso espresso-idling-resource '3.6.1' aar
if($Capturas){
    Get-RotinaTestDependency org.robolectric nativeruntime-dist-compat '1.0.12'
}
Push-Location -LiteralPath $PSScriptRoot
try{
    $options=@('--lib','--locked')
    if($SemRede){$options+='--offline'}
    & cargo.exe build @options
    if($LASTEXITCODE){throw 'Falha na compilação da biblioteca local da agenda.'}
    $classes="$qa\classes"
    [void](New-Item -ItemType Directory -Path $classes -Force)
    $java=(Get-ChildItem -LiteralPath '.\android' -Filter '*.java').FullName
    $jar="$qa\android-all-$($platforms[34]).jar"
    & "$env:JAVA_HOME\bin\javac.exe" -J-Xmx256m -encoding UTF-8 -proc:none -cp "$libs\*;$jar" -d $classes @java '.\tests\InterfaceTest.java'
    if($LASTEXITCODE){throw 'Falha ao compilar o ensaio da interface.'}
    foreach($sdk in $Api){
        Write-Output "Robolectric · Android API $sdk"
        $graphics=@()
        if($Capturas -and $sdk -eq 34){
            $folder=Join-Path $PSScriptRoot "dist\interface-api-$sdk"
            [void](New-Item -ItemType Directory -Path $folder -Force)
            $graphics=@('-Drobolectric.graphicsMode=NATIVE',"-Drotina.capturas=$folder")
        }
        & "$env:JAVA_HOME\bin\java.exe" -Xmx512m -XX:+UseSerialGC -XX:ActiveProcessorCount=2 '-Dfile.encoding=UTF-8' "-Djava.library.path=$env:CARGO_TARGET_DIR\debug" "-Drobolectric.enabledSdks=$sdk" "-Drobolectric.dependency.dir=$qa" '-Drobolectric.usePreinstrumentedJars=false' '-Drobolectric.offline=true' '-Drobolectric.sqliteMode=LEGACY' @graphics -cp "$classes;$libs\*;$jar" org.junit.runner.JUnitCore br.com.rotina.android.InterfaceTest
        if($LASTEXITCODE){throw "Falha no ensaio da API $sdk."}
    }
} finally { Pop-Location }
