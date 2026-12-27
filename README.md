# BlinkLive (Android)

[![Ko-fi](https://img.shields.io/badge/Ko--fi-Apoyar-FF5E5B?logo=ko-fi&logoColor=white)](https://ko-fi.com/oscarlosu)

> **Versión de prueba.** Ya se ha visto el vídeo en directo con unas gafas reales. El uso prolongado, Discord y OBS están pendientes de comprobar.

Aplicación Android nativa (Kotlin + Jetpack Compose) construida con el **Meta Wearables Device Access Toolkit (DAT) v1.2.0** para transmitir la cámara POV de tus **Ray-Ban Meta Gen 3** en:

1. **Discord Android (100% móvil):** mediante el **Modo Limpio Discord** (pantalla completa inmersiva sin botones ni barras) usando la opción *"Compartir pantalla → Una sola app"* de Discord.
2. **OBS Studio / Discord de PC (Wi-Fi local):** mediante el servidor **MJPEG HTTP** integrado en el propio móvil, sin cables ni servicios externos.

---

## Requisitos previos

- Móvil Android **12 o superior** (`minSdk 31`).
- Gafas **Ray-Ban Meta Gen 3** (también compatible con otros modelos soportados por Meta DAT) emparejadas con la app **Meta AI**.
- **Modo Desarrollador activado en Meta AI:**
  1. Abre la app **Meta AI**.
  2. Ve a **Ajustes → Información de la app**.
  3. Pulsa **5 veces** sobre el número de versión.
  4. Activa el interruptor **Modo Desarrollador**.
- **Cuenta de desarrollador verificada:** desde el 9 de diciembre de 2026 Meta la exige para activar el Modo Desarrollador. En el [Wearables Developer Center](https://wearables.developer.meta.com/docs/develop/verification/), verifica tu identidad en **Team → Verification** y vincula la cuenta que usas en Meta AI en **Team → Members → Connect**.

---

## Instalar la app

1. En el móvil, abre [Releases](https://github.com/BlinkLive-App/BlinkLive/releases) y descarga el archivo `.apk` más reciente.
2. Ábrelo y acepta la instalación. Si Android te lo pide, permite *"Instalar apps desconocidas"*.

---
## Cómo transmitir en Discord Android

1. Abre **BlinkLive**, concede los permisos de Bluetooth y pulsa **Conectar con Meta AI** (la primera vez se abrirá Meta AI para autorizar la app).
2. Ponte tus **Ray-Ban Meta Gen 3** y pulsa **Iniciar transmisión**. Si te pide permiso de cámara en Meta AI, acéptalo.
3. Abre **Discord**, únete a tu llamada o canal de voz y pulsa **Compartir pantalla**.
   - En **Android 14 o superior**, elige **"Una sola app"** y selecciona **BlinkLive** (así tus amigos no verán tus notificaciones ni otras apps).
4. Vuelve a **BlinkLive** y pulsa **Modo Limpio Discord** para ocultar controles y barras. Toca la pantalla una vez si necesitas volver a mostrar los controles.
   - *Consejo de audio:* en Discord móvil elige tus gafas como dispositivo de audio Bluetooth para usar su micrófono y altavoces.

---

## Cómo transmitir en OBS Studio y Discord de PC (Wi-Fi local)

1. Conecta el móvil y el PC a la **misma red Wi-Fi** (o usa el punto de acceso del móvil).
2. Dentro de la app pulsa el icono de **Wi-Fi / OBS** y activa el servidor.
3. Copia la URL mostrada (por ejemplo `http://<IP>:8080/`).
4. En **OBS Studio**:
   - Añade **Fuentes → Navegador** y pega la URL (recomendado ajustar ancho/alto a `504×896` o `720×1280`, o según la rotación).
   - *(Alternativa)* Usa `http://<IP>:8080/stream` en una Fuente Multimedia / VLC.
   - Pulsa **Iniciar cámara virtual** en OBS.
5. En **Discord de PC**, ve a *Ajustes → Voz y vídeo → Cámara* y selecciona **OBS Virtual Camera**.
6. *(Opcional)* Pulsa **Modo Pantalla Negra (ahorro OBS)** en el móvil para apagar casi por completo la pantalla OLED mientras sigues emitiendo por Wi-Fi.

---

## Simulador (probar sin gafas)

Tanto en la pantalla de inicio como en la pantalla principal tienes un botón de **Simulador (sin gafas)** basado en `MockDeviceKit` de Meta. Permite activar unas Ray-Ban Meta virtuales y usar la cámara del móvil o un vídeo local H.265/HEVC para probar el Modo Limpio y el servidor Wi-Fi de OBS.

---

## Credenciales para distribución fuera del Modo Desarrollador

En **Modo Desarrollador** de Meta AI la app funciona con los valores `"0"` en `local.properties`:

```properties
mwdat_application_id=0
mwdat_client_token=0
```

Si en el futuro registras tu app en el [Meta Wearables Developer Center](https://wearables.developer.meta.com/), sustituye esos dos valores en `local.properties` y vuelve a compilar.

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

Proyecto independiente, sin relación con Meta, Ray-Ban ni Discord. Sus marcas pertenecen a sus propietarios.
