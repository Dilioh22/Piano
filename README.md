# Panel MIDI PSR-SX720 (APK)

App Android que envuelve el panel web y usa la API MIDI nativa de Android para hablar con el piano por USB.
El APK se compila solo con GitHub Actions y queda en `apk/PanelMIDI-PSR-SX720.apk`.

- Código de la app web: `app/src/main/assets/web/`
- Puente MIDI nativo: `app/src/main/java/com/dilio/psr720/MidiBridge.java` y `midi-bridge.js`
