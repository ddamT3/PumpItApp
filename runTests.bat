@echo off
setlocal EnableExtensions
pushd "%~dp0" || exit /b 1
powershell.exe -NoProfile -File "%~dp0runTests.ps1" %*
set "RC=%ERRORLEVEL%"
popd
exit /b %RC%
