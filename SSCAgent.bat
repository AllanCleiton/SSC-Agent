@echo off
cd /d "%~dp0"
SSCAgent.exe > erro.txt 2>&1
exit