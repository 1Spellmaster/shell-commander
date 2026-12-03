@echo off
chcp 65001 >nul <nul
rem Запуск клієнта Shell з цієї папки; адреса й порт сервера - у client.properties або у вікні входу.
setlocal
cd /d "%~dp0"
where javaw >nul 2>nul <nul
if errorlevel 1 (
    echo Не знайдено Java. Встановіть Java 21 або новішу, наприклад Eclipse Temurin 21, і запустіть знову.
    pause
    exit /b 1
)
set "JAVA_VERSION="
set "JAVA_MAJOR="
for /f "tokens=3" %%v in ('java -version 2^>^&1 ^<nul ^| findstr /i "version"') do set "JAVA_VERSION=%%~v"
for /f "delims=.-+" %%m in ("%JAVA_VERSION%") do set "JAVA_MAJOR=%%m"
if defined JAVA_MAJOR if %JAVA_MAJOR% LSS 21 (
    echo Потрібна Java 21 або новіша, а знайдено %JAVA_VERSION%.
    pause
    exit /b 1
)
start "Shell" javaw -jar shell-client.jar %*
