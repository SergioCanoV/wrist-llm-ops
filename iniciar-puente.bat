@echo off
title Centro de Comandos - Wear OS Bridge
cd /d "%~dp0pc-bridge"
echo ==========================================================
echo  CENTRO DE COMANDOS: SERVIDOR PUENTE (Wear OS)
echo ==========================================================
echo.
echo Iniciando servidor puente (las IPs LAN se detectaran automaticamente)...
echo Presiona Ctrl + C si deseas detener el servidor.
echo ==========================================================
node "%~dp0pc-bridge\server.js"
pause
