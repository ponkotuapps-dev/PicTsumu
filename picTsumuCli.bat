@echo off
setlocal
set "ARCH=%PROCESSOR_ARCHITECTURE%"
if defined PROCESSOR_ARCHITEW6432 set "ARCH=%PROCESSOR_ARCHITEW6432%"
if /I "%ARCH%"=="AMD64" (
    set "ARCH=x64"
) else if /I "%ARCH%"=="ARM64" (
    set "ARCH=arm64"
) else (
    echo Unsupported architecture: %ARCH% 1>&2
    exit /b 1
)
set "JAR=%~dp0picTsumuCli-windows-%ARCH%.jar"
if not exist "%JAR%" (
    echo Fat JAR not found: "%JAR%" 1>&2
    echo Build and deploy it with gradlew.bat deploy. 1>&2
    exit /b 1
)
java -jar "%JAR%" %*
exit /b %ERRORLEVEL%
