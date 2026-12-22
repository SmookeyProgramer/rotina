@echo off
setlocal
cd /d "%~dp0"
if exist "%LOCALAPPDATA%\RotinaDev\jdk17.0.21_1\bin\javaw.exe" set "JAVA_HOME=%LOCALAPPDATA%\RotinaDev\jdk17.0.21_1"
if not exist "%JAVA_HOME%\bin\javaw.exe" (
    echo Configure JAVA_HOME para o JDK 17 conforme o README.
    goto falha
)
set "LIB_ROTINA=%~dp0desktop\build\install\Rotina\lib"
if not exist "%LIB_ROTINA%\desktop-*.jar" (
    call "%~dp0gradlew.bat" :desktop:installDist
    if errorlevel 1 goto falha
)
start "" "%JAVA_HOME%\bin\javaw.exe" -Dfile.encoding=UTF-8 -Xmx128m --module-path "%LIB_ROTINA%" --add-modules javafx.controls,javafx.fxml -cp "%LIB_ROTINA%\*" br.com.rotina.desktop.Inicio
if errorlevel 1 goto falha
exit /b 0

:falha
pause
exit /b 1
