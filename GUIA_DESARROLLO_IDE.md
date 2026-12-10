# Guía de Implementación Paso a Paso — Centro de Comandos (Pixel Watch + Antigravity)

Esta guía detalla la arquitectura y el procedimiento paso a paso para construir el sistema completo directamente desde **Antigravity IDE**, con **presupuesto $0**.

---

## 🗺️ Mapa General de la Arquitectura

```mermaid
sequenceDiagram
    autonumber
    actor Dev as Usuario (con Pixel Watch)
    participant AGY as Antigravity IDE
    participant Hook as Script Hook (PreToolUse)
    participant Bridge as Servidor Puente (PC Local)
    participant Watch as App Wear OS (Pixel Watch)

    AGY->>Hook: Invoca PreToolUse pasando contexto por stdin (JSON)
    Hook->>Bridge: POST /api/request (payload de la herramienta)
    Bridge->>Watch: Alerta háptica + Notificación en tiempo real
    Watch-->>Dev: Muestra comando/archivo en pantalla circular y vibra
    Dev->>Watch: Toca [✓ Aprobar] o [✕ Rechazar] (o dicta motivo por voz)
    Watch->>Bridge: POST /api/respond (decision: "allow" | "deny" | "ask")
    Bridge-->>Hook: Devuelve decisión JSON
    Hook->>AGY: Imprime en stdout: {"decision": "allow" | "deny" | "ask"}
    AGY->>AGY: Ejecuta la herramienta o se detiene según la decisión
```

---

## 📁 Estructura Sugerida del Proyecto

```text
centro_de_comandos/
├── CONTEXTO_PROYECTO.md        # Resumen y requerimientos de la conversación inicial
├── GEMINI.md                   # Reglas de contexto para Antigravity
├── GUIA_DESARROLLO_IDE.md      # Este plan de implementación
│
├── .agents/                    # Customizaciones locales de Antigravity
│   └── hooks.json              # Registro del hook PreToolUse
│
├── pc-bridge/                  # Servidor Puente en la PC (Node.js o Python)
│   ├── server.js               # Servidor HTTP con SSE / REST
│   ├── hook.js                 # Script que Antigravity ejecuta en stdin/stdout
│   ├── package.json
│   └── public/                 # (Opcional) Simulador web del Pixel Watch
│       └── index.html
│
└── wear-app/                   # Proyecto Wear OS (Android Studio / Gradle)
    ├── app/
    │   ├── src/main/
    │   │   ├── AndroidManifest.xml
    │   │   └── java/.../MainActivity.kt  # Pantalla circular Compose + HTTP + Haptics
    │   └── build.gradle.kts
    └── settings.gradle.kts
```

---

## 🚀 Fase 1: El Hook de Antigravity (`PreToolUse`)

Antigravity soporta hooks de ciclo de vida definidos en `.agents/hooks.json` (por workspace) o `~/.gemini/config/hooks.json` (global).

### 1.1 Configuración de `.agents/hooks.json`
```json
{
  "pixel-watch-command-center": {
    "enabled": true,
    "PreToolUse": [
      {
        "matcher": "run_command|write_file|edit_file",
        "hooks": [
          {
            "type": "command",
            "command": "node ./pc-bridge/hook.js",
            "timeout": 30
          }
        ]
      }
    ]
  }
}
```

### 1.2 Contrato del Script Interceptor (`hook.js`)
* **Entrada (`stdin`)**: Antigravity envía un objeto JSON con formato camelCase:
  ```json
  {
    "conversationId": "uuid...",
    "workspacePaths": ["/path/to/project"],
    "lastUserInput": "Instala dependencias",
    "stepIdx": 5,
    "toolCall": {
      "name": "run_command",
      "args": {
        "CommandLine": "npm install",
        "toolSummary": "Install dependencies",
        "BypassSandbox": false
      }
    }
  }
  ```
* **Lógica del script**:
  1. Lee `stdin` por completo.
  2. Hace una petición `POST` al servidor puente local: `http://127.0.0.1:8765/api/request`.
  3. Espera la respuesta (con timeout de seguridad, ej. 24 segundos).
* **Salida (`stdout`)**: Debe imprimir un JSON válido en una sola línea:
  * Aprobado: `{"decision": "allow"}`
  * Rechazado: `{"decision": "deny", "reason": "Rechazado desde Pixel Watch"}`
  * Timeout o Servidor Apagado: `{"decision": "ask"}` (este valor es fundamental: evita que el IDE se congele y deriva la pregunta a la pantalla normal de la PC).

---

## ⚡ Fase 2: El Servidor Puente en la PC (`pc-bridge/`)

Puede implementarse con Node.js nativo (sin librerías externas) o Python con FastAPI.

