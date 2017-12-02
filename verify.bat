@echo off
rem fast: unit and concurrency tests on H2. full: also packaging and the smoke test.
setlocal
cd /d "%~dp0"
set "MODE=%~1"
if "%MODE%"=="" set "MODE=fast"
call "%~dp0scripts\folder.bat" || exit /b 1
call "%~dp0scripts\jdk.bat" || exit /b 1
set "MAVEN_USER_HOME=%CD%\.runtime\m2home"
if /i "%MODE%"=="fast" goto :fast
if /i "%MODE%"=="full" goto :full
echo Usage: verify.bat [fast^|full]
exit /b 2
:fast
call "%~dp0mvnw.cmd" -o -B test || exit /b 1
exit /b 0
:full
call "%~dp0scripts\not-running.bat" || exit /b 1
if exist target\mysql-status.txt del target\mysql-status.txt
if defined MYSQL_TEST_URL goto :tests
docker info >nul 2>&1 || goto :tests
if not exist target\sms.jar goto :tests
call "%~dp0scripts\mysql-up.bat" || exit /b 1
set "MYSQL_TEST_URL=jdbc:mysql://127.0.0.1:3307/sms_test"
set "MYSQL_TEST_USER=sms"
set "MYSQL_TEST_PASSWORD=%MYSQL_PASSWORD%"
:tests
call "%~dp0mvnw.cmd" -o -B verify
set "BUILD=%ERRORLEVEL%"
if not exist target\mysql-status.txt goto :nostatus
type target\mysql-status.txt
if not "%BUILD%"=="0" exit /b 1
findstr /b /c:"MYSQL: PASS" target\mysql-status.txt >nul && exit /b 0
findstr /b /c:"MYSQL: NOT RUN" target\mysql-status.txt >nul || exit /b 1
if "%REQUIRE_MYSQL%"=="1" exit /b 1
exit /b 0
:nostatus
echo MYSQL: FAIL - no status was written, see the build errors above.
exit /b 1
