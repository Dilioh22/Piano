package com.dilio.psr720;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.midi.MidiDevice;
import android.media.midi.MidiDeviceInfo;
import android.media.midi.MidiInputPort;
import android.media.midi.MidiManager;
import android.media.midi.MidiOutputPort;
import android.media.midi.MidiReceiver;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import android.webkit.JavascriptInterface;
import android.webkit.WebView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Expone la API MIDI de Android a la página como el objeto AndroidMidi. */
public class MidiBridge {
    private static class Abierto {
        MidiDevice dispositivo;
        MidiInputPort[] entradas;   // la app envía al piano por estos puertos
        MidiOutputPort[] salidas;   // el piano envía a la app por estos puertos
    }

    private final Context ctx;
    private final WebView web;
    private final MidiManager mm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<Integer, Abierto> abiertos = new ConcurrentHashMap<>();
    private final Set<Integer> abriendo = new HashSet<>();   // solo en el hilo principal
    private final ExecutorService envio = Executors.newSingleThreadExecutor();
    private boolean registrado = false;
    private int pendientes = 0;

    private final MidiManager.DeviceCallback callback = new MidiManager.DeviceCallback() {
        @Override public void onDeviceAdded(MidiDeviceInfo info) { abrir(info); }
        @Override public void onDeviceRemoved(MidiDeviceInfo info) { cerrar(info.getId()); }
    };

    public MidiBridge(Context ctx, WebView web) {
        this.ctx = ctx;
        this.web = web;
        this.mm = ctx.getPackageManager().hasSystemFeature(PackageManager.FEATURE_MIDI)
                ? (MidiManager) ctx.getSystemService(Context.MIDI_SERVICE) : null;
    }

    private void js(final String codigo) {
        ui.post(new Runnable() {
            @Override public void run() { web.evaluateJavascript(codigo, null); }
        });
    }

    @JavascriptInterface
    public void iniciar() {
        ui.post(new Runnable() {
            @Override public void run() {
                if (mm == null) { js("window.__midiNative.listo()"); return; }
                if (!registrado) { mm.registerDeviceCallback(callback, ui); registrado = true; }
                MidiDeviceInfo[] lista = mm.getDevices();
                for (MidiDeviceInfo info : lista) {
                    if (!abiertos.containsKey(info.getId()) && !abriendo.contains(info.getId())) abrir(info);
                }
                if (pendientes == 0) js("window.__midiNative.listo()");
            }
        });
    }

    private void abrir(final MidiDeviceInfo info) {
        if (mm == null || info.getType() == MidiDeviceInfo.TYPE_VIRTUAL) return;
        final int id = info.getId();
        if (abiertos.containsKey(id) || abriendo.contains(id)) return;
        abriendo.add(id);
        pendientes++;
        mm.openDevice(info, new MidiManager.OnDeviceOpenedListener() {
            @Override public void onDeviceOpened(MidiDevice dev) {
                abriendo.remove(id);
                pendientes--;
                if (dev != null) conectar(info, dev);
                if (pendientes == 0) js("window.__midiNative.listo()");
            }
        }, ui);
    }

