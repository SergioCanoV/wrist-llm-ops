<#
.SYNOPSIS
  Lanzador automatizado de Cloudflare Quick Tunnel para Centro de Comandos (Pixel Watch + Antigravity)
  Presupuesto $0 - Cero costo, cero registro requerido.
#>

$ErrorActionPreference = "Stop"
$ScriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
Set-Location $ScriptDir

Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host " CENTRO DE COMANDOS - CLOUDFLARE TUNNEL (CONTROL REMOTO)" -ForegroundColor Yellow
Write-Host "==========================================================" -ForegroundColor Cyan
Write-Host ""

# 1. Obtener o generar el TOKEN de autenticación seguro
$EnvFile = Join-Path $ScriptDir ".env"
if (-not (Test-Path $EnvFile)) {
    Write-Host "[1/4] Inicializando configuración y token de seguridad..." -ForegroundColor Gray
    node -e "require('./server.js'); setTimeout(() => process.exit(0), 500);" | Out-Null
}

$AuthToken = ""
$Port = "8765"
if (Test-Path $EnvFile) {
    Get-Content $EnvFile | ForEach-Object {
        if ($_ -match '^\s*WATCH_AUTH_TOKEN\s*=\s*(.*)$') {
            $AuthToken = $matches[1].Trim(' "''')
        }
        if ($_ -match '^\s*PORT\s*=\s*(.*)$') {
            $p = $matches[1].Trim(' "''')
            if ($p -match '^\d+$') { $Port = $p }
        }
    }
}

if ([string]::IsNullOrWhiteSpace($AuthToken)) {
    # Generar token fallback si no existía en el archivo
    $AuthToken = -join ((1..32) | ForEach-Object { '{0:x}' -f (Get-Random -Max 16) })
    Add-Content -Path $EnvFile -Value "WATCH_AUTH_TOKEN=$AuthToken"
}

Write-Host "[1/4] Token de Seguridad (X-Watch-Token):" -ForegroundColor Green
Write-Host "      $AuthToken" -ForegroundColor White
Write-Host ""

# 2. Localizar o instalar cloudflared
Write-Host "[2/4] Verificando ejecutable de Cloudflare Tunnel..." -ForegroundColor Gray
$CloudflaredCmd = Get-Command "cloudflared" -ErrorAction SilentlyContinue
$CloudflaredPath = $null

if ($null -ne $CloudflaredCmd) {
    $CloudflaredPath = $CloudflaredCmd.Source
    Write-Host "      Encontrado en PATH: $CloudflaredPath" -ForegroundColor Green
} else {
    $BinDir = Join-Path $ScriptDir "bin"
    $LocalExe = Join-Path $BinDir "cloudflared.exe"

    if (Test-Path $LocalExe) {
        $CloudflaredPath = $LocalExe
        Write-Host "      Encontrado ejecutable local: $CloudflaredPath" -ForegroundColor Green
    } else {
        Write-Host "      cloudflared no encontrado. Instalando automáticamente (Presupuesto $0)..." -ForegroundColor Yellow
        
        $WingetCmd = Get-Command "winget" -ErrorAction SilentlyContinue
        $installed = $false

        if ($null -ne $WingetCmd) {
            try {
                Write-Host "      Intentando instalación vía winget..." -ForegroundColor Cyan
                & winget install --id Cloudflare.cloudflared -e --accept-source-agreements --accept-package-agreements --silent
                $CloudflaredCmd = Get-Command "cloudflared" -ErrorAction SilentlyContinue
                if ($null -ne $CloudflaredCmd) {
                    $CloudflaredPath = $CloudflaredCmd.Source
                    $installed = $true
                }
            } catch {
                Write-Host "      Aviso: Falló winget, procediendo a descarga directa..." -ForegroundColor DarkYellow
            }
        }

        if (-not $installed) {
            if (-not (Test-Path $BinDir)) {
                New-Item -ItemType Directory -Path $BinDir | Out-Null
            }
            $DownloadUrl = "https://github.com/cloudflare/cloudflared/releases/latest/download/cloudflared-windows-amd64.exe"
            Write-Host "      Descargando cloudflared oficial desde GitHub releases..." -ForegroundColor Cyan
            [Net.ServicePointManager]::SecurityProtocol = [Net.SecurityProtocolType]::Tls12
            Invoke-WebRequest -Uri $DownloadUrl -OutFile $LocalExe -UseBasicParsing
            $CloudflaredPath = $LocalExe
            Write-Host "      ¡Descargado exitosamente en $LocalExe!" -ForegroundColor Green
        }
    }
}

Write-Host ""
Write-Host "[3/4] Comprobando servidor puente local en puerto $Port..." -ForegroundColor Gray
$LocalOnline = $false
try {
    $test = Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/status" -Headers @{ "X-Watch-Token" = $AuthToken } -TimeoutSec 2 -UseBasicParsing -ErrorAction SilentlyContinue
    if ($test.StatusCode -eq 200) { $LocalOnline = $true }
} catch {
    # Puede estar apagado aún
}

if (-not $LocalOnline) {
    Write-Host "      [!] El servidor puente no está corriendo todavía en :$Port." -ForegroundColor Yellow
    Write-Host "          Recuerda ejecutar 'iniciar-puente.bat' para que el túnel tenga a dónde reenviar." -ForegroundColor Yellow
} else {
    Write-Host "      Servidor local :$Port respondiendo correctamente." -ForegroundColor Green
}

