# Centro de Comandos — Pixel Watch & Antigravity Bridge

Este proyecto (`centro_de_comandos`) permite aprobar o rechazar peticiones de herramientas (`run_command`, `edit_file`, `write_file`, etc.) de **Antigravity IDE / Antigravity 2.0 / CLI** directamente desde un **Google Pixel Watch (Wear OS)** cuando no estás frente a la computadora, con **$0 de presupuesto**.

---

## Contexto del Diseño Original

- **Objetivo:** Crear una aplicación nativa para **Wear OS (Pixel Watch / Galaxy Watch)** conectada a un servidor puente local en la PC que se integra con el sistema de **Lifecycle Hooks (`hooks.json` - `PreToolUse`)** de Antigravity.
- **Presupuesto:** $0 (100% gratuito). Instalación vía ADB inalámbrico en el reloj, servidor local en Node.js sin dependencias en la PC, y conexión por Wi-Fi local + Cloudflare Quick Tunnel fuera de casa.

---

## Arquitectura Acordada

```mermaid
sequenceDiagram
    participant AGY as Antigravity (IDE / 2.0)
    participant Hook as Script Hook (PreToolUse)
    participant Server as Servidor Puente (PC Local)
    participant Watch as App Pixel Watch (Wear OS)

    AGY->>Hook: Ejecuta hook antes de usar herramienta (stdin JSON)
    Hook->>Server: POST /api/request (toolCall, args, project, conversationId)
    Server->>Watch: Notificación / WebSocket / Push al Pixel Watch
    Watch-->>Watch: Vibra y muestra comando + botones (Aprobar / Rechazar)
    Watch->>Server: POST /api/respond (decision: allow | deny, reason)
    Server-->>Hook: Devuelve respuesta al script Hook
    Hook->>AGY: Imprime JSON en stdout {"decision": "allow" | "deny"}
    AGY->>AGY: Continúa o cancela la ejecución automáticamente
```

### Componentes del Sistema

1. **Integración con Antigravity (`hooks.json` + Script de Hook)**
   - Ubicación global (`~/.gemini/config/hooks.json`) o por workspace (`.agents/hooks.json`).
   - Evento: `PreToolUse` con `matcher: "*"` (o herramientas específicas como `run_command`).
   - Entrada (`stdin`): Recibe `conversationId`, `workspacePaths`, `lastUserInput`, y `toolCall` (`name`, `args`).
   - Salida (`stdout`):
     - Aprobado desde el reloj: `{"decision": "allow"}`
     - Rechazado desde el reloj: `{"decision": "deny", "reason": "Rechazado desde Pixel Watch"}`
     - Timeout / Sin respuesta en el reloj: `{"decision": "ask"}` (deja el prompt en la pantalla de la PC).

2. **Servidor Puente en PC (`pc-bridge/`)**
   - Micro-servidor ligero (ej. Python con FastAPI o Node.js) corriendo en la PC.
   - Mantiene una cola de peticiones pendientes de aprobación.
   - Expone endpoints REST / WebSockets para que el Pixel Watch consulte las peticiones en tiempo real y envíe su decisión (`allow`, `deny`, o respuesta por voz).
   - *(Opcional)* Fallback con automatización de UI en Windows para diálogos visuales exclusivos de la interfaz gráfica.

3. **App Nativa para Pixel Watch (`wear-app/`)**
   - Desarrollada para **Wear OS** (Kotlin + Jetpack Compose for Wear OS, o Flutter).
   - Instalada directamente en el reloj vía **ADB por Wi-Fi (Depuración inalámbrica)** sin necesidad de cuenta de Google Play Store.
   - Funciones principales:
     - Vibración háptica al recibir un nuevo prompt de Antigravity.
     - Vista compacta adaptada a pantalla circular del Pixel Watch (nombre del proyecto, herramienta y comando/archivo).
     - Botones grandes de **✅ Aprobar** y **❌ Rechazar**.
     - Soporte opcional de dictado por voz de Wear OS para adjuntar una razón al rechazar o responder preguntas.

---

## Próximos Pasos al Abrir este Workspace

Cuando abras la carpeta raíz de este repositorio como tu workspace activo en Antigravity:
1. Instala el hook global con `cd pc-bridge && npm run install-hook`.
2. Inicia el servidor puente y túnel con `iniciar-todo.bat` (Windows) o `bash scripts/start-all.sh` (macOS/Linux).
3. Compila e instala `wear-app/` con `./gradlew assembleDebug` y sincroniza credenciales con `npm run sync-watch`.
