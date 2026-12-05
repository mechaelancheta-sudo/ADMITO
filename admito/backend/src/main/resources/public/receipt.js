/* Admito patient receipt watcher.
 * - Polls the server every few seconds while a patient is signed in.
 * - When the clinic confirms a payment or checks the patient out, the screen updates by itself.
 * - After check-out, the receipt opens automatically with a Download (PDF) button. A "Receipts" button keeps old ones reachable.
 * Works on both the React pages (/ui/) and the older server-rendered pages. */
(function () {
  if (window.__admitoReceipt) return;
  window.__admitoReceipt = true;
  if (location.pathname.indexOf('/receipt/') === 0) return;

  var legacy = location.pathname.indexOf('/ui') !== 0;
  var last = null, shown = null, overlay = null, fab = null, list = null, receipts = [], deletedIds = [];
  var RECENT_MINUTES = 720;   // pop the receipt up on its own only for check-outs in the last 12 hours

  function getJson(url) {
    return fetch(url, { credentials: 'include' }).then(function (r) { return r.ok ? r.json() : Promise.reject(r.status); });
  }
  function seenKey(id) { return 'admito:receipt-seen:' + id; }
  function wasSeen(id) { try { return localStorage.getItem(seenKey(id)) === '1'; } catch (e) { return false; } }
  function markSeen(id) { try { localStorage.setItem(seenKey(id), '1'); } catch (e) {} }
  function el(tag, css, text) { var n = document.createElement(tag); if (css) n.style.cssText = css; if (text) n.textContent = text; return n; }


  var fontLink = document.createElement('link'); fontLink.rel = 'stylesheet';
  fontLink.href = 'https://fonts.googleapis.com/css2?family=DM+Sans:wght@400;500;600;700&family=Manrope:wght@600;700;800&display=swap';
  document.head.appendChild(fontLink);
  var theme = document.createElement('style');
  theme.textContent = [
    '#admito-rc-root{--g:#103f3b;--g2:#154d47;--c:#e46f58;--c2:#d8614b;--bg:#f6f8f7;--ln:#e4ebe8;--tx:#213b3b;--mu:#81928f;font-family:"DM Sans",system-ui,sans-serif}',
    '#admito-rc-root *{box-sizing:border-box}',
    '.ar-fab{position:fixed;right:18px;bottom:18px;z-index:2147482990;display:flex;align-items:center;gap:10px;height:52px;padding:0 20px 0 8px;border:0;border-radius:999px;background:var(--c);color:#fff;font:700 14px "DM Sans",system-ui,sans-serif;cursor:pointer;box-shadow:0 10px 26px #df6d5655;transition:.2s}',
    '.ar-fab:hover{background:var(--c2);transform:translateY(-2px)}',
    '.ar-fab>i{width:36px;height:36px;display:grid;place-items:center;border-radius:50%;background:#ffffff26;font-style:normal}',
    '.ar-fab>b{min-width:22px;height:22px;display:grid;place-items:center;border-radius:11px;background:#fff;color:var(--c2);font-size:12px;padding:0 6px}',
    '.ar-shade{position:fixed;inset:0;z-index:2147482995;background:#0b282577;backdrop-filter:blur(3px);display:flex;align-items:center;justify-content:center;padding:18px;animation:arFade .2s ease}',
    '.ar-sheet{width:min(500px,100%);max-height:min(86vh,720px);display:flex;flex-direction:column;background:#fff;border-radius:20px;overflow:hidden;box-shadow:0 30px 80px #09241f66;animation:arUp .3s ease}',
    '.ar-head{position:relative;background:var(--g);color:#fff;padding:20px 22px 22px;overflow:hidden}',
    '.ar-head:after{content:"";position:absolute;right:-60px;top:-70px;width:200px;height:200px;border-radius:50%;box-shadow:0 0 0 40px #ffffff07,0 0 0 80px #ffffff05;pointer-events:none}',
    '.ar-brand{position:relative;z-index:1;display:flex;align-items:center;gap:10px}',
    '.ar-logo{position:relative;width:36px;height:36px;display:grid;place-items:center;background:var(--c);border-radius:11px;color:#fff}',
    '.ar-logo u{position:absolute;left:8px;right:8px;bottom:8px;height:1.5px;background:#ffffff55}',
    '.ar-word{font:800 22px "Manrope",system-ui,sans-serif;letter-spacing:-1px}.ar-word em{font-style:normal;color:#ef8873}',
    '.ar-x{margin-left:auto;width:34px;height:34px;border:0;border-radius:10px;background:#ffffff14;color:#fff;font-size:22px;line-height:1;cursor:pointer}.ar-x:hover{background:#ffffff26}',
    '.ar-title{position:relative;z-index:1;margin:20px 0 14px}',
    '.ar-title small{display:block;text-transform:uppercase;letter-spacing:.13em;font-size:11px;font-weight:700;color:#ef8873}',
    '.ar-title h2{margin:6px 0 0;font:700 26px/1.15 "Manrope",system-ui,sans-serif;letter-spacing:-1px}',
    '.ar-sum{position:relative;z-index:1;display:grid;grid-template-columns:1fr 1fr;gap:10px}',
    '.ar-sum div{background:#ffffff0f;border:1px solid #ffffff1a;border-radius:12px;padding:10px 13px}',
    '.ar-sum span{display:block;font-size:11px;text-transform:uppercase;letter-spacing:.08em;color:#9fc4bd}',
    '.ar-sum strong{display:block;margin-top:3px;font:800 19px "Manrope",system-ui,sans-serif}',
    '.ar-list{flex:1;overflow:auto;background:var(--bg);padding:14px;display:grid;gap:10px;align-content:start}',
    '.ar-row{width:100%;display:grid;grid-template-columns:42px minmax(0,1fr) auto 16px;align-items:center;gap:12px;text-align:left;background:#fff;border:1px solid var(--ln);border-radius:14px;padding:13px 14px;cursor:pointer;font:inherit;color:var(--tx);box-shadow:0 3px 12px #173b3506;transition:.2s}',
    '.ar-row:hover{transform:translateY(-2px);border-color:#f1b8ac;box-shadow:0 10px 24px #173b3512}',
    '.ar-ico{width:42px;height:42px;display:grid;place-items:center;border-radius:12px;background:#e8f6f0;color:#3b9275}',
    '.ar-row h3{margin:0;font:700 15px "Manrope",system-ui,sans-serif;color:#183e3a}',
    '.ar-row p{margin:3px 0 0;font-size:12.5px;color:var(--mu);overflow:hidden;text-overflow:ellipsis;white-space:nowrap}',
    '.ar-amt{text-align:right}.ar-amt strong{display:block;font:800 16px "Manrope",system-ui,sans-serif;color:#1e4540;white-space:nowrap}',
    '.ar-paid{display:inline-block;margin-top:4px;font-size:10.5px;font-weight:700;padding:2px 8px;border-radius:10px;background:#e9f5f0;color:#387c68}',
    '.ar-go{color:#a3b3b0}.ar-row:hover .ar-go{color:var(--c)}',
    '.ar-foot{padding:12px 18px;background:#fff;border-top:1px solid var(--ln);display:flex;align-items:center;justify-content:space-between;gap:10px;font-size:12px;color:var(--mu)}',
    '.ar-foot button{height:38px;padding:0 18px;border:0;border-radius:10px;background:var(--c);color:#fff;font:700 13px "DM Sans",system-ui,sans-serif;cursor:pointer}.ar-foot button:hover{background:var(--c2)}',
    '.ar-viewer{width:min(680px,100%);height:min(92vh,880px);max-height:none;background:#f6f8f7}',
    '.ar-vhead{display:flex;align-items:center;gap:12px;background:#103f3b;color:#fff;padding:14px 16px}',
    '.ar-vhead .ar-logo{width:38px;height:38px;flex:0 0 auto;border-radius:12px}',
    '.ar-vtitle{flex:1;min-width:0}.ar-vtitle small{display:block;text-transform:uppercase;letter-spacing:.13em;font-size:10.5px;font-weight:700;color:#ef8873}',
    '.ar-vtitle strong{display:block;margin-top:2px;font:700 16px "Manrope",system-ui,sans-serif;letter-spacing:-.3px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis}',
    '.ar-vhead .ar-x{margin-left:0;flex:0 0 auto}',
    '.ar-frame{flex:1;border:0;width:100%;background:#f6f8f7}',
    '.ar-vfoot{display:flex;gap:8px;justify-content:center;flex-wrap:wrap;padding:12px 14px;background:#fff;border-top:1px solid var(--ln)}',
    '.ar-btn{display:inline-flex;align-items:center;justify-content:center;gap:8px;height:44px;padding:0 20px;border:0;border-radius:11px;font:700 14px "DM Sans",system-ui,sans-serif;text-decoration:none;cursor:pointer;transition:.2s}',
    '.ar-main{background:var(--c);color:#fff;box-shadow:0 6px 15px #df6d5630;flex:1 1 100%}.ar-main:hover{background:var(--c2)}',
    '.ar-gray{background:#e8f2ef;color:#27665e;flex:1}.ar-gray:hover{background:#dcece7}',
    '.ar-soft{background:#f2f5f4;color:#4c6863;flex:1}.ar-soft:hover{background:#e6ecea}',
    '.ar-logo{position:relative;display:grid;place-items:center;background:var(--c);color:#fff}',
    '@media(max-width:560px){.ar-view{padding:0;align-items:flex-end}.ar-viewer{width:100%;height:94vh;border-radius:22px 22px 0 0}}',
    '@keyframes arFade{from{opacity:0}to{opacity:1}}@keyframes arUp{from{opacity:0;transform:translateY(16px)}to{opacity:1;transform:none}}',
    '@media(max-width:560px){.ar-shade{align-items:flex-end;padding:0}.ar-sheet{width:100%;max-height:90vh;border-radius:22px 22px 0 0}.ar-fab{right:12px;bottom:12px}}',
    '.ar-list{grid-template-columns:minmax(0,1fr)}',
    '.ar-item{display:flex;gap:8px;align-items:stretch;min-width:0}.ar-item .ar-row{flex:1 1 0;width:auto;min-width:0}',
    '.ar-del{flex:0 0 46px;display:grid;place-items:center;border:1px solid var(--ln);border-radius:14px;background:#fff;color:#c4604d;cursor:pointer;transition:.2s}.ar-del:hover{background:#fff0ed;border-color:#f1b8ac}',
    '.ar-delbtn{color:#c4604d}.ar-delbtn:hover{background:#fff0ed}',
    '.ar-confirm{z-index:2147483000}',
    '.ar-cbox{width:min(380px,100%);background:#fff;border-radius:20px;padding:24px 22px 20px;text-align:center;box-shadow:0 30px 80px #09241f66;animation:arUp .25s ease}',
    '.ar-cico{width:52px;height:52px;margin:0 auto 14px;display:grid;place-items:center;border-radius:16px;background:#fff0ed;color:#d8614b}',
    '.ar-cbox h3{margin:0;font:700 19px \"Manrope\",system-ui,sans-serif;letter-spacing:-.5px;color:#183e3a}',
    '.ar-cbox p{margin:8px 0 18px;font-size:13.5px;line-height:1.55;color:var(--mu)}',
    '.ar-cact{display:flex;gap:8px}.ar-cact .ar-btn{flex:1;height:44px;padding:0 12px}',
    '.ar-danger{background:#d8614b;color:#fff;box-shadow:0 6px 15px #d8614b33}.ar-danger:hover{background:#c4533e}.ar-danger[disabled]{opacity:.65;cursor:default}',
    '.ar-foot .ar-linkdel{height:auto;padding:7px 9px;background:none;color:#c4604d;font:700 12.5px \"DM Sans\",system-ui,sans-serif;border-radius:8px}.ar-foot .ar-linkdel:hover{background:#fff0ed}',
    '.ar-toast{position:fixed;left:50%;bottom:26px;transform:translateX(-50%);z-index:2147483100;background:#103f3b;color:#fff;padding:11px 18px;border-radius:12px;font:600 13.5px \"DM Sans\",system-ui,sans-serif;box-shadow:0 12px 30px #09241f55;animation:arUp .25s ease;max-width:calc(100vw - 32px);text-align:center}',
    '.ar-empty{margin:0;padding:34px 12px;text-align:center;font-size:14px;color:var(--mu)}',
    '.ar-shade.ar-out{pointer-events:none;animation:arFadeOut .35s ease forwards}.ar-out>*,.ar-still,.ar-still .ar-sheet{animation:none}',
    '@keyframes arFadeOut{from{opacity:1}to{opacity:0}}',
    '@media print{#admito-rc-root{display:none!important}}'
  ].join('');
  document.head.appendChild(theme);

  var root = el('div'); root.id = 'admito-rc-root';
  function mount() { if (!root.parentNode) document.body.appendChild(root); }

  /** Fades a pop-up out, then removes it. */
  function fadeOut(node) {
    node.style.zIndex = getComputedStyle(node).zIndex;
    node.classList.remove('ar-confirm');   // so a new confirm box is never mistaken for the closing one
    node.classList.add('ar-out');
    setTimeout(function () { node.remove(); }, 360);
  }

  function closeOverlay() {
    if (overlay) { fadeOut(overlay); overlay = null; }
  }

  function svg(d, size) { return '<svg width="' + (size || 20) + '" height="' + (size || 20) + '" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round">' + d + '</svg>'; }
  var ICON_RECEIPT = '<path d="M5 3h14v18l-3-2-2 2-2-2-2 2-2-2-3 2zM9 8h6M9 12h6M9 16h3"/>';
  var ICON_HEART = '<path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1.1-1.1a5.5 5.5 0 0 0-7.8 7.8l1.1 1.1L12 21l7.8-7.5 1.1-1.1a5.5 5.5 0 0 0-.1-7.8Z"/>';
  var ICON_CHECK = '<path d="m5 12 4 4L19 6"/>';
  var ICON_CHEV = '<path d="m9 18 6-6-6-6"/>';
  var ICON_TRASH = '<path d="M3 6h18M8 6V4h8v2M6 6l1 14h10l1-14M10 11v5M14 11v5"/>';
  function html(tag, cls, inner) { var n = document.createElement(tag); if (cls) n.className = cls; if (inner != null) n.innerHTML = inner; return n; }
  function esc(t) { return String(t == null ? '' : t).replace(/[&<>"]/g, function (c) { return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c]; }); }
  function peso(v) { return '₱' + Number(v || 0).toLocaleString(undefined, { minimumFractionDigits: 2, maximumFractionDigits: 2 }); }
  function niceDate(v) {
    var d = new Date(String(v || '')); if (isNaN(d)) return String(v || '').slice(0, 16).replace('T', ' ');
    return d.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' }) + ' · ' + d.toLocaleTimeString(undefined, { hour: 'numeric', minute: '2-digit' });
  }

  function toast(msg) {
    var t = html('div', 'ar-toast', esc(msg)); mount(); root.appendChild(t);
    setTimeout(function () { t.remove(); }, 2600);
  }
  function closeConfirm() { var c = root.querySelector('.ar-confirm'); if (c) fadeOut(c); }

  /** Small "are you sure?" box. onYes(close, reset) runs when the person confirms. */
  function confirmDelete(opts, onYes) {
    mount(); closeConfirm();
    var wrap = html('div', 'ar-shade ar-confirm');
    var box = html('div', 'ar-cbox', '<div class="ar-cico">' + svg(ICON_TRASH, 24) + '</div><h3>' + esc(opts.title) + '</h3><p>' + esc(opts.text) + '</p>');
    var act = html('div', 'ar-cact');
    var no = html('button', 'ar-btn ar-soft', 'Cancel');
    var yes = html('button', 'ar-btn ar-danger', esc(opts.yes));
    no.onclick = closeConfirm;
    yes.onclick = function () {
      yes.disabled = true; yes.textContent = 'Deleting…';
      onYes(closeConfirm, function () { yes.disabled = false; yes.textContent = opts.yes; });
    };
    wrap.onclick = function (e) { if (e.target === wrap) closeConfirm(); };
    act.appendChild(no); act.appendChild(yes); box.appendChild(act); wrap.appendChild(box); root.appendChild(wrap);
  }

  function sendDelete(url) {
    return fetch(url, { method: 'DELETE', credentials: 'include' }).then(function (r) {
      return r.json().catch(function () { return {}; }).then(function (b) {
        if (!r.ok) throw new Error(b.error || 'Could not delete the receipt.');
        return b;
      });
    });
  }

  function deleteReceipt(id, after) {
    confirmDelete({ title: 'Delete this receipt?', text: 'Visit #' + id + ' will be removed from My receipts. The clinic keeps your visit and payment records.', yes: 'Delete receipt' }, function (close, reset) {
      sendDelete('/api/patient/receipts/' + id).then(function () {
        markSeen(id); deletedIds.push(Number(id));
        receipts = receipts.filter(function (r) { return Number(r.visit_id) !== Number(id); });
        close(); updateFab(); toast('Receipt deleted.');
        if (after) after();
      }).catch(function (e) { reset(); toast(e.message || 'Could not delete the receipt.'); });
    });
  }

  function deleteAllReceipts() {
    var n = receipts.length; if (!n) return;
    confirmDelete({ title: 'Delete all receipts?', text: 'All ' + n + ' receipt' + (n === 1 ? '' : 's') + ' will be removed from My receipts. The clinic keeps your visit and payment records.', yes: 'Delete all' }, function (close, reset) {
      sendDelete('/api/patient/receipts').then(function () {
        receipts.forEach(function (r) { markSeen(r.visit_id); deletedIds.push(Number(r.visit_id)); });
        receipts = [];
        close(); refreshList(); updateFab(); toast('All receipts deleted.');
      }).catch(function (e) { reset(); toast(e.message || 'Could not delete the receipts.'); });
    });
  }

  function showReceipt(id) {
    if (deletedIds.indexOf(Number(id)) !== -1) { toast('This receipt was deleted.'); return; }
    mount(); closeOverlay(); closeList();
    shown = id;
    overlay = html('div', 'ar-shade ar-view');
    var box = html('div', 'ar-sheet ar-viewer');
    var head = html('div', 'ar-vhead',
      '<span class="ar-logo">' + svg(ICON_HEART, 18) + '<u></u></span>' +
      '<span class="ar-vtitle"><small>Official receipt</small><strong>Your receipt — Visit #' + esc(id) + '</strong></span>' +
      '<button class="ar-x" aria-label="Close">×</button>');
    var x = head.querySelector('.ar-x'); x.onclick = function () { markSeen(id); closeOverlay(); };
    var frame = document.createElement('iframe');
    frame.src = '/receipt/' + id + '?embed=1'; frame.title = 'Receipt'; frame.className = 'ar-frame';
    var foot = html('div', 'ar-vfoot');
    var print = html('button', 'ar-btn ar-main', svg('<path d="M12 3v12M7 11l5 5 5-5M5 21h14"/>', 18) + 'Download receipt (PDF)');
    print.onclick = function () { withPdf(function () { window.AdmitoPdf.download(id, print); }); };
    var full = html('a', 'ar-btn ar-gray', 'Open full page'); full.href = '/receipt/' + id; full.target = '_blank';
    var trash = html('button', 'ar-btn ar-soft ar-delbtn', svg(ICON_TRASH, 16) + 'Delete');
    trash.onclick = function () { deleteReceipt(id, function () { closeOverlay(); }); };
    var done = html('button', 'ar-btn ar-soft', 'Close'); done.onclick = x.onclick;
    foot.appendChild(print); foot.appendChild(full); foot.appendChild(trash); foot.appendChild(done);
    box.appendChild(head); box.appendChild(frame); box.appendChild(foot);
    overlay.appendChild(box);
    overlay.onclick = function (e) { if (e.target === overlay) { markSeen(id); closeOverlay(); } };
    root.appendChild(overlay);
  }

  /** Loads the PDF maker the first time it is needed. */
  function withPdf(run) {
    if (window.AdmitoPdf) return run();
    var sc = document.createElement('script'); sc.src = '/ui/receipt-pdf.js';
    sc.onload = run; sc.onerror = function () { alert('Could not load the PDF maker. Check your connection and try again.'); };
    document.head.appendChild(sc);
  }

  function closeList() { if (list) { fadeOut(list); list = null; } }

  /** Redraws the open list in place after a delete, without a fade. */
  function refreshList() {
    if (list) { list.remove(); list = null; }
    toggleList();
    list.classList.add('ar-still');
  }

  function toggleList() {
    if (list) { closeList(); return; }
    var sum = receipts.reduce(function (a, r) { return a + Number(r.total || 0); }, 0);
    list = html('div', 'ar-shade');
    var sheet = html('div', 'ar-sheet');
    var head = html('div', 'ar-head',
      '<div class="ar-brand"><span class="ar-logo">' + svg(ICON_HEART, 20) + '<u></u></span><span class="ar-word">admito<em>.</em></span><button class="ar-x" aria-label="Close">×</button></div>' +
      '<div class="ar-title"><small>Receipt history</small><h2>My receipts</h2></div>' +
      '<div class="ar-sum"><div><span>Receipts</span><strong>' + receipts.length + '</strong></div><div><span>Total paid</span><strong>' + peso(sum) + '</strong></div></div>');
    head.querySelector('.ar-x').onclick = closeList;
    var body = html('div', 'ar-list');
    receipts.forEach(function (r) {
      var row = html('button', 'ar-row',
        '<span class="ar-ico">' + svg(ICON_RECEIPT, 20) + '</span>' +
        '<span><h3>Visit #' + esc(r.visit_id) + '</h3><p>' + esc(r.reason_for_visit || 'Clinic visit') + ' · ' + esc(niceDate(r.check_out_time)) + '</p></span>' +
        '<span class="ar-amt"><strong>' + peso(r.total) + '</strong><span class="ar-paid">Paid</span></span>' +
        '<span class="ar-go">' + svg(ICON_CHEV, 16) + '</span>');
      row.onclick = function () { showReceipt(r.visit_id); };
      var item = html('div', 'ar-item');
      var trashBtn = html('button', 'ar-del', svg(ICON_TRASH, 18));
      trashBtn.type = 'button'; trashBtn.setAttribute('aria-label', 'Delete receipt for visit ' + r.visit_id); trashBtn.title = 'Delete receipt';
      trashBtn.onclick = function (e) {
        e.stopPropagation();
        deleteReceipt(r.visit_id, refreshList);
      };
      item.appendChild(row); item.appendChild(trashBtn);
      body.appendChild(item);
    });
    if (!receipts.length) body.appendChild(html('p', 'ar-empty', 'No receipts available'));
    var foot = html('div', 'ar-foot', '<button class="ar-linkdel" type="button">Delete all</button><button class="ar-done" type="button">Done</button>');
    foot.querySelector('.ar-done').onclick = closeList;
    var delAll = foot.querySelector('.ar-linkdel'); delAll.onclick = deleteAllReceipts;
    if (!receipts.length) { delAll.remove(); foot.style.justifyContent = 'flex-end'; }
    sheet.appendChild(head); sheet.appendChild(body); sheet.appendChild(foot);
    list.appendChild(sheet);
    list.onclick = function (e) { if (e.target === list) closeList(); };
    mount(); root.appendChild(list);
  }

  document.addEventListener('keydown', function (e) { if (e.key === 'Escape') { if (root.querySelector('.ar-confirm')) closeConfirm(); else closeList(); } });

  function removeFab() { if (fab) { fab.remove(); fab = null; } }

  function updateFab() {
    mount();
    // The button stays after receipts are deleted; it only stays hidden if the patient never had one.
    if (!receipts.length && !deletedIds.length) { removeFab(); return; }
    if (!fab) { fab = html('button', 'ar-fab'); fab.onclick = toggleList; root.appendChild(fab); }
    fab.innerHTML = '<i>' + svg(ICON_RECEIPT, 20) + '</i>My receipts<b>' + receipts.length + '</b>';
  }

  function poll() {
    if (document.hidden) return;
    getJson('/api/patient/receipt-state').then(function (s) {
      receipts = s.receipts || [];
      deletedIds = (s.deletedIds || []).map(Number);
      updateFab();
      var changed = last !== null && s.signature !== last;
      last = s.signature;
      if (changed && !overlay) {
        if (legacy) { location.reload(); return; }                       // older pages: reload to show the new status
        window.dispatchEvent(new Event('admito:changed'));                // React pages: refresh their data right now
      }
      var id = Number(s.visitId);
      if (s.status === 'CHECKED_OUT' && id && !s.latestDeleted && shown !== id && !wasSeen(id) && s.minutesSinceCheckout !== null && Number(s.minutesSinceCheckout) <= RECENT_MINUTES) showReceipt(id);
    }).catch(function (status) {
      if (status === 401) { receipts = []; deletedIds = []; closeList(); removeFab(); }   // signed out: hide the button
      /* offline: try again next time */
    });
  }

  window.admitoReceipt = function (id) { showReceipt(Number(id)); };   // used by the "View receipt" button in My visits
  poll();
  setInterval(poll, 3000);
  document.addEventListener('visibilitychange', poll);
  window.addEventListener('focus', poll);
})();
