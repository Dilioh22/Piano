/* Puente Web MIDI para el APK: usa la API MIDI nativa de Android (objeto AndroidMidi).
   En un navegador normal no hace nada. */
(function () {
  'use strict';
  var N = window.AndroidMidi;
  if (!N) return;

  var acceso = null;
  var esperando = [];
  var ya = false;

  function largo(s) {
    var hi = s & 0xF0;
    if (hi === 0xC0 || hi === 0xD0) return 2;
    if (hi >= 0x80 && hi < 0xF0) return 3;
    if (s === 0xF1 || s === 0xF3) return 2;
    if (s === 0xF2) return 3;
    return 1;
  }
  function aBytes(hex) {
    var o = [];
    for (var i = 0; i + 1 < hex.length; i += 2) o.push(parseInt(hex.substr(i, 2), 16));
    return o;
  }
  function aHex(arr) {
    var s = '';
    for (var i = 0; i < arr.length; i++) { var b = arr[i] & 255; s += (b < 16 ? '0' : '') + b.toString(16); }
    return s;
  }

  function emitir(p, m) {
    if (typeof p.onmidimessage !== 'function') return;
    var ev = { type: 'midimessage', data: new Uint8Array(m), target: p, currentTarget: p, timeStamp: performance.now() };
    try { p.onmidimessage(ev); } catch (e) { console.error(e); }
  }
  /* Separa los mensajes que llegan juntos; los SysEx se juntan hasta F7. */
  function procesar(p, bytes) {
    for (var i = 0; i < bytes.length; i++) {
      var b = bytes[i];
      if (b >= 0xF8) { emitir(p, [b]); continue; }
      if (b === 0xF0) { p._m = [b]; p._falta = -1; p._run = 0; continue; }
      if (b === 0xF7) {
        if (p._m && p._falta === -1) { p._m.push(b); emitir(p, p._m); }
        p._m = null; continue;
      }
      if (b & 0x80) {
        p._run = b < 0xF0 ? b : 0;
        p._m = [b]; p._falta = largo(b) - 1;
        if (p._falta === 0) { emitir(p, p._m); p._m = null; }
        continue;
      }
      if (!p._m) {
        if (!p._run) continue;
        p._m = [p._run]; p._falta = largo(p._run) - 1;
      }
      p._m.push(b);
      if (p._falta > 0) {
        p._falta--;
        if (p._falta === 0) { emitir(p, p._m); p._m = null; }
      }
    }
  }

  function avisar(p) {
    var ev = { type: 'statechange', port: p, target: acceso, currentTarget: acceso };
    if (typeof p.onstatechange === 'function') { try { p.onstatechange(ev); } catch (e) { console.error(e); } }
    if (acceso && typeof acceso.onstatechange === 'function') { try { acceso.onstatechange(ev); } catch (e) { console.error(e); } }
  }

  function nuevoPuerto(tipo, d, idx, total) {
    var nombre = d.name + (total > 1 ? ' ' + (idx + 1) : '');
    var p = {
      id: d.id + ':' + tipo + ':' + idx, name: nombre, manufacturer: d.manufacturer || '',
      type: tipo, version: '1.0', state: 'connected', connection: 'open',
      onstatechange: null, _dev: d.id, _idx: idx, _m: null, _falta: 0, _run: 0,
      open: function () { return Promise.resolve(p); },
      close: function () { return Promise.resolve(p); },
      addEventListener: function () {}, removeEventListener: function () {}
    };
    if (tipo === 'input') {
      p.onmidimessage = null;
    } else {
      p.send = function (data, ts) {
        var hex = aHex(Array.prototype.slice.call(data));
        var espera = ts ? ts - performance.now() : 0;
        if (espera > 1) setTimeout(function () { N.enviar(d.id, idx, hex); }, espera);
        else N.enviar(d.id, idx, hex);
      };
      p.clear = function () {};
    }
    return p;
  }

  window.__midiNative = {
    add: function (d) {
      if (!acceso) return;
      var nuevos = [], k, p;
      for (k = 0; k < d.ins; k++) { p = nuevoPuerto('input', d, k, d.ins); acceso.inputs.set(p.id, p); nuevos.push(p); }
      for (k = 0; k < d.outs; k++) { p = nuevoPuerto('output', d, k, d.outs); acceso.outputs.set(p.id, p); nuevos.push(p); }
      nuevos.forEach(avisar);
    },
    remove: function (id) {
      if (!acceso) return;
      var viejos = [];
      [acceso.inputs, acceso.outputs].forEach(function (m) {
        m.forEach(function (p) { if (p._dev === id) viejos.push([m, p]); });
      });
      viejos.forEach(function (x) { x[1].state = 'disconnected'; x[1].connection = 'closed'; });
      viejos.forEach(function (x) { avisar(x[1]); });
      viejos.forEach(function (x) { x[0].delete(x[1].id); });
    },
    rx: function (id, idx, hex) {
      if (!acceso) return;
      var p = acceso.inputs.get(id + ':input:' + idx);
      if (p) procesar(p, aBytes(hex));
    },
    listo: function () {
      var l = esperando; esperando = [];
      l.forEach(function (f) { f(); });
    }
  };

  navigator.requestMIDIAccess = function () {
    return new Promise(function (resolve) {
      if (!acceso) {
        acceso = {
          inputs: new Map(), outputs: new Map(), sysexEnabled: true, onstatechange: null,
          addEventListener: function () {}, removeEventListener: function () {}
        };
      }
      var hecho = false;
      function fin() { if (hecho) return; hecho = true; resolve(acceso); }
      esperando.push(fin);
      setTimeout(fin, 2000);
      try { N.iniciar(); } catch (e) { fin(); }
    });
  };

  /* Guardar archivos: en WebView no funcionan las descargas de blob:, se pasan al código nativo. */
  function guardarBlob(url, nombre) {
    fetch(url).then(function (r) { return r.blob(); }).then(function (b) {
      var fr = new FileReader();
      fr.onload = function () {
        var s = String(fr.result);
        N.guardar(nombre, s.slice(s.indexOf(',') + 1), b.type || 'application/octet-stream');
      };
      fr.readAsDataURL(b);
    }).catch(function (e) { console.error(e); });
  }
  function interceptar(a) {
    if (a && a.hasAttribute('download') && /^blob:/.test(a.href)) {
      guardarBlob(a.href, a.getAttribute('download') || 'archivo');
      return true;
    }
    return false;
  }
  var clickOriginal = HTMLAnchorElement.prototype.click;
  HTMLAnchorElement.prototype.click = function () {
    if (interceptar(this)) return;
    clickOriginal.call(this);
  };
  document.addEventListener('click', function (e) {
    var a = e.target && e.target.closest ? e.target.closest('a[download]') : null;
    if (a && interceptar(a)) { e.preventDefault(); e.stopPropagation(); }
  }, true);
})();
