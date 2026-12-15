// Dir3 offline image reader: Tesseract (WASM) for Arabic+English text, jsQR for QR codes. No network.
(function () {
  var base = location.href.replace(/[^/]*$/, '');
  var workerP = null;
  function bridge(fn, a, b) { try { if (window.MstBridge) window.MstBridge[fn](a, b); } catch (e) {} }
  function getWorker() {
    if (!workerP) {
      workerP = Tesseract.createWorker('ara+eng', 1, {
        workerPath: base + 'worker.min.js',
        corePath: base + 'core',
        langPath: base + 'lang',
        gzip: false,
        cacheMethod: 'none',
        workerBlobURL: false,
        logger: function (m) {
          if (m && typeof m.progress === 'number') {
            var p = m.status === 'recognizing text' ? 40 + Math.round(m.progress * 60) : Math.round(m.progress * 40);
            bridge('onProgress', p, m.status || '');
          }
        }
      }).then(function (w) {
        return w.setParameters({ preserve_interword_spaces: '1', tessedit_pageseg_mode: '3' }).then(function () { return w; });
      });
      workerP.catch(function () { workerP = null; });
    }
    return workerP;
  }
  function loadImage(src) {
    return new Promise(function (res, rej) {
      var im = new Image();
      im.onload = function () { res(im); };
      im.onerror = function () { rej(new Error('image')); };
      im.src = src;
    });
  }
  function canvasFor(im, scale) {
    var c = document.createElement('canvas');
    c.width = Math.max(1, Math.round(im.naturalWidth * scale));
    c.height = Math.max(1, Math.round(im.naturalHeight * scale));
    var x = c.getContext('2d', { willReadFrequently: true });
    x.imageSmoothingQuality = 'high';
    x.fillStyle = '#fff'; x.fillRect(0, 0, c.width, c.height);
    x.drawImage(im, 0, 0, c.width, c.height);
    return c;
  }
  function meanLum(d) {
    var s = 0, n = 0;
    for (var i = 0; i < d.length; i += 16) { s += 0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2]; n++; }
    return n ? s / n : 255;
  }
  function grayInvert(c, invert) {
    var x = c.getContext('2d', { willReadFrequently: true });
    var img = x.getImageData(0, 0, c.width, c.height), d = img.data;
    for (var i = 0; i < d.length; i += 4) {
      var g = 0.299 * d[i] + 0.587 * d[i + 1] + 0.114 * d[i + 2];
      if (invert) g = 255 - g;
      d[i] = d[i + 1] = d[i + 2] = g;
    }
    x.putImageData(img, 0, 0);
  }
  function findQr(im) {
    var out = [];
    var tries = [Math.min(1, 1200 / Math.max(im.naturalWidth, im.naturalHeight)), Math.min(1, 700 / Math.max(im.naturalWidth, im.naturalHeight))];
    for (var t = 0; t < tries.length && out.length === 0; t++) {
      var c = canvasFor(im, tries[t]);
      var d = c.getContext('2d', { willReadFrequently: true }).getImageData(0, 0, c.width, c.height);
      var r = jsQR(d.data, d.width, d.height, { inversionAttempts: 'attemptBoth' });
      if (r && r.data) out.push(r.data);
    }
    return out;
  }
  window.dir3Run = function (src) {
    var t0 = Date.now();
    return loadImage(src).then(function (im) {
      var qr = [];
      try { qr = findQr(im); } catch (e) {}
      var w = im.naturalWidth, h = im.naturalHeight;
      var scale = Math.min(2.5, Math.max(0.5, 1600 / w));
      if (h * scale > 9000) scale = 9000 / h;
      var c = canvasFor(im, scale);
      var x = c.getContext('2d', { willReadFrequently: true });
      var lum = meanLum(x.getImageData(0, 0, c.width, c.height).data);
      var inverted = lum < 110;
      grayInvert(c, inverted);
      return getWorker().then(function (worker) {
        return worker.recognize(c);
      }).then(function (r) {
        var res = { ok: true, text: (r.data.text || '').trim(), conf: Math.round(r.data.confidence || 0), qr: qr, inverted: inverted, ms: Date.now() - t0, w: w, h: h };
        var s = JSON.stringify(res);
        bridge('onResult', s);
        return s;
      });
    }).catch(function (e) {
      var s = JSON.stringify({ ok: false, error: String(e && e.message || e) });
      bridge('onResult', s);
      return s;
    });
  };
  window.dir3Warm = function () { getWorker().then(function () { bridge('onProgress', 40, 'ready'); }, function () {}); };
})();
