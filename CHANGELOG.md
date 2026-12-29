# Cambios

## 1.0.0-beta.4

- **Diagnóstico claro de Twitch:** detecta cuando Twitch cierra la conexión en seco al publicar (`EOFException`) o devuelve `BadName`, detiene el bucle infinito de reconexión y muestra el motivo exacto en pantalla mientras intenta conectar o reconectar.
- **Modo Bolsillo mejorado:** botón directo de 1 toque **«Modo bolsillo»** dentro de la tarjeta activa de Twitch (pantalla negra OLED, brillo mínimo y desbloqueo por doble toque).
- **Controles en la notificación de bloqueo:** botón rápido **«Silenciar / Activar micro»** y cronómetro en vivo del directo de Twitch (actualizado cada 5 s para ahorrar batería).
- **Aviso háptico:** vibración corta de doble pulso si se corta el directo de Twitch o las gafas entran en reconexión.

## 1.0.0-beta.3

- **Pantalla apagada y bolsillo:** motor persistente en segundo plano con `WakeLock` renovable, `WifiLock` de baja latencia, aviso en un toque contra cierres por batería, botón «Detener» en la pantalla de bloqueo y ahorro de CPU sin renderizar vista previa cuando la pantalla está apagada.
- **Reconexión automática:** recuperación sola con reintentos progresivos si las gafas o la cobertura cambian en mitad del directo (incluyendo saltos entre Wi-Fi y datos móviles).
- **Twitch directo con sonido (sin ordenador):** codificación de vídeo H.264 por hardware y audio AAC (micrófono Bluetooth de las gafas o micrófono del móvil), protocolo RTMP/RTMPS nativo, clave cifrada con Android Keystore AES-256-GCM y soporte para servidor RTMP personalizado.
- **Chat de Twitch al oído (voz TTS):** lectura en tiempo real del chat de Twitch por los altavoces de las gafas sin necesidad de iniciar sesión OAuth, con filtro automático contra bots, comandos y enlaces.
- **Fácil para todos:** guía interactiva en la primera apertura, auto-actualización en un toque desde Releases oficiales y soporte completo para 15 idiomas (incluyendo RTL en árabe y botón rápido `EN ↔ Sistema`).

## 1.0.0-beta.2

- La app pasa a llamarse BlinkLive y estrena icono.
- Compilación y pruebas automáticas en GitHub.

## 1.0.0-beta.1

- La app ya no se cierra al abrirla por primera vez.
- Avisos claros cuando falla la conexión y ayuda si Meta AI no deja conectar.
- Hasta 3 intentos de conexión con las gafas.