### Endpoints REST / SSE requeridos:
1. `POST /api/request`: Recibe la carga útil del hook, genera un ID único, almacena la promesa en espera y notifica a los clientes conectados.
2. `GET /api/pending`: Devuelve la lista o la petición más antigua pendiente de decisión para que el Pixel Watch la consulte.
3. `POST /api/respond`: Recibe `{ "id": "...", "decision": "allow" | "deny" | "ask", "reason": "..." }`, resuelve la promesa asociada a ese ID y contesta al hook.
4. `GET /api/status`: Devuelve las IPs locales (`192.168.x.x` o Tailscale) para que el reloj sepa a dónde apuntar.
5. `GET /api/events` (Opcional): Server-Sent Events (SSE) o WebSocket para avisar en tiempo real al reloj o al simulador web.

---

## ⌚ Fase 3: La Aplicación Wear OS (`wear-app/`)

### 3.1 Pila Tecnológica Recomendada
* **Lenguaje:** Kotlin
* **UI:** Jetpack Compose for Wear OS (`androidx.wear.compose:compose-material`, `ScalingLazyColumn`, `TimeText`, `Scaffold`)
* **Mínimo SDK:** Android 11 / Wear OS 3.0 (`minSdk = 30`), compatible con Pixel Watch 1, 2 y 3.
* **Presupuesto $0:** No requiere Google Cloud Messaging, Firebase de pago ni Play Store. Comunicación directa HTTP en la LAN Wi-Fi.

### 3.2 Elementos de la Interfaz del Pixel Watch
1. **Estado en Reposo (Idle):**
   * Reloj digital (`TimeText`).
   * Indicador de estado de conexión con la PC (Verde = Conectado / Rojo = Desconectado).
   * Dirección IP actual configurada.
2. **Estado de Alerta (Prompt Activo):**
   * **Vibración háptica:** Patrón de doble pulso al llegar un comando (`Vibrator` / `VibrationEffect`).
   * Chip superior con el nombre del proyecto.
   * Etiqueta de la herramienta (`RUN_COMMAND`, `WRITE_FILE`).
   * Caja de texto con el comando o archivo a editar.
   * Dos botones táctiles de acceso rápido:
     * `[ ✓ SÍ ]` (Verde) -> Envía `allow`.
     * `[ ✕ NO ]` (Rojo) -> Envía `deny`.
   * Botón secundario `[ 🎤 Voz ]`: Abre `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` para dictar el motivo del rechazo directamente por el micrófono del Pixel Watch.

---

## 📲 Fase 4: Compilación e Instalación Inalámbrica (ADB Wi-Fi)

Para mantener el presupuesto en **$0**, la app se instala directamente en el Pixel Watch sin pasar por Google Play Console:

1. **Activar opciones de desarrollo en el Pixel Watch:**
   * En el reloj: *Ajustes* -> *Sistema* -> *Información*.
   * Toca **7 veces** seguidas sobre *Número de compilación*.
2. **Activar Depuración Inalámbrica:**
   * En el reloj: *Ajustes* -> *Opciones para desarrolladores*.
   * Activa *Depuración por ADB* y *Depuración inalámbrica*.
   * El reloj debe estar conectado a la misma red Wi-Fi que la PC.
3. **Emparejar y Conectar desde la PC:**
   ```powershell
   # 1. Emparejar (solo la primera vez)
   adb pair <IP_RELOJ>:<PUERTO_EMPAREJAMIENTO> <CODIGO_6_DIGITOS>

   # 2. Conectar
   adb connect <IP_RELOJ>:<PUERTO_CONEXION>

   # 3. Instalar la app compilada
   adb -s <IP_RELOJ>:<PUERTO_CONEXION> install -r wear-app/app/build/outputs/apk/debug/app-debug.apk
   ```

---

## 🧪 Fase 5: Validación y Pruebas en Antigravity IDE

1. **Prueba de Fallback:**
   * Cierra el servidor puente.
   * Ejecuta cualquier acción que dispare una herramienta en Antigravity.
   * Verifica que Antigravity no se congele y muestre el diálogo normal en pantalla (`decision: "ask"`).
2. **Prueba de Aprobación desde el Reloj:**
   * Inicia el servidor puente y la app en el Pixel Watch.
   * Solicita una acción en Antigravity.
   * El Pixel Watch debe vibrar, mostrar el comando y al pulsar `✓`, Antigravity debe continuar automáticamente.
3. **Prueba de Rechazo con Motivo:**
   * Al recibir una petición en el reloj, pulsa `✕` o dicta un motivo con el micrófono.
   * Antigravity debe abortar la herramienta y recibir la retroalimentación del motivo.
