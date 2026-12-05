@echo off
cd /d "%~dp0backend"
mvn compile exec:java
if errorlevel 1 (
  echo.
  echo Admito could not start. Confirm Java 17, Maven, MySQL, and DB environment variables are configured.
  pause
)
