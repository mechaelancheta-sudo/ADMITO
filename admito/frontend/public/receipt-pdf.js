/* Admito receipt -> PDF. Runs entirely in the browser (no internet, no library needed).
 * AdmitoPdf.download(visitId, button?)  fetches /api/receipts/<id>, builds a branded A4 PDF and saves it. */
(function (root) {
  'use strict';
  var PW = 595.28, PH = 841.89, M = 40;
  var CORAL = '#e46f58', TEAL = '#103f3b', INK = '#1c2833', GRAY = '#6c7a86', LIGHT = '#eef3f7', LINE = '#d5dde3', GREEN = '#1d8a4e', AMBER = '#b36b00';

  // Helvetica / Helvetica-Bold character widths (1/1000 em) for ASCII 32..126.
  var HW = [278,278,355,556,556,889,667,191,333,333,389,584,278,333,278,278,556,556,556,556,556,556,556,556,556,556,278,278,584,584,584,556,1015,667,667,722,722,667,611,778,722,278,500,667,556,833,722,778,667,778,722,667,611,722,667,944,667,667,611,278,278,278,469,556,333,556,556,500,556,556,278,556,556,222,222,500,222,833,556,556,556,556,333,500,278,556,500,722,500,500,500,334,260,334,584];
  var BW = [278,333,474,556,556,889,722,238,333,333,389,584,278,333,278,278,556,556,556,556,556,556,556,556,556,556,333,333,584,584,584,611,975,722,722,722,722,667,611,778,722,278,556,722,611,833,722,778,667,778,722,667,611,722,667,944,667,667,611,333,278,333,584,556,333,556,611,556,611,556,333,611,611,278,278,556,278,889,611,611,611,611,389,556,333,611,556,778,556,556,500,389,280,389,584];

  function clean(s) {
    return String(s == null ? '' : s)
      .replace(/\u20B1/g, 'PHP ').replace(/[\u2013\u2014]/g, '-').replace(/[\u2018\u2019]/g, "'").replace(/[\u201C\u201D]/g, '"')
      .replace(/\u2026/g, '...').replace(/[\r\n\t]+/g, ' ')
      .replace(/[^\x20-\x7E\xA0-\xFF]/g, '?');
  }
  function width(s, size, bold) {
    var t = bold ? BW : HW, w = 0;
    for (var i = 0; i < s.length; i++) { var c = s.charCodeAt(i); w += (c >= 32 && c <= 126) ? t[c - 32] : 556; }
    return w * size / 1000;
  }
  function fit(s, size, bold, max) {
    s = clean(s);
    if (width(s, size, bold) <= max) return s;
    while (s.length > 1 && width(s + '...', size, bold) > max) s = s.slice(0, -1);
    return s + '...';
  }
  function esc(s) { return clean(s).replace(/\\/g, '\\\\').replace(/\(/g, '\\(').replace(/\)/g, '\\)'); }
  function rgb(hex) {
    var n = parseInt(hex.slice(1), 16);
    return [(n >> 16 & 255) / 255, (n >> 8 & 255) / 255, (n & 255) / 255].map(function (v) { return v.toFixed(3); }).join(' ');
  }
  function num(n) { return (Math.round(n * 100) / 100).toFixed(2); }
  function money(v) { var n = Number(v || 0); return 'PHP ' + n.toFixed(2).replace(/\B(?=(\d{3})+(?!\d))/g, ','); }
  function stamp() { var d = new Date(), p = function (x) { return (x < 10 ? '0' : '') + x; }; return d.getFullYear() + '-' + p(d.getMonth() + 1) + '-' + p(d.getDate()) + ' ' + p(d.getHours()) + ':' + p(d.getMinutes()); }

  /** A page is a list of drawing operators; y is measured from the TOP of the page. */
  var TEXT_SCALE = 1.1;   // makes all receipt text a little bigger
  function Page() { this.ops = []; }
  Page.prototype.rect = function (x, y, w, h, fill, stroke, lw) {
    var o = '';
    if (fill) o += rgb(fill) + ' rg ';
    if (stroke) o += rgb(stroke) + ' RG ' + (lw || 1) + ' w ';
    o += num(x) + ' ' + num(PH - y - h) + ' ' + num(w) + ' ' + num(h) + ' re ' + (fill && stroke ? 'B' : fill ? 'f' : 'S');
    this.ops.push(o);
  };
  Page.prototype.line = function (x1, y1, x2, y2, color, lw) {
    this.ops.push(rgb(color) + ' RG ' + (lw || 0.7) + ' w ' + num(x1) + ' ' + num(PH - y1) + ' m ' + num(x2) + ' ' + num(PH - y2) + ' l S');
  };
  /** align: 'l' (x is left edge), 'r' (x is right edge), 'c' (x is centre). */
  Page.prototype.text = function (s, x, y, size, o) {
    o = o || {};
    s = clean(s);
    size = size * TEXT_SCALE;
    var w = width(s, size, o.bold) + (o.space ? o.space * s.length : 0);
    if (o.align === 'r') x -= w; else if (o.align === 'c') x -= w / 2;
    this.ops.push('BT /' + (o.bold ? 'F2' : 'F1') + ' ' + size + ' Tf ' + rgb(o.color || INK) + ' rg ' + (o.space || 0) + ' Tc ' + num(x) + ' ' + num(PH - y) + ' Td (' + esc(s) + ') Tj ET');
  };
  Page.prototype.image = function (x, y, w, h) {
    this.ops.push('q ' + num(w) + ' 0 0 ' + num(h) + ' ' + num(x) + ' ' + num(PH - y - h) + ' cm /Im1 Do Q');
  };
  Page.prototype.rotatedBox = function (label, cx, cy, deg, color) {
    var size = 22, w = width(label, size, true) + 28, h = 38, a = deg * Math.PI / 180, c = Math.cos(a), s = Math.sin(a);
    this.ops.push('q ' + c.toFixed(4) + ' ' + s.toFixed(4) + ' ' + (-s).toFixed(4) + ' ' + c.toFixed(4) + ' ' + num(cx) + ' ' + num(PH - cy) + ' cm');
    this.ops.push(rgb(color) + ' RG 2.2 w ' + num(-w / 2) + ' ' + num(-h / 2) + ' ' + num(w) + ' ' + num(h) + ' re S');
    this.ops.push('BT /F2 ' + size + ' Tf ' + rgb(color) + ' rg 2 Tc ' + num(-w / 2 + 14) + ' ' + num(-size / 2 + 3) + ' Td (' + esc(label) + ') Tj ET 0 Tc Q');
  };

  /** data: JSON from /api/receipts/<id>.  logo: {w, h, rgb: Uint8Array} or null. Returns a Uint8Array. */
  function build(data, logo) {
    var pages = [], p, y;
    var clinic = data.clinic || 'Admito';

    function header(first) {
      p = new Page(); pages.push(p);
      if (first) {
        p.rect(0, 0, PW, 98, TEAL); p.rect(0, 98, PW, 4, CORAL);
        var x = M;
        if (logo) { p.rect(M - 3, 18, 62, 62, '#ffffff'); p.image(M, 21, 56, 56); x = M + 76; }
        p.text(fit(clinic, 22, true, PW - x - 190), x, 50, 22, { bold: true, color: '#ffffff' });
        p.text('OFFICIAL RECEIPT', x, 68, 9, { color: '#a9c5c1', space: 1.6 });
        p.text('Receipt no.', PW - M, 40, 8.5, { align: 'r', color: '#a9c5c1' });
        p.text(data.receiptNo || '', PW - M, 58, 14, { align: 'r', bold: true, color: '#ffffff' });
        p.text(data.issued || '', PW - M, 74, 8.5, { align: 'r', color: '#a9c5c1' });
        y = 124;
      } else {
        p.rect(0, 0, PW, 40, TEAL); p.rect(0, 40, PW, 2.5, CORAL);
        p.text(fit(clinic, 13, true, 300), M, 25, 13, { bold: true, color: '#ffffff' });
        p.text('Receipt ' + (data.receiptNo || '') + ' (continued)', PW - M, 25, 9, { align: 'r', color: '#a9c5c1' });
        y = 66;
      }
    }
    function ensure(h) { if (y + h > PH - 84) header(false); }

    function info(label, value, x, yy, maxW) {
      p.text(label, x, yy, 8.5, { color: GRAY });
      p.text(fit(value, 10.5, true, maxW), x, yy + 13, 10.5, { bold: true });
    }

    header(true);

    // --- who / when
    var v = data.visit || {}, pt = data.patient || {}, colW = (PW - 2 * M - 20) / 2, x2 = M + colW + 20;
    info('PATIENT', pt.name, M, y, colW);
    info('CHECKED IN', v.checkIn || '-', x2, y, colW);
    y += 36;
    info('VISIT NO.', '#' + v.id, M, y, colW);
    info('CHECKED OUT', v.checkOut || '-', x2, y, colW);
    y += 36;
    info('REASON FOR VISIT', v.reason, M, y, colW);
    info('STATUS', v.statusLabel, x2, y, colW);
    y += 38;
    p.line(M, y, PW - M, y, LINE, 0.8);
    y += 16;

    // --- charges
    var cQty = PW - M - 200, cUnit = PW - M - 100, cAmt = PW - M;
    function tableHead(cols) {
      p.rect(M, y, PW - 2 * M, 22, LIGHT);
      cols.forEach(function (c) { p.text(c.t, c.x, y + 15, 9, { bold: true, color: GRAY, align: c.a }); });
      y += 22;
    }
    p.text('Itemized charges', M, y + 4, 12, { bold: true, color: TEAL });
    y += 14;
    tableHead([{ t: 'PROCEDURE', x: M + 8 }, { t: 'QTY', x: cQty, a: 'r' }, { t: 'UNIT PRICE', x: cUnit, a: 'r' }, { t: 'AMOUNT', x: cAmt - 8, a: 'r' }]);
    var items = data.items || [];
    if (!items.length) { p.text('No charges recorded', M + 8, y + 16, 10, { color: GRAY }); y += 24; }
    items.forEach(function (it) {
      ensure(24);
      p.text(fit(it.name, 10, false, cQty - M - 70), M + 8, y + 16, 10);
      p.text(String(it.qty), cQty, y + 16, 10, { align: 'r' });
      p.text(money(it.unit), cUnit, y + 16, 10, { align: 'r' });
      p.text(money(it.amount), cAmt - 8, y + 16, 10, { align: 'r' });
      y += 24; p.line(M, y, PW - M, y, LINE, 0.5);
    });
    y += 14;

    // --- totals (right) and status stamp (left)
    ensure(130);
    var tx = PW - M - 235, ty = y;
    function trow(label, value, bold, color, size) {
      p.text(label, tx, ty + 12, size || 10, { color: color || GRAY, bold: bold });
      p.text(value, PW - M, ty + 12, size || 10, { align: 'r', bold: bold, color: color || INK });
      ty += (size ? size + 10 : 20);
    }
    trow('Subtotal', money(data.subtotal));
    trow('Discount', '-' + money(data.discount));
    p.line(tx, ty + 2, PW - M, ty + 2, INK, 0.9); ty += 8;
    trow('TOTAL', money(data.total), true, TEAL, 14);
    ty += 2;
    trow('Paid (net of refunds)', money(data.paid));
    trow('Balance', money(data.balance), true, Number(data.balance) > 0 ? AMBER : INK);
    var paidInFull = data.stamp === 'PAID';
    p.rotatedBox(data.stamp || '', M + 105, y + 52, 8, paidInFull ? GREEN : AMBER);
    y = Math.max(ty, y + 100) + 14;

    // --- payments
    var pays = data.payments || [];
    ensure(80);
    p.text('Payments received', M, y + 4, 12, { bold: true, color: TEAL });
    y += 14;
    tableHead([{ t: 'RECEIPT NO.', x: M + 8 }, { t: 'METHOD', x: M + 150 }, { t: 'DATE', x: M + 250 }, { t: 'AMOUNT', x: cAmt - 8, a: 'r' }]);
    if (!pays.length) { p.text('No confirmed payments yet', M + 8, y + 16, 10, { color: GRAY }); y += 24; }
    pays.forEach(function (pm) {
      ensure(24);
      p.text(pm.no, M + 8, y + 16, 10);
      p.text(fit(pm.method, 10, false, 90), M + 150, y + 16, 10);
      p.text(pm.date, M + 250, y + 16, 10);
      p.text(money(pm.amount) + (Number(pm.refunded) > 0 ? '  (refunded ' + money(pm.refunded) + ')' : ''), cAmt - 8, y + 16, 10, { align: 'r' });
      y += 24; p.line(M, y, PW - M, y, LINE, 0.5);
    });

    // --- footer on every page
    pages.forEach(function (pg, i) {
      pg.line(M, PH - 62, PW - M, PH - 62, LINE, 0.8);
      pg.text('Thank you! Please keep this receipt for your records.', PW / 2, PH - 46, 9.5, { align: 'c', color: GRAY });
      pg.text(fit(clinic, 8, false, 260) + '  |  Generated ' + stamp() + '  |  Page ' + (i + 1) + ' of ' + pages.length, PW / 2, PH - 32, 8, { align: 'c', color: '#9aa7b2' });
    });

    return assemble(pages, logo, 'Receipt ' + (data.receiptNo || '') + ' - ' + clinic);
  }

  function bytesOf(s) { var b = new Uint8Array(s.length); for (var i = 0; i < s.length; i++) b[i] = s.charCodeAt(i) & 255; return b; }

  function assemble(pages, logo, title) {
    var objs = [];                       // each: {head: string, body?: Uint8Array}
    var nFont1 = 3, nFont2 = 4, nImg = logo ? 5 : 0, next = logo ? 6 : 5;
    var kids = [], pageObjs = [];
    pages.forEach(function () { var po = next++, co = next++; kids.push(po + ' 0 R'); pageObjs.push([po, co]); });
    var nInfo = next;
    objs[1] = { head: '<< /Type /Catalog /Pages 2 0 R >>' };
    objs[2] = { head: '<< /Type /Pages /Kids [' + kids.join(' ') + '] /Count ' + pages.length + ' >>' };
    objs[nFont1] = { head: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>' };
    objs[nFont2] = { head: '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>' };
    if (logo) objs[nImg] = { head: '<< /Type /XObject /Subtype /Image /Width ' + logo.w + ' /Height ' + logo.h + ' /ColorSpace /DeviceRGB /BitsPerComponent 8 /Length ' + logo.rgb.length + ' >>', body: logo.rgb };
    var res = '<< /Font << /F1 ' + nFont1 + ' 0 R /F2 ' + nFont2 + ' 0 R >>' + (logo ? ' /XObject << /Im1 ' + nImg + ' 0 R >>' : '') + ' >>';
    pages.forEach(function (pg, i) {
      var content = bytesOf(pg.ops.join('\n'));
      objs[pageObjs[i][0]] = { head: '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ' + PW + ' ' + PH + '] /Resources ' + res + ' /Contents ' + pageObjs[i][1] + ' 0 R >>' };
      objs[pageObjs[i][1]] = { head: '<< /Length ' + content.length + ' >>', body: content };
    });
    objs[nInfo] = { head: '<< /Title (' + esc(title) + ') /Producer (Admito) /Creator (Admito) >>' };

    var chunks = [], offsets = [], len = 0;
    function push(b) { if (typeof b === 'string') b = bytesOf(b); chunks.push(b); len += b.length; }
    push('%PDF-1.4\n%\xE2\xE3\xCF\xD3\n');
    for (var i = 1; i < objs.length; i++) {
      offsets[i] = len;
      push(i + ' 0 obj\n' + objs[i].head + '\n');
      if (objs[i].body) { push('stream\n'); push(objs[i].body); push('\nendstream\n'); }
      push('endobj\n');
    }
    var xref = len;
    var x = 'xref\n0 ' + objs.length + '\n0000000000 65535 f \n';
    for (var j = 1; j < objs.length; j++) x += ('0000000000' + offsets[j]).slice(-10) + ' 00000 n \n';
    push(x + 'trailer\n<< /Size ' + objs.length + ' /Root 1 0 R /Info ' + nInfo + ' 0 R >>\nstartxref\n' + xref + '\n%%EOF');
    var out = new Uint8Array(len), at = 0;
    chunks.forEach(function (c) { out.set(c, at); at += c.length; });
    return out;
  }

  // ---------- browser glue ----------
  function loadLogo() {
    return new Promise(function (resolve) {
      try {
        var img = new Image();
        img.onload = function () {
          try {
            var w = img.naturalWidth || 96, h = img.naturalHeight || 96, cv = document.createElement('canvas');
            cv.width = w; cv.height = h;
            var cx = cv.getContext('2d'); cx.fillStyle = '#ffffff'; cx.fillRect(0, 0, w, h); cx.drawImage(img, 0, 0, w, h);
            var d = cx.getImageData(0, 0, w, h).data, rgbData = new Uint8Array(w * h * 3);
            for (var i = 0, j = 0; i < d.length; i += 4) { rgbData[j++] = d[i]; rgbData[j++] = d[i + 1]; rgbData[j++] = d[i + 2]; }
            resolve({ w: w, h: h, rgb: rgbData });
          } catch (e) { resolve(null); }
        };
        img.onerror = function () { resolve(null); };
        img.src = '/ui/favicon.png';
      } catch (e) { resolve(null); }
    });
  }

  function save(bytes, name) {
    var blob = new Blob([bytes], { type: 'application/pdf' }), url = URL.createObjectURL(blob), a = document.createElement('a');
    a.href = url; a.download = name; a.style.display = 'none';
    document.body.appendChild(a); a.click();
    setTimeout(function () { a.remove(); URL.revokeObjectURL(url); }, 4000);
  }

  function download(id, button) {
    var label = button ? button.textContent : '';
    if (button) { button.disabled = true; button.textContent = 'Preparing PDF...'; }
    return Promise.all([
      fetch('/api/receipts/' + id, { credentials: 'include' }).then(function (r) { return r.json().then(function (j) { if (!r.ok) throw new Error(j.error || 'Could not load the receipt.'); return j; }); }),
      loadLogo()
    ]).then(function (res) {
      save(build(res[0], res[1]), 'Admito-Receipt-Visit-' + id + '.pdf');
    }).catch(function (e) {
      alert((e && e.message) || 'Could not create the PDF.');
    }).then(function () { if (button) { button.disabled = false; button.textContent = label; } });
  }

  root.AdmitoPdf = { download: download, build: build };
  if (typeof module !== 'undefined') module.exports = { build: build };
})(typeof window !== 'undefined' ? window : globalThis);
