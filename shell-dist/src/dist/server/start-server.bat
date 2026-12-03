@echo off
chcp 65001 >nul <nul
rem Запуск сервера Shell з цієї папки. Зупинка - Ctrl+C.
rem Ключі передаються серверу, наприклад: start-server.bat --list-users
setlocal
cd /d "%~dp0"
call :check_java || goto :end
java -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -jar shell-server.jar %*
:end
echo.
pause
exit /b

:check_java
where java >nul 2>nul <nul
if errorlevel 1 (
    echo Не знайдено Java. Встановіть Java 21 або новішу, наприклад Eclipse Temurin 21, і запустіть знову.
    exit /b 1
)
set "JAVA_VERSION="
set "JAVA_MAJOR="
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^<nul ^| findstr /i "version"') do set "JAVA_VERSION=%%~v"
for /f "delims=.-+" %%m in ("%JAVA_VERSION%") do set "JAVA_MAJOR=%%m"
if not defined JAVA_MAJOR exit /b 0
if %JAVA_MAJOR% LSS 21 (
    echo Потрібна Java 21 або новіша, а знайдено %JAVA_VERSION%.
    exit /b 1
)
exit /b 0
