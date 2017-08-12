@echo off
rem Called by the other scripts. Sets JAVA to a JDK 21 from JAVA_HOME or PATH.
set "JAVA=java"
if defined JAVA_HOME set "JAVA=%JAVA_HOME%\bin\java.exe"
rem cmd ends the whole script when a pipe starts a program that is missing, so look for it first.
if defined JAVA_HOME if not exist "%JAVA%" goto :missing
if not defined JAVA_HOME where java >nul 2>&1 || goto :missing
"%JAVA%" -XshowSettings:properties -version 2>&1 | findstr /c:"java.specification.version = 21" >nul || goto :missing
exit /b 0
:missing
echo JDK 21 is required. Install it with:  winget install EclipseAdoptium.Temurin.21.JDK
echo Then open a new terminal, or set JAVA_HOME to the JDK 21 folder.
exit /b 1
