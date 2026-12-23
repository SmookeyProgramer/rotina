# Verifica os artefatos locais da compilação. A extração administrativa não instala o produto.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidatePattern('^\d+\.\d+\.\d+$')][string]$Versao,
    [switch]$SomentePortatil
)
$ErrorActionPreference = 'Stop'
$destino = Join-Path $PSScriptRoot "dist\$Versao"
$executavel = Join-Path $destino 'Rotina.exe'
$portatil = Join-Path $destino 'Rotina-Windows-x64.zip'
$msi = Join-Path $destino "Rotina-$Versao.msi"
$sha = (Get-FileHash -LiteralPath $executavel -Algorithm SHA256).Hash
$relatorio = @("Rotina $Versao · Windows x64", "SHA256 Rotina.exe  $sha")

$zip = [IO.Compression.ZipFile]::OpenRead($portatil)
try {
    if ($zip.Entries.Count -ne 1 -or $zip.Entries[0].FullName -cne 'Rotina.exe') {
        throw 'O ZIP deve conter somente Rotina.exe na raiz.'
    }
    $stream = $zip.Entries[0].Open()
    try {
        if ((Get-FileHash -InputStream $stream -Algorithm SHA256).Hash -ne $sha) {
            throw 'O executável do ZIP difere do original.'
        }
    } finally { $stream.Dispose() }
} finally { $zip.Dispose() }
$relatorio += "SHA256 Rotina-Windows-x64.zip  $((Get-FileHash -LiteralPath $portatil).Hash)"
$relatorio += 'O conteúdo do ZIP confere com o executável portátil.'

function Test-RotinaMsi {
    $instalador = New-Object -ComObject WindowsInstaller.Installer
    $banco = $instalador.OpenDatabase($msi, 0)
    $versoes = $banco.OpenView("SELECT Value FROM Property WHERE Property='ProductVersion'")
    $versoes.Execute()
    if ($versoes.Fetch().StringData(1) -ne $Versao) { throw 'Versão incorreta no MSI.' }
    $atalhos = $banco.OpenView('SELECT Directory_, Target FROM Shortcut')
    $atalhos.Execute()
    $pastas = @()
    while ($linha = $atalhos.Fetch()) {
        if ($linha.StringData(2) -ne '[#RotinaExe]') { throw 'Destino de atalho incorreto no MSI.' }
        $pastas += $linha.StringData(1)
    }
    if (Compare-Object @('DesktopFolder','ProgramMenuFolder') $pastas) {
        throw 'Confira os atalhos do menu Iniciar e da área de trabalho no MSI.'
    }
}

$ensaio = Join-Path $destino ("ensaio-" + (Get-Date -Format 'yyyyMMdd-HHmmss-fff'))
$temp = [IO.Path]::GetTempPath()
$trabalho = Join-Path $temp ("Rotina-verificacao-" + [guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $trabalho)
$pathOriginal = $env:PATH
$erroOriginal = $env:ROTINA_ERRO
try {
    if (!$SomentePortatil) {
        Test-RotinaMsi
        $argsMsi = @('/a', ('"'+$msi+'"'), '/qn', '/norestart', ('TARGETDIR="'+$trabalho+'"'),
            '/L*v', ('"'+$trabalho+'\extracao.log"'))
        $extracao = Start-Process -FilePath "$env:SystemRoot\System32\msiexec.exe" -ArgumentList $argsMsi -WindowStyle Hidden -PassThru
        if (!$extracao.WaitForExit(60000) -or $extracao.ExitCode -ne 0) {
            throw "Falha na extração administrativa. Consulte $trabalho\extracao.log"
        }
        $executavel = Join-Path $trabalho 'Rotina Desktop\Rotina.exe'
        if ((Get-FileHash -LiteralPath $executavel -Algorithm SHA256).Hash -ne $sha) {
            throw 'O executável extraído do MSI difere do portátil.'
        }
        $relatorio += "SHA256 Rotina-$Versao.msi  $((Get-FileHash -LiteralPath $msi).Hash)"
        $relatorio += 'Versão, definições dos dois atalhos e executável extraído do MSI conferidos. Sem instalação.'
    }
    $env:PATH = "$env:SystemRoot\System32;$env:SystemRoot"
    $env:ROTINA_ERRO = "$ensaio.log"
    $proc = Start-Process -FilePath $executavel -ArgumentList @('--ensaio', ('"'+$ensaio+'"')) -WorkingDirectory $trabalho -WindowStyle Hidden -PassThru
    if (!$proc.WaitForExit(90000) -or $proc.ExitCode -ne 0) {
        throw "Falha no ensaio de interface. Confira $ensaio.log"
    }
    foreach ($i in 0..11) {
        $arquivo = Join-Path $ensaio ('Tela-{0:00}.png' -f $i)
        $cabecalho = Get-Content -LiteralPath $arquivo -AsByteStream -TotalCount 8
        if ([BitConverter]::ToString($cabecalho) -ne '89-50-4E-47-0D-0A-1A-0A') {
            throw "Captura inválida em $arquivo."
        }
    }
    foreach ($nome in 'DIA.pdf','SEMANA.pdf') {
        $pdf = [Text.Encoding]::ASCII.GetString([IO.File]::ReadAllBytes((Join-Path $ensaio $nome)))
        if (!$pdf.StartsWith('%PDF-') -or !$pdf.TrimEnd().EndsWith('%%EOF') -or $pdf -notmatch '/Type\s*/Page\b') {
            throw "Documento incompleto em $nome."
        }
    }
    if ((Get-Item -LiteralPath "$ensaio\rotina.db").Length -eq 0) { throw 'Agenda de ensaio vazia.' }
    $relatorio += 'Ensaio com agenda fictícia e PATH restrito ao Windows. Doze capturas PNG e PDFs do dia e da semana verificados.'
    $relatorio | Set-Content -LiteralPath "$ensaio\Verificacao.txt" -Encoding utf8
    Write-Output "Pacotes verificados. Ensaio em $ensaio"
} finally {
    $env:PATH = $pathOriginal
    $env:ROTINA_ERRO = $erroOriginal
}

# Só a pasta temporária criada nesta execução bem-sucedida pode ser removida.
$local = Get-Item -LiteralPath $trabalho
if ($local.FullName -eq $trabalho -and $local.Parent.FullName -eq [IO.Path]::TrimEndingDirectorySeparator($temp) -and
    $local.Name -match '^Rotina-verificacao-[0-9a-f]{32}$' -and !$local.LinkType) {
    Remove-Item -LiteralPath $local.FullName -Recurse -Force
}
