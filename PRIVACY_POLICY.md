# Política de Privacidad / Privacy Policy — SleepAlarm (Wear OS)

**Aplicación / App:** SleepAlarm (`com.sleepalarm.app`)  
**Fecha de vigencia / Effective date:** 31 de diciembre de 2026 / December 31, 2026  
**Contacto / Contact:** [jcantero1998@gmail.com](mailto:jcantero1998@gmail.com)

---

## Español

SleepAlarm es una aplicación independiente (*standalone*) para relojes Wear OS diseñada para detectar cuándo te quedas dormido y ajustar tu alarma tras una duración objetivo, respetando siempre una hora límite de seguridad.

### 1. Datos que recopilamos o compartimos
**Ninguno.** SleepAlarm funciona **100 % en local** en tu reloj:
- **No** solicita el permiso `INTERNET`.
- **No** dispone de servidores propios, cuentas de usuario ni sincronización en la nube.
- **No** incluye anuncios, identificadores de publicidad ni herramientas de analítica o seguimiento de terceros.
- **No** vende, alquila ni comparte ningún dato personal o de salud con terceros.

### 2. Sensores y datos de salud procesados localmente
Todos los datos se procesan exclusivamente en el propio reloj y nunca salen del dispositivo:
- **Actividad física y detección de sueño (`ACTIVITY_RECOGNITION` y AndroidX Health Services `USER_ACTIVITY_ASLEEP`):** se utilizan únicamente mientras la alarma está armada para detectar cuándo comienza el sueño (`info.stateChangeTime`) y calcular la hora de despertar. En cuanto se detecta el sueño, el listener se desregistra.
- **Frecuencia cardíaca opcional (`READ_HEART_RATE` / `READ_HEALTH_DATA_IN_BACKGROUND`, y `BODY_SENSORS` / `BODY_SENSORS_BACKGROUND` en versiones anteriores):** se usa de forma pasiva a través de AndroidX Health Services únicamente para mejorar la fiabilidad del evento `USER_ACTIVITY_ASLEEP` en Wear OS. No se almacena tu historial de pulsaciones.
- **Acelerómetro (opcional):** solo se activa durante los últimos 15–30 minutos previos a la alarma si activas manualmente la **Ventana inteligente** en *Ajustes*.
- **Alarmas exactas, notificaciones y servicio en primer plano (`USE_EXACT_ALARM`, `USE_FULL_SCREEN_INTENT`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_HEALTH`, `VIBRATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`):** se utilizan estrictamente para garantizar que la alarma suene, vibre, se muestre en pantalla completa aunque el reloj esté bloqueado y se restaure tras un reinicio.

### 3. Almacenamiento local y eliminación de datos
SleepAlarm guarda únicamente en el almacenamiento privado del reloj (**Jetpack DataStore**):
- Preferencias de usuario (duración objetivo, hora límite, perfiles, vibración, posponer, ventana inteligente y recordatorio).
- Estado de la alarma activa.
- Historial local de las últimas **7 noches**.
- Registro local de los últimos **12 eventos de diagnóstico del sensor**.

Puedes borrar el historial y el diagnóstico en cualquier momento desde la propia aplicación (*Historial* → borrar / *Ajustes → Diagnóstico del sensor* → *Borrar registro*), o eliminar todos los datos desde los ajustes del sistema o desinstalando la aplicación.

### 4. Privacidad de menores
SleepAlarm está destinada a usuarios **mayores de 18 años** y no recopila conscientemente datos de menores.

### 5. Cambios y contacto
Si esta política cambia en el futuro, la versión actualizada se publicará en esta misma página indicando la nueva fecha de vigencia. Para cualquier consulta, escribe a **[jcantero1998@gmail.com](mailto:jcantero1998@gmail.com)**.

---

## English

SleepAlarm is a standalone Wear OS app designed to detect when you fall asleep and adjust your alarm to wake you up after a target sleep duration, always respecting a safety fallback time.

### 1. Data We Collect or Share
**None.** SleepAlarm operates **100% locally** on your watch:
- It does **not** request the `INTERNET` permission.
- It has **no** servers, user accounts, or cloud sync.
- It contains **no** ads, advertising IDs, or third-party analytics/tracking SDKs.
- It does **not** sell, rent, or share any personal or health data with anyone.

### 2. Sensors and Health Data Processed Locally
All data is processed strictly on-device and never leaves your watch:
- **Physical activity and sleep detection (`ACTIVITY_RECOGNITION` and AndroidX Health Services `USER_ACTIVITY_ASLEEP`):** used only while an alarm is armed to detect sleep onset (`info.stateChangeTime`) and calculate your wake-up time. The listener is unregistered as soon as sleep is detected.
- **Optional heart rate (`READ_HEART_RATE` / `READ_HEALTH_DATA_IN_BACKGROUND`, and `BODY_SENSORS` / `BODY_SENSORS_BACKGROUND` on older versions):** used passively via AndroidX Health Services solely to improve `USER_ACTIVITY_ASLEEP` detection reliability on Wear OS. Your heart-rate history is not stored.
- **Accelerometer (optional):** used only during the final 15–30 minutes before wake-up if you manually enable the **Smart Window** option in *Settings*.
- **Exact alarms, notifications, and foreground services (`USE_EXACT_ALARM`, `USE_FULL_SCREEN_INTENT`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK`, `FOREGROUND_SERVICE_HEALTH`, `VIBRATE`, `WAKE_LOCK`, `RECEIVE_BOOT_COMPLETED`):** used strictly to ensure the alarm rings, vibrates, displays full screen on a locked watch, and survives device reboots.

### 3. Local Storage and Data Deletion
SleepAlarm stores data exclusively in private on-device storage (**Jetpack DataStore**):
- User preferences (target duration, fallback time, profiles, vibration, snooze, smart window, and bedtime reminder).
- Current active alarm state.
- Local history of the last **7 nights**.
- Local log of the last **12 sensor diagnostic events**.

You can delete history and diagnostics anytime inside the app (*History* → clear / *Settings → Sensor diagnostics* → *Clear log*), or erase all app data via Wear OS system settings or by uninstalling the app.

### 4. Children's Privacy
SleepAlarm is intended for users **aged 18 and over** and does not knowingly collect any data from children.

### 5. Changes and Contact
Any future updates to this policy will be posted on this page with an updated effective date. For questions, contact **[jcantero1998@gmail.com](mailto:jcantero1998@gmail.com)**.
