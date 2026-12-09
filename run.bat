@echo off
cd /d "%~dp0"
if not exist bin mkdir bin
javac -Xlint:all -d bin src\*.java
if errorlevel 1 exit /b %errorlevel%
java -cp bin LocalServer
