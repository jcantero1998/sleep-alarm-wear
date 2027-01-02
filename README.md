# SleepAlarm (Wear OS)

Aplicación nativa e independiente (*standalone*) para **Wear OS** escrita en **Kotlin** que detecta automáticamente cuándo te quedas dormido mediante AndroidX Health Services y te despierta tras una duración objetivo configurable, respetando siempre una hora límite de seguridad (*fallback*).

- **Application ID:** `com.sleepalarm.app`
- **Namespace Kotlin:** `com.sleepalarm.wear`
- **Versión actual:** `1.1.2` (`versionCode = 6`)

---

## Características principales

- **Máquina de estados persistida (`AlarmStatus`)** en Jetpack DataStore:
  - `IDLE`: perfiles rápidos (`L–V` / `Fin de sem.`), selector rotatorio con presets de ciclos (`6h`, `7h 30m`, `9h`), vista previa de la hora estimada de despertar y acceso a **Siesta rápida**, **Historial** y **Ajustes**.
  - `ARMED`: indica que está esperando la detección del sueño, duración objetivo, hora límite garantizada y botón **Cancelar**.
  - `SLEEP_DETECTED`: muestra la hora exacta detectada de inicio de sueño (`info.stateChangeTime`), la hora final calculada, cuenta atrás en vivo y compatibilidad con modo ambiente (AOD).
- **Detección pasiva de bajo consumo (Health Services):**
  - Al pulsar **Crear alarma** se programa de inmediato la alarma de seguridad con `AlarmManager.setAlarmClock()` (soportando cruce de medianoche) y se registra `SleepDetectionService` (`PassiveListenerService`) en modo pasivo —sin `PARTIAL_WAKE_LOCK` ni sensores activos continuos— incluyendo `DataType.HEART_RATE_BPM` cuando el usuario concede permisos de frecuencia cardíaca en primer y segundo plano (`REGISTER_OK` registra `with_hr` o `activity_only`).
  - Al recibir `UserActivityState.USER_ACTIVITY_ASLEEP` en estado `ARMED`, usa estrictamente `info.stateChangeTime` (la hora retroactiva real de inicio del sueño), calcula `finalWakeUp = min(sleepStart + targetDuration, fallbackInstant)`, sobrescribe la alarma en `AlarmManager`, cancela los *flushes* periódicos y desregistra el listener inmediatamente para dejar el consumo de batería prácticamente a cero durante el resto de la noche.
- **Flush periódico y Diagnóstico del sensor:**
  - Mientras está en `ARMED`, `SleepFlushReceiver` programa llamadas a `passiveMonitoringClient.flushAsync()` con `setExactAndAllowWhileIdle` (cada 30 min en modo noche / 10 min en siesta) para evitar que el coprocesador (MCU) retenga eventos durante **Modo descanso / Doze**.
  - Pantalla **Ajustes → Diagnóstico del sensor** (`SensorDiagnosticsScreen`) con los estados reportados por `supportedUserActivityStates`, estado de optimización de batería, botón **Forzar flush ahora** y registro de los últimos 12 eventos reales recibidos (`REGISTER_OK/ERR`, `FLUSH_OK/ERR`, `MANUAL_FLUSH_OK/ERR`, `PASSIVE`, `ASLEEP`, `UNKNOWN`, `PERM_LOST`).
- **Ventana inteligente (opcional):**
  - Desactivada por defecto (`No`). Configurable en **Ajustes** (`No / 15 min / 20 min / 30 min`).
  - Solo durante los últimos N minutos antes de `finalWakeUp` / límite, `SmartWakeWindowService` (`FOREGROUND_SERVICE_HEALTH`) analiza el acelerómetro con batching de 1 s (`LightSleepMovementDetector`) para adelantar la alarma ante movimiento sostenido de sueño ligero. Se cancela automáticamente al cancelar, posponer o usar *Siesta rápida*.
- **Disparo fiable en Modo descanso / Doze:**
  - `AlarmTriggerReceiver` adquiere un `WakeLock` breve y arranca `AlarmRingingService` (Foreground Service `mediaPlayback`) con audio `USAGE_ALARM`, despertar progresivo opcional, patrones de vibración configurables, modo solo vibración y auto-silenciado tras 10 min con notificación de alarma perdida.
  - `AlarmRingActivity` con `showWhenLocked` / `turnScreenOn`, apagado con pulsación prolongada de 1 s (*Mantén para apagar*) y posponer mediante botón físico.
- **Resiliencia y extras Wear OS:**
  - `BootCompletedReceiver` restaura alarmas, listener y flushes tras un reinicio.
  - Tarjeta (`Tile`), complicación de esfera (`SHORT_TEXT` y `LONG_TEXT`), recordatorio nocturno, aviso previo (-30 min), historial local de las últimas 7 noches con retraso de entrega `+Xm` y soporte multi-idioma **Español / Inglés** (`bundle.language.enableSplit = false`).

---

## Stack técnico

- **Lenguaje y build:** Kotlin `2.5.0`, Gradle `9.9.4`, AGP `9.5.3` (Kotlin integrado — no aplicar `org.jetbrains.kotlin.android`), Version Catalog (`gradle/libs.versions.toml`).
- **SDK:** `minSdk = 30`, `compileSdk = 36`, `targetSdk = 36`.
- **UI:** Jetpack Compose para Wear OS (Material 3 `1.5.0`, `ScalingLazyColumn`, `TimeText`, `BasicSwipeToDismissBox`).
- **Sensores y persistencia:** `androidx.health:health-services-client` `1.1.0`, Jetpack DataStore Preferences `1.3.0`.
- **Superficies Wear OS:** Wear Tiles `1.6.2` / ProtoLayout `1.4.2`, Complications `1.3.0`, `androidx.wear:wear` `1.4.0`.
- **Arquitectura:** MVVM ligero con `StateFlow`, corrutinas e inyección de dependencias manual (`AppContainer`).

