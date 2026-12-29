@echo off
rem Requires Node.js 20 or newer
cd /d "%~dp0"
start "" http://localhost:8787/
node server.mjs
pause
