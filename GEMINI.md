# Reglas y Contexto del Proyecto: Centro de Comandos (Pixel Watch + Antigravity)

Este workspace contiene el proyecto **Centro de Comandos**, diseñado para aprobar o rechazar prompts y ejecuciones de herramientas de **Antigravity (IDE / 2.0 / CLI)** desde un **Google Pixel Watch (Wear OS)**.

## Directrices de Arquitectura
1. **Presupuesto $0 (100% Gratuito):**
   - No utilizar servicios de pago ni APIs con costo.
   - La app de Wear OS se instala vía **ADB (Depuración inalámbrica)** directamente en el Pixel Watch.
   - La comunicación entre el reloj y la PC se realiza por red local Wi-Fi (o Tailscale / túneles gratuitos).
2. **Integración Nativa con Antigravity (`hooks.json`):**
   - Utilizar el hook `PreToolUse` documentado en el sistema de customizaciones de Antigravity.
   - El comando del hook recibe por `stdin` el payload JSON en `camelCase` (`conversationId`, `workspacePaths`, `toolCall.name`, `toolCall.args`, `stepIdx`, `lastUserInput`).
   - El comando del hook debe devolver por `stdout` un objeto JSON válido:
     - `{"decision": "allow"}` cuando el usuario aprueba en el Pixel Watch.
     - `{"decision": "deny", "reason": "..."}` cuando el usuario rechaza en el Pixel Watch.
     - `{"decision": "ask"}` si ocurre un timeout o el servidor puente no está disponible, para no bloquear el uso normal en la PC.
3. **Estructura del Proyecto Sugerida:**
   - `pc-bridge/`: Servidor local en la PC + script interceptor para `hooks.json`.
   - `wear-app/`: Aplicación para el Pixel Watch (Wear OS).
   - `CONTEXTO_PROYECTO.md`: Resumen completo de la conversación original y diseño del sistema.