---

## Estructura del proyecto

```text
app/src/main/java/com/sleepalarm/wear/
├── SleepAlarmApplication.kt
├── di/AppContainer.kt              # Inyección de dependencias manual
├── domain/                         # Lógica pura Kotlin (sin Android UI)
│   ├── AlarmProfile.kt
│   ├── AlarmStatus.kt
│   ├── LightSleepMovementDetector.kt
│   ├── SensorDiagnosticEvent.kt
│   ├── SleepAlarmState.kt
│   ├── SleepHistoryEntry.kt
│   ├── WakeUpCalculation.kt
│   └── WakeUpTimeCalculator.kt
├── data/                           # DataStore y codecs
│   ├── SensorDiagnosticCodec.kt
│   ├── SleepAlarmRepository.kt
│   ├── SleepAlarmStore.kt
│   └── SleepHistoryCodec.kt
├── alarm/                          # Planificación, Health Services y coordinador
│   ├── AlarmRingingStateHolder.kt
│   ├── AlarmScheduler.kt
│   ├── AlarmScheduling.kt
│   ├── AlarmVolumeProvider.kt
│   ├── BatteryStatusProvider.kt
│   ├── SleepAlarmCoordinator.kt
│   ├── SleepMonitorManager.kt
│   ├── SleepMonitoring.kt
│   └── WearSurfaceUpdater.kt
├── service/                        # Servicios en primer plano y Health Services
│   ├── AlarmRingingService.kt
│   ├── SleepDetectionService.kt
│   └── SmartWakeWindowService.kt
├── receiver/                       # AlarmManager y boot
│   ├── AlarmTriggerReceiver.kt
│   ├── BedtimeReminderReceiver.kt
│   ├── BootCompletedReceiver.kt
│   ├── BroadcastReceiverExt.kt
│   ├── PreAlarmReceiver.kt
│   ├── SleepFlushReceiver.kt
│   └── SmartWakeWindowReceiver.kt
├── tile/SleepAlarmTileService.kt
├── complication/SleepAlarmComplicationService.kt
└── ui/                             # Compose Wear OS Material 3
    ├── AlarmRingActivity.kt
    ├── MainActivity.kt
    ├── MainViewModel.kt
    ├── SleepAlarmApp.kt
    ├── TimeFormatters.kt
    ├── components/
    ├── screens/
    └── theme/
app/src/test/                       # 59 tests unitarios (JUnit)
store-assets/                       # Icono, gráfico y capturas opacas para Play Store
```

---

## Compilación, tests y firma (PowerShell)

Configura `JAVA_HOME` y `ANDROID_HOME` (ajustando rutas si tu entorno difiere):

```powershell
$env:JAVA_HOME = 'C:\Program Files\Android\Android Studio\jbr'
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

# Tests unitarios (59/59) y compilación Debug
.\gradlew.bat testDebugUnitTest assembleDebug --console=plain
```

### Firma local de Release (`.aab` para Google Play)

1. Copia `keystore.properties.example` como `keystore.properties` (excluido por `.gitignore`).
2. Rellena `storeFile` (usa barras `/` en Windows), `storePassword`, `keyAlias` y `keyPassword` apuntando a tu upload keystore externa al repositorio.
   - **Nunca** subas `*.keystore`, `*.jks`, `keystore.properties` ni `local.properties` a Git.
3. Compila y verifica la firma:

```powershell
.\gradlew.bat testDebugUnitTest bundleRelease --console=plain

& 'C:\Program Files\Android\Android Studio\jbr\bin\jarsigner.exe' -verify `
  'app\build\outputs\bundle\release\app-release.aab'
```

El bundle firmado se genera en `app\build\outputs\bundle\release\app-release.aab` con R8, `shrinkResources` y reglas ProGuard para Health Services.

---

## Utilidades de depuración

- En builds **`BuildConfig.DEBUG`**:
  - Botón **Simular sueño (-10m)** en la pantalla `ARMED` para probar el flujo completo sin esperar la detección real.
  - Botón **Probar alarma ahora** en **Ajustes** para verificar sonido, vibración y pantalla de alarma.
- En todos los builds (incluyendo release):
  - **Ajustes → Diagnóstico del sensor** permite comprobar las capacidades del reloj, hacer `Forzar flush ahora` y revisar los últimos eventos recibidos por `SleepDetectionService` (`REGISTER_OK` con `with_hr`/`activity_only`, `FLUSH_OK/ERR`, `PASSIVE`, `ASLEEP`, `ASLEEP_STALE`, `ALARM_SET`, `SLEEP_ERR`, `PERM_LOST`).
- En un **emulador Wear OS** (sin esperar a dormir):
  - Tras armar la alarma y esperar ~5 s a que Health Services pase a `AVAILABLE`, puedes inyectar un inicio de sueño sintético y verificar `ASLEEP → ALARM_SET` y `dumpsys alarm` al instante:
    ```powershell
    adb shell am broadcast -a whs.synthetic.user.START_SLEEPING com.google.android.wearable.healthservices
    ```
