@echo off
rem Runs every automatic quality check of both projects.
setlocal

pushd "%~dp0backend" || exit /b 1
call "%~dp0backend\maven.cmd" verify
if errorlevel 1 goto failed
popd

pushd "%~dp0frontend" || exit /b 1
call pnpm verify
if errorlevel 1 goto failed
call pnpm audit --prod
if errorlevel 1 goto failed
popd

echo Quality checks passed.
exit /b 0

:failed
popd
echo Quality checks failed.
exit /b 1
