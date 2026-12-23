@echo off
setlocal
cd /d "%~dp0"
set "ROTINA=%~dp0windows\dist\0.5.1\Rotina.exe"
if not exist "%ROTINA%" (
    echo Execute windows\Compilar.ps1 para gerar o pacote do Rotina.
    pause
    exit /b 1
)
start "" "%ROTINA%"
exit /b 0
