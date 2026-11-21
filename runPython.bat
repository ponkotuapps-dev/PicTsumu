@echo off
setlocal
set "PYTHON=%~dp0.venv\Scripts\python.exe"
if not exist "%PYTHON%" (
    echo Python not found: "%PYTHON%" 1>&2
    echo See docs\BuildOnWindows.md for setup. 1>&2
    exit /b 1
)
"%PYTHON%" %*
exit /b %ERRORLEVEL%
