@echo off
rem Java and Maven read ';' in a path as a list separator and then fail with a message about a missing class.
echo "%CD%"| findstr /c:";" >nul || exit /b 0
echo The folder path contains ';', which Java and Maven cannot build in. Move the app to a folder without it.
exit /b 1
