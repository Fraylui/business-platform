@echo off
rem Runs Maven with JDK 25, even when JAVA_HOME points to another version.
setlocal
for /d %%D in ("%ProgramFiles%\Java\jdk-25*" "%ProgramFiles%\Eclipse Adoptium\jdk-25*" "%ProgramFiles%\Amazon Corretto\jdk25*") do set "JAVA_HOME=%%~fD"
call "%~dp0mvnw.cmd" %*
