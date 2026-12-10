@echo off
title Centro de Comandos - Antigravity + Pixel Watch
color 0b

echo ==========================================================
echo  CENTRO DE COMANDOS (PIXEL WATCH + CLOUDFLARE)
echo ==========================================================
echo.
echo [1/2] Iniciando Servidor Puente PC (:8765)...
start "Centro de Comandos - Servidor Puente" cmd /k "cd /d "%~dp0pc-bridge" && node server.js"

timeout /t 2 /nobreak >nul

echo [2/2] Iniciando Cloudflare Tunnel Seguro...
start "Centro de Comandos - Cloudflare Tunnel" powershell -ExecutionPolicy Bypass -NoExit -File "%~dp0pc-bridge\start-tunnel.ps1"

echo.
echo ==========================================================
echo  SERVIDORES INICIADOS CON EXITO
echo ==========================================================
echo  1. La ventana del Servidor Puente gestiona las peticiones.
echo  2. La ventana de Cloudflare Tunnel te mostrara la URL HTTPS.
echo.
echo Puedes minimizar estas ventanas mientras programas en Antigravity.
echo ==========================================================
pause
