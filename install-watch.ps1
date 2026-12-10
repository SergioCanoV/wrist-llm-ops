<#
.SYNOPSIS
    Instalador y asistente de conexión inalámbrica (ADB Wi-Fi) para Pixel Watch (41mm)
    Proyecto: Centro de Comandos — Antigravity Wear OS
#>

[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
$ErrorActionPreference = "Stop"

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host " ASISTENTE DE CONEXION E INSTALACION: WEAR OS (ADB WI-FI) " -ForegroundColor Yellow
Write-Host " Proyecto: Centro de Comandos (Cyber-Guardian / Antigravity)" -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host ""

# 1. Buscar o descargar ADB (Android Debug Bridge)
function Get-AdbExecutable {
    # 1.1 Verificar en PATH
    $adbCmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($adbCmd) {
        return $adbCmd.Source
    }

    # 1.2 Verificar en Android SDK estándar
    $sdkAdb = "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe"
    if (Test-Path $sdkAdb) {
        return $sdkAdb
    }

    # 1.3 Verificar en carpeta local .tools
    $localAdb = "$PSScriptRoot\.tools\platform-tools\adb.exe"
    if (Test-Path $localAdb) {
        return $localAdb
    }

    Write-Host "[!] ADB no está en el PATH ni en la ruta habitual de Android SDK." -ForegroundColor Yellow
    $download = Read-Host "¿Deseas descargar automáticamente Android Platform Tools oficial de Google? (S/N)"
    if ($download -match "^[sSyY]") {
        $toolsDir = "$PSScriptRoot\.tools"
        if (!(Test-Path $toolsDir)) { New-Item -ItemType Directory -Path $toolsDir | Out-Null }
        $zipPath = "$toolsDir\platform-tools.zip"
        
        Write-Host "-> Descargando platform-tools desde Google..." -ForegroundColor Cyan
        Invoke-WebRequest -Uri "https://dl.google.com/android/repository/platform-tools-latest-windows.zip" -OutFile $zipPath
        
        Write-Host "-> Extrayendo herramientas en $toolsDir..." -ForegroundColor Cyan
        Expand-Archive -Path $zipPath -DestinationPath $toolsDir -Force
        Remove-Item $zipPath -Force

        if (Test-Path $localAdb) {
            Write-Host "✓ ADB instalado localmente con éxito." -ForegroundColor Green
            return $localAdb
        }
    }

    throw "No se encontró adb.exe. Por favor instala Android Studio o las platform-tools de Google."
}

$adb = Get-AdbExecutable
Write-Host "✓ ADB listo: $adb" -ForegroundColor Green
Write-Host ""

# 2. Guía para activar depuración en el Pixel Watch
Write-Host "--- PASO 1: ACTIVAR DEPURACIÓN INALÁMBRICA EN EL PIXEL WATCH ---" -ForegroundColor Yellow
Write-Host "1. En tu Pixel Watch: Ajustes -> Sistema -> Información."
Write-Host "2. Toca 7 veces seguidas en 'Número de compilación' para activar modo desarrollador."
Write-Host "3. Ve a Ajustes -> Opciones para desarrolladores."
Write-Host "4. Activa 'Depuración por ADB' y luego 'Depuración inalámbrica'."
Write-Host "5. Asegúrate de que el reloj y la PC estén en la misma red Wi-Fi."
Write-Host ""

# 3. Emparejamiento (Pairing)
$needsPair = Read-Host "¿Es la primera vez que conectas este reloj a esta PC? (S/N)"
if ($needsPair -match "^[sSyY]") {
    Write-Host ""
    Write-Host "--- PASO 2: EMPAREJAMIENTO (adb pair) ---" -ForegroundColor Yellow
    Write-Host "En el reloj, toca: 'Emparejar nuevo dispositivo'."
    Write-Host "Verás la IP, el puerto de emparejamiento y un código de 6 dígitos."
    Write-Host ""

    $watchIp = Read-Host "Introduce la IP del reloj (ej: 192.168.1.50)"
    $pairPort = Read-Host "Introduce el PUERTO de emparejamiento (ej: 38472)"
    $pairCode = Read-Host "Introduce el CÓDIGO de 6 dígitos (ej: 123456)"

    Write-Host "-> Emparejando con $watchIp:$pairPort..." -ForegroundColor Cyan
    & $adb pair "$watchIp`:$pairPort" $pairCode
    Write-Host ""
} else {
    $watchIp = Read-Host "Introduce la IP del reloj (ej: 192.168.1.50)"
}

# 4. Conexión Wi-Fi (adb connect)
Write-Host "--- PASO 3: CONECTAR AL RELOJ (adb connect) ---" -ForegroundColor Yellow
Write-Host "En la pantalla de Depuración Inalámbrica (arriba de 'Emparejar'), anota el puerto principal:"
$connectPort = Read-Host "Introduce el PUERTO de conexión inalámbrica (ej: 42135)"

Write-Host "-> Conectando a $watchIp`:$connectPort..." -ForegroundColor Cyan
& $adb connect "$watchIp`:$connectPort"

Write-Host ""
Write-Host "Dispositivos conectados:" -ForegroundColor Cyan
& $adb devices -l
Write-Host ""

# 5. Instalación del APK
$apkPath = "$PSScriptRoot\wear-app\app\build\outputs\apk\debug\app-debug.apk"

if (Test-Path $apkPath) {
    Write-Host "✓ Se encontró el APK precompilado:" -ForegroundColor Green
    Write-Host "  $apkPath"
    $install = Read-Host "¿Deseas instalar este APK ahora mismo en tu Pixel Watch? (S/N)"
    if ($install -match "^[sSyY]") {
        Write-Host "-> Instalando en $watchIp`:$connectPort..." -ForegroundColor Cyan
        & $adb -s "$watchIp`:$connectPort" install -r $apkPath
        
        Write-Host "-> Sincronizando IP LAN, Token y Cloudflare URL con el reloj..." -ForegroundColor Cyan
        node "$PSScriptRoot\pc-bridge\sync-watch.js" --serial "$watchIp`:$connectPort"

        Write-Host "-> Abriendo aplicación en el reloj..." -ForegroundColor Green
        & $adb -s "$watchIp`:$connectPort" shell am start -n "com.antigravity.wear.debug/com.antigravity.wear.MainActivity"
        
        Write-Host ""
        Write-Host "==========================================================" -ForegroundColor Green
        Write-Host " 🎉 ¡APLICACIÓN INSTALADA Y LANZADA EN TU PIXEL WATCH!   " -ForegroundColor Yellow
        Write-Host "==========================================================" -ForegroundColor Green
    }
} else {
    Write-Host "[i] No se encontró el APK precompilado en: $apkPath" -ForegroundColor Yellow
    Write-Host "Puedes generar el APK de dos formas:" -ForegroundColor Cyan
    Write-Host "  Opción A: Abre la carpeta 'wear-app' en Android Studio y haz clic en 'Run' seleccionando tu reloj."
    Write-Host "  Opción B: En la terminal ejecuta: cd wear-app; .\gradlew assembleDebug"
}

Write-Host ""
Write-Host "Presiona cualquier tecla para finalizar..."
$null = $Host.UI.RawUI.ReadKey("NoEcho,IncludeKeyDown")

