# BlinkLive (Android)

Transmite en directo lo que ven tus **Ray-Ban Meta Gen 3** desde tu móvil Android, con la **pantalla apagada en el bolsillo**, reconexión automática, **emisión directa a Twitch con sonido (sin ordenador)**, **chat de Twitch al oído por voz (TTS)**, Discord móvil y OBS por Wi-Fi.

Construida en Kotlin + Jetpack Compose sobre **Meta Wearables Device Access Toolkit (DAT) v1.2.0**.

---

## Qué puedes hacer con BlinkLive

1. **Móvil en el bolsillo con pantalla apagada y reconexión sola:** motor en segundo plano con bloqueo de red de baja latencia, control desde la pantalla de bloqueo y reconexión automática si hay un microcorte Bluetooth o si pasas de Wi-Fi a 4G/5G en la calle.
2. **Twitch directo con sonido (sin PC):** introduce tu canal y tu clave de transmisión una sola vez (se guarda cifrada con Android Keystore AES-256-GCM), pulsa **«Emitir en Twitch»** y sal en directo con vídeo H.264 por hardware y audio AAC del micrófono de tus gafas o del móvil. Incluye opción de servidor RTMP/RTMPS personalizado.
3. **Chat de Twitch al oído (voz TTS en las gafas):** escucha en tiempo real lo que escriben tus espectadores por los altavoces de las gafas sin sacar el móvil del bolsillo, con filtro automático contra bots, comandos `!` y enlaces largos.
4. **Discord Android (100 % móvil):** **Modo Limpio Discord** a pantalla completa sin botones ni barras usando *"Compartir pantalla → Una sola app"*.
5. **OBS Studio / PC por Wi-Fi local:** servidor **MJPEG HTTP** integrado en el móvil sin cables ni servicios externos.
6. **Fácil para todos:** guía interactiva al abrirla por primera vez, **actualización en 1 toque** desde Releases oficiales y **15 idiomas** con cambio instantáneo **EN ↔ Sistema**.

---

## Requisitos previos

- Móvil Android **12 o superior** (`minSdk 31`).
- Gafas **Ray-Ban Meta Gen 3** (o modelos compatibles con Meta DAT) emparejadas con la app **Meta AI**.
- **Modo Desarrollador activado en Meta AI:**
  1. Abre la app **Meta AI**.
  2. Ve a **Ajustes → Información de la app**.
  3. Pulsa **5 veces** sobre el número de versión.
  4. Activa el interruptor **Modo Desarrollador**.
- **Cuenta de desarrollador verificada:** en el [Wearables Developer Center](https://wearables.developer.meta.com/docs/develop/verification/), verifica tu identidad en **Team → Verification** y vincula la cuenta que usas en Meta AI en **Team → Members → Connect**.

---

## Instalar y actualizar la app

1. En el móvil, abre [Releases](https://github.com/BlinkLive-App/BlinkLive/releases) y descarga el archivo `.apk` más reciente.
2. Ábrelo y acepta la instalación.
3. Para futuras versiones, pulsa el botón **Actualizar** dentro de la propia app para descargar e instalar nuevas versiones con un toque.

---

## Cómo emitir en Twitch directo (con sonido y chat al oído)

1. Al abrir BlinkLive por primera vez, sigue la guía rápida y pulsa **Permitir** en el aviso de batería para poder llevar el móvil con la pantalla apagada en el bolsillo sin cortes.
2. Conecta la app con **Meta AI** y ponte tus gafas.
3. Pulsa **Emitir en Twitch**:
   - Escribe el nombre de tu canal (por ejemplo `tu_canal`).
   - Pega tu **Clave de transmisión (Stream Key)** de Twitch (solo hace falta la primera vez).
   - Deja activado **Chat de Twitch al oído** si quieres escuchar los mensajes del chat por voz en tus gafas (puedes pulsar **Probar voz** antes de salir).
4. Pulsa **Emitir ahora en Twitch**, concede permiso de micrófono y bloquea la pantalla del móvil tranquilo. Si necesitas parar sin desbloquear el móvil, pulsa **Detener** en la notificación de BlinkLive.

---

## Cómo transmitir en Discord Android

1. Conecta tus gafas y pulsa **Iniciar vista de gafas**.
2. Abre **Discord**, entra en tu canal de voz y pulsa **Compartir pantalla** (en Android 14+ elige **"Una sola app"** → **BlinkLive**).
3. Vuelve a **BlinkLive** y entra en **Modo Limpio Discord** para ocultar todos los controles. Toca la pantalla una vez cuando quieras volver a verlos.

---

## Cómo transmitir en OBS Studio / PC (Wi-Fi local)

1. Conecta el móvil y el PC a la misma red Wi-Fi (o al punto de acceso del móvil).
2. Pulsa el icono de **Wi-Fi / OBS** y activa el servidor.
3. En **OBS Studio**, añade **Fuentes → Navegador** con la URL mostrada (`http://<IP>:8080/`) o una fuente multimedia con `http://<IP>:8080/stream`.

---

## Simulador (probar sin gafas)

Incluye un modo **Simulador (sin gafas)** basado en `MockDeviceKit` para probar la emisión con la cámara del móvil o un vídeo local H.265/HEVC antes de conectar unas gafas físicas.

---

## Idiomas incluidos

Autodetección del idioma del móvil, botón rápido **EN ↔ Sistema** y selector manual para 15 idiomas: Español, English, 简体中文, 日本語, 한국어, Deutsch, Français, Português, हिन्दी, العربية (RTL), Русский, Italiano, Bahasa Indonesia, Türkçe y Polski.

---

## Compilar desde código fuente

```powershell
$env:JAVA_HOME = "C:\ruta\a\tu\jdk-21"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
.\gradlew.bat testDebugUnitTest assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/app-debug.apk`.

---

## Licencia

Código visible para uso personal y no comercial, con atribución obligatoria. Consulta [LICENSE](LICENSE).

Proyecto independiente, sin relación con Meta, Ray-Ban, Twitch ni Discord. Sus marcas pertenecen a sus propietarios.