    private void conectar(MidiDeviceInfo info, MidiDevice dev) {
        final int id = info.getId();
        Abierto a = new Abierto();
        a.dispositivo = dev;
        int nEnt = info.getInputPortCount();
        int nSal = info.getOutputPortCount();
        a.entradas = new MidiInputPort[nEnt];
        a.salidas = new MidiOutputPort[nSal];
        int okEnt = 0, okSal = 0;
        for (int i = 0; i < nEnt; i++) {
            a.entradas[i] = dev.openInputPort(i);
            if (a.entradas[i] != null) okEnt++;
        }
        for (int i = 0; i < nSal; i++) {
            final int puerto = i;
            MidiOutputPort op = dev.openOutputPort(i);
            a.salidas[i] = op;
            if (op != null) {
                okSal++;
                op.connect(new MidiReceiver() {
                    @Override public void onSend(byte[] msg, int offset, int count, long timestamp) {
                        StringBuilder sb = new StringBuilder(count * 2);
                        for (int k = offset; k < offset + count; k++) {
                            sb.append(Character.forDigit((msg[k] >> 4) & 15, 16)).append(Character.forDigit(msg[k] & 15, 16));
                        }
                        js("window.__midiNative.rx(" + id + "," + puerto + ",'" + sb + "')");
                    }
                });
            }
        }
        abiertos.put(id, a);
        Bundle p = info.getProperties();
        String producto = p.getString(MidiDeviceInfo.PROPERTY_PRODUCT);
        String nombre = (producto != null && !producto.isEmpty()) ? producto : p.getString(MidiDeviceInfo.PROPERTY_NAME);
        if (nombre == null || nombre.isEmpty()) nombre = "Dispositivo MIDI";
        String fab = p.getString(MidiDeviceInfo.PROPERTY_MANUFACTURER);
        try {
            JSONObject o = new JSONObject();
            o.put("id", id);
            o.put("name", nombre);
            o.put("manufacturer", fab == null ? "" : fab);
            o.put("ins", okSal);     // entradas de Web MIDI = puertos de salida de Android
            o.put("outs", okEnt);    // salidas de Web MIDI = puertos de entrada de Android
            js("window.__midiNative.add(" + o.toString() + ")");
        } catch (Exception ignorada) { }
    }

    private void cerrar(int id) {
        Abierto a = abiertos.remove(id);
        if (a == null) return;
        for (MidiOutputPort op : a.salidas) { if (op != null) try { op.close(); } catch (IOException ignorada) { } }
        for (MidiInputPort ip : a.entradas) { if (ip != null) try { ip.close(); } catch (IOException ignorada) { } }
        try { a.dispositivo.close(); } catch (IOException ignorada) { }
        js("window.__midiNative.remove(" + id + ")");
    }

    @JavascriptInterface
    public void enviar(int id, int puerto, String hex) {
        final Abierto a = abiertos.get(id);
        if (a == null || puerto < 0 || puerto >= a.entradas.length || a.entradas[puerto] == null) return;
        final MidiInputPort ip = a.entradas[puerto];
        final byte[] datos = new byte[hex.length() / 2];
        for (int i = 0; i < datos.length; i++) datos[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        envio.execute(new Runnable() {
            @Override public void run() {
                try { ip.send(datos, 0, datos.length); } catch (IOException ignorada) { }
            }
        });
    }

    @JavascriptInterface
    public void guardar(final String nombre, final String base64, final String mime) {
        ui.post(new Runnable() {
            @Override public void run() {
                String limpio = nombre.replaceAll("[\\\\/:*?\"<>|]", "_");
                try {
                    byte[] datos = Base64.decode(base64, Base64.DEFAULT);
                    String donde;
                    if (Build.VERSION.SDK_INT >= 29) {
                        ContentValues v = new ContentValues();
                        v.put(MediaStore.Downloads.DISPLAY_NAME, limpio);
                        v.put(MediaStore.Downloads.MIME_TYPE, mime);
                        v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                        Uri uri = ctx.getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
                        if (uri == null) throw new IOException("sin destino");
                        OutputStream os = ctx.getContentResolver().openOutputStream(uri);
                        try { os.write(datos); } finally { os.close(); }
                        donde = "Descargas";
                    } else {
                        File dir = ctx.getExternalFilesDir(null);
                        File f = new File(dir, limpio);
                        FileOutputStream os = new FileOutputStream(f);
                        try { os.write(datos); } finally { os.close(); }
                        donde = f.getParent();
                    }
                    Toast.makeText(ctx, "Guardado en " + donde + ": " + limpio, Toast.LENGTH_LONG).show();
                } catch (Exception e) {
                    Toast.makeText(ctx, "No se pudo guardar: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    public void liberar() {
        if (mm != null && registrado) { try { mm.unregisterDeviceCallback(callback); } catch (Exception ignorada) { } }
        for (Integer id : abiertos.keySet()) cerrar(id);
        envio.shutdown();
    }
}
