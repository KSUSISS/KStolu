@echo off
cd /d "%~dp0server"
if not exist node_modules\pg call npm ci --ignore-scripts --no-audit --no-fund
if errorlevel 1 goto done
if not exist node_modules\jpeg-js call npm ci --ignore-scripts --no-audit --no-fund
if errorlevel 1 goto done
node docker.mjs
:done
pause
