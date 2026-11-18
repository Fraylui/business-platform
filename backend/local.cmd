@echo off
rem Starts the backend with a temporary PostgreSQL 18. Data is lost when it stops.
call "%~dp0maven.cmd" spring-boot:test-run -Dspring-boot.run.main-class=com.businessplatform.LocalPlatformApplication
