@echo off
rem Run once with a network. Downloads into .runtime, builds, tests and creates the demo data.
setlocal
cd /d "%~dp0"
call "%~dp0scripts\folder.bat" || exit /b 1
call "%~dp0scripts\jdk.bat" || exit /b 1
call "%~dp0scripts\not-running.bat" || exit /b 1
set "MAVEN_USER_HOME=%CD%\.runtime\m2home"
call "%~dp0mvnw.cmd" -B clean verify || exit /b 1
"%JAVA%" -jar target\sms.jar init || exit /b 1
docker info >nul 2>&1 || goto :done
"%JAVA%" -jar target\sms.jar env || exit /b 1
docker compose pull || exit /b 1
:done
echo Setup finished. Start the app with run.bat
exit /b 0