Write-Host ""
Write-Host "[4/4] Iniciando Cloudflare Quick Tunnel hacia http://localhost:$Port..." -ForegroundColor Cyan
Write-Host "      Esperando generación de la URL pública https://*.trycloudflare.com ..." -ForegroundColor Gray

# Iniciar proceso cloudflared redirigiendo stderr (donde Cloudflare emite la URL generada)
$psi = New-Object System.Diagnostics.ProcessStartInfo
$psi.FileName = $CloudflaredPath
$psi.Arguments = "tunnel --url http://localhost:$Port"
$psi.RedirectStandardOutput = $true
$psi.RedirectStandardError = $true
$psi.UseShellExecute = $false
$psi.CreateNoWindow = $true

$process = [System.Diagnostics.Process]::Start($psi)

$TunnelUrl = $null
$TimeoutSec = 30
$Stopwatch = [System.Diagnostics.Stopwatch]::StartNew()
$readTask = $process.StandardError.ReadLineAsync()

while ($null -eq $TunnelUrl -and $Stopwatch.Elapsed.TotalSeconds -lt $TimeoutSec -and -not $process.HasExited) {
    if ($readTask.Wait(200)) {
        $line = $readTask.Result
        if ($line -and $line -match 'https://[a-zA-Z0-9-]+\.trycloudflare\.com') {
            $TunnelUrl = $matches[0]
            $readTask = $process.StandardError.ReadLineAsync()
            break
        }
        if ($null -ne $line) {
            $readTask = $process.StandardError.ReadLineAsync()
        }
    }
}

if (-not $TunnelUrl) {
    Write-Host "Error: No se pudo obtener la URL de Cloudflare en $TimeoutSec segundos." -ForegroundColor Red
    if ($process.HasExited) {
        Write-Host "El proceso cloudflared terminó con código: $($process.ExitCode)" -ForegroundColor Red
    } else {
        $process.Kill()
    }
    Read-Host "Presiona Enter para cerrar"
    exit 1
}

# 1. Guardar la URL en .tunnel_url para que server.js la comparta por Wi-Fi
$TunnelFile = Join-Path $ScriptDir ".tunnel_url"
try {
    Set-Content -Path $TunnelFile -Value $TunnelUrl -Encoding Ascii -Force
} catch {
    Write-Host "[Aviso] No se pudo escribir .tunnel_url: $($_.Exception.Message)" -ForegroundColor DarkYellow
}

# 2. Notificar al servidor puente si está corriendo
try {
    $tunnelPayload = @{ url = $TunnelUrl } | ConvertTo-Json
    Invoke-WebRequest -Uri "http://127.0.0.1:$Port/api/tunnel" -Method POST -Body $tunnelPayload -Headers @{ "X-Watch-Token" = $AuthToken; "Content-Type" = "application/json" } -TimeoutSec 2 -UseBasicParsing -ErrorAction SilentlyContinue | Out-Null
} catch {}

Write-Host ""
Write-Host "==========================================================" -ForegroundColor Green
Write-Host " [OK] TUNEL PUBLICO SEGURO Y ACTIVO" -ForegroundColor Green
Write-Host "==========================================================" -ForegroundColor Green
Write-Host " URL Publica HTTPS (Pixel Watch fuera de casa):" -ForegroundColor Cyan
Write-Host "    $TunnelUrl" -ForegroundColor Yellow
Write-Host ""
Write-Host " Token de Autenticacion (X-Watch-Token):" -ForegroundColor Cyan
Write-Host "    $AuthToken" -ForegroundColor White
Write-Host ""
Write-Host " Simulador Web Remoto:" -ForegroundColor Cyan
Write-Host "    $TunnelUrl/?token=$AuthToken" -ForegroundColor Gray
Write-Host "==========================================================" -ForegroundColor Green
Write-Host ""

# 3. Intentar inyección automática vía ADB usando el sincronizador multiplataforma
Write-Host "[ADB] Sincronizando reloj conectado via sync-watch.js..." -ForegroundColor Gray
try {
    node (Join-Path $ScriptDir "sync-watch.js") --url "$TunnelUrl"
} catch {
    Write-Host "      (Aviso: sync-watch omitido: $($_.Exception.Message))" -ForegroundColor DarkGray
}

Write-Host ""
Write-Host "Presiona Ctrl + C en esta ventana cuando desees cerrar el tunel." -ForegroundColor DarkGray
Write-Host "==========================================================" -ForegroundColor DarkGray

# Mantener vivo el túnel con lectura no bloqueante para que Ctrl + C cierre de inmediato
try {
    while (-not $process.HasExited) {
        if ($readTask.Wait(250)) {
            $errLine = $readTask.Result
            if ($errLine -and $errLine -match 'ERR|error') {
                Write-Host "[Tunnel Log] $errLine" -ForegroundColor DarkGray
            }
            if ($null -ne $errLine) {
                $readTask = $process.StandardError.ReadLineAsync()
            } else {
                Start-Sleep -Milliseconds 200
            }
        }
    }
} finally {
    if (-not $process.HasExited) {
        $process.Kill()
    }
    if (Test-Path $TunnelFile) {
        Remove-Item -Path $TunnelFile -Force -ErrorAction SilentlyContinue
    }
}

