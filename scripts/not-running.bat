@echo off
rem Called before anything rebuilds target\. Windows will not rename a jar that a running app holds.
if not exist target\sms.jar exit /b 0
ren target\sms.jar sms.jar.check >nul 2>&1 || goto :running
ren target\sms.jar.check sms.jar >nul 2>&1 || exit /b 1
exit /b 0
:running
echo The app is still running from this folder. Stop it, with Ctrl+C in its window, then try again. Nothing was changed.
exit /b 1
