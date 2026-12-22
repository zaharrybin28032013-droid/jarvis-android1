@echo off
chcp 65001 >nul
title JARVIS Installer
cd /d "%~dp0"
where py >nul 2>nul
if errorlevel 1 (
  echo Python 3.11 x64 is required. Install it from python.org and enable Add Python to PATH.
  pause
  exit /b 1
)
py -m pip install --upgrade pip
py -m pip install -r requirements.txt
if errorlevel 1 echo Installation failed. Check Python and microphone dependencies.
pause
