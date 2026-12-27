# Panel MIDI PSR-SX720

App web para conectar tu Yamaha PSR-SX720 a una tablet Android por USB.

## Qué incluye

**Tocar**
- Conexión automática por USB MIDI (cable al puerto USB TO HOST del piano)
- Monitor en vivo de notas, velocidad y canal
- Detector de acordes (se ve debajo del teclado)
- Teclado táctil de 61 teclas que toca el piano
- Volumen, sonido GM, sustain, silenciar todo
- Sonido en la tablet (sintetizador propio, opcional)
- Grabar, guardar `.mid`, cargar y reproducir
- **Avanzado: SysEx** (opcional, con permiso aparte): identificar el piano, volumen general estándar y envío manual de mensajes en hexadecimal con seguro

**Practicar**
- Notas que caen sobre el teclado con cualquier `.mid`
- Modo Escuchar, Esperar nota y Ritmo con precisión
- Mano derecha, izquierda o ambas
- Velocidad de 25 % a 150 %, bucle A–B, transposición
- **Partitura simplificada** generada del MIDI, con cabezal que sigue la reproducción (sin silencios, ligaduras ni puntillos)
- Metrónomo con tap tempo
- Progreso guardado en la tablet (tiempo y mejor precisión por canción)

## Sobre SysEx

Chrome pide un permiso extra para SysEx. La app solo lo pide cuando pulsas **Activar SysEx**.
Los mensajes propios de Yamaha (estilos, registros, etc.) están en la Data List y el Reference Manual del PSR-SX720; no vienen incluidos aquí porque no pude confirmarlos. El volumen general usa un mensaje estándar de MIDI y el piano puede ignorarlo.

## Cómo publicarla (necesita https)

Web MIDI solo funciona en Chrome y desde una dirección `https://`. Elige una:

- **Vercel**: sube esta carpeta (`vercel --prod`, o arrástrala en vercel.com/new).
- **Netlify**: arrastra la carpeta en app.netlify.com/drop.
- **GitHub Pages**: sube los archivos a un repositorio y activa Pages.

## Instalar en la tablet

1. Abre la dirección en Chrome para Android.
2. Pulsa **Instalar app** (arriba a la derecha) o menú ⋮ → Instalar app.
3. Acepta el permiso MIDI cuando Chrome lo pida.

Una vez instalada abre a pantalla completa y funciona sin conexión.

## Archivos

- `index.html`: toda la app
- `manifest.webmanifest`, `icon-*.png`: instalación como app
- `sw.js`: copia sin conexión; al subir una versión nueva basta con reemplazar los archivos (cambia `CACHE` en `sw.js` si quieres forzar la actualización)
