@echo off
rem Called by run.bat and verify.bat. Starts the Compose MySQL and sets MYSQL_PASSWORD. Needs JAVA and the jar.
docker info >nul 2>&1 || goto :nodocker
"%JAVA%" -jar target\sms.jar env || exit /b 1
docker compose up -d --wait || exit /b 1
for /f "usebackq tokens=1,* delims==" %%a in (".env") do if "%%a"=="MYSQL_PASSWORD" set "MYSQL_PASSWORD=%%b"
exit /b 0
:nodocker
echo The full profile needs Docker running, or SMS_DB_URL, SMS_DB_USER and SMS_DB_PASSWORD for a MySQL 8.4.
exit /b 1
