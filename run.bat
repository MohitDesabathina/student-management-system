@echo off
setlocal
cd /d "%~dp0"
if not "%~1"=="" if /i not "%~1"=="full" goto :usage
call "%~dp0scripts\jdk.bat" || exit /b 1
if not exist target\sms.jar goto :nobuild
if /i "%~1"=="full" goto :full
if not defined SMS_RUNTIME_DIR if exist ".runtime\schema3\data\sms.mv.db" set "SMS_RUNTIME_DIR=%CD%\.runtime\schema3"
"%JAVA%" -Xmx512m -jar target\sms.jar serve
exit /b %ERRORLEVEL%
:full
rem SMS_DB_URL, SMS_DB_USER and SMS_DB_PASSWORD use any MySQL 8.4; without them Docker provides one.
if defined SMS_DB_URL goto :fullserve
call "%~dp0scripts\mysql-up.bat" || exit /b 1
set "SMS_DB_URL=jdbc:mysql://127.0.0.1:3307/sms"
set "SMS_DB_USER=sms"
set "SMS_DB_PASSWORD=%MYSQL_PASSWORD%"
:fullserve
"%JAVA%" -Xmx512m -jar target\sms.jar init || exit /b 1
"%JAVA%" -Xmx512m -jar target\sms.jar serve
exit /b %ERRORLEVEL%
:usage
echo Usage: run.bat [full]
exit /b 2
:nobuild
echo Run setup.bat first.
exit /b 1
