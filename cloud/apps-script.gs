/**
 * AQUA FLOAT - Google Apps Script
 * ------------------------------------------------------------------
 * 1. Tạo Google Sheet, mở Tiện ích mở rộng -> Apps Script, dán file này.
 * 2. Triển khai -> Tuỳ chọn triển khai mới -> Ứng dụng web
 *    - Thực thi dưới dạng: Tôi
 *    - Ai có quyền truy cập: Mọi người
 * 3. Copy URL kết thúc bằng /exec.
 *
 * Firmware gọi:
 *   <exec>?src=A&id=<sheetId>&d=<18 trường CSV>      -> ghi 1 dòng
 * App gọi:
 *   <exec>?action=latest&device=A
 *   <exec>?action=history&device=A&n=120
 *   <exec>?action=devices
 *
 * Ghi chú: script lấy Sheet theo "id" trên URL (firmware tự tách từ link dán
 * trong cấu hình). Nếu deploy độc lập và không truyền id, đặt Script Property
 * SHEET_ID = <id của Sheet>.
 */

var HEADERS = ['time', 'src', 'seq', 'tw', 'tb', 'ph', 'tds', 'rain', 'bat',
               'lat', 'lon', 'alerts', 'mode', 'relay', 'cloud', 'rel',
               'flags', 'top', 'eta', 'peak'];

function doGet(e) {
  var p = (e && e.parameter) || {};
  try {
    if (p.d && p.src) return ingest(p);
    if (p.action === 'latest') return json(latest(p.device || 'A'));
    if (p.action === 'history') return json(history(p.device || 'A', Number(p.n) || 120));
    if (p.action === 'devices') return json(devices());
    return json({ ok: 1, message: 'Aqua Float cloud ready' });
  } catch (err) {
    return json({ ok: 0, error: String(err) });
  }
}

function json(obj) {
  return ContentService.createTextOutput(JSON.stringify(obj))
    .setMimeType(ContentService.MimeType.JSON);
}

/* ----------------------------- GHI DỮ LIỆU ----------------------------- */

function ingest(p) {
  var f = String(p.d).split(',');
  if (f.length < 18) return json({ ok: 0, error: 'bad frame' });

  var lock = LockService.getScriptLock();
  lock.waitLock(10000);
  try {
    var ss = sheetFor(p.id);
    var sh = dataSheet(ss);
    var src = String(p.src).toUpperCase();

    var seq = num(f[0]);
    var last = sh.getLastRow();
    if (last >= 2) {
      var prev = sh.getRange(last, 1, 1, HEADERS.length).getValues()[0];
      var prevSeq = num(prev[2]);
      var prevSrc = String(prev[1]);
      var ageMs = Date.now() - new Date(prev[0]).getTime();
      if (src === prevSrc && seq === prevSeq && ageMs < 300000) {
        return json({ ok: 1, duplicate: 1 });
      }
    }

    var alerts = parseInt(String(f[9]), 16) || 0;
    var flags = parseInt(String(f[14]), 16) || 0;
    sh.appendRow([
      new Date(), src, seq,
      num(f[1]), num(f[2]), num(f[3]), num(f[4]), num(f[5]), num(f[6]),
      num(f[7]), num(f[8]), alerts,
      num(f[10]), num(f[11]), num(f[12]), String(f[13]),
      flags, num(f[15]), num(f[16]), num(f[17])
    ]);
    return json({ ok: 1 });
  } finally {
    lock.releaseLock();
  }
}

function num(v) {
  var n = Number(v);
  return isNaN(n) ? 0 : n;
}

function sheetFor(id) {
  if (id) return SpreadsheetApp.openById(String(id));
  var active = SpreadsheetApp.getActiveSpreadsheet();
  if (active) return active;
  var saved = PropertiesService.getScriptProperties().getProperty('SHEET_ID');
  if (saved) return SpreadsheetApp.openById(saved);
  throw new Error('Thiếu id Google Sheet');
}

function dataSheet(ss) {
  var sh = ss.getSheetByName('Data') || ss.insertSheet('Data');
  if (sh.getLastRow() === 0) {
    sh.appendRow(HEADERS);
    sh.setFrozenRows(1);
    sh.getRange(1, 1, 1, HEADERS.length).setFontWeight('bold');
  }
  return sh;
}

/* ------------------------------ ĐỌC DỮ LIỆU ---------------------------- */

function latest(device) {
  var sh = dataSheet(sheetFor(''));
  var last = sh.getLastRow();
  if (last < 2) return { ok: 0 };

  var count = Math.min(400, last - 1);
  var start = last - count + 1;
  var rows = sh.getRange(start, 1, count, HEADERS.length).getValues();
  var want = String(device).toUpperCase();

  for (var i = rows.length - 1; i >= 0; i--) {
    var row = rows[i];
    var src = String(row[1]).toUpperCase();
    if (!matchDevice(src, want)) continue;
    return rowToSnapshot(row);
  }
  return { ok: 0 };
}

function history(device, n) {
  var sh = dataSheet(sheetFor(''));
  var last = sh.getLastRow();
  if (last < 2) return { ok: 1, items: [] };

  var count = Math.min(2000, last - 1);
  var start = last - count + 1;
  var rows = sh.getRange(start, 1, count, HEADERS.length).getValues();
  var want = String(device).toUpperCase();
  var items = [];

  for (var i = 0; i < rows.length; i++) {
    var row = rows[i];
    if (!matchDevice(String(row[1]).toUpperCase(), want)) continue;
    items.push({
      t: Math.round(new Date(row[0]).getTime() / 1000),
      tw: num(row[3]),
      ph: num(row[5]),
      tds: num(row[6]),
      rn: num(row[7])
    });
  }
  if (items.length > n) items = items.slice(items.length - n);
  return { ok: 1, items: items };
}

function devices() {
  var sh = dataSheet(sheetFor(''));
  var last = sh.getLastRow();
  if (last < 2) return { ok: 1, devices: [] };
  var count = Math.min(400, last - 1);
  var rows = sh.getRange(last - count + 1, 1, count, HEADERS.length).getValues();
  var seen = {};
  for (var i = rows.length - 1; i >= 0; i--) {
    var src = String(rows[i][1]);
    if (!src || seen[src]) continue;
    seen[src] = {
      device: src,
      lastSeen: new Date(rows[i][0]).toISOString(),
      seq: num(rows[i][2])
    };
  }
  return { ok: 1, devices: Object.keys(seen).map(function (k) { return seen[k]; }) };
}

function matchDevice(src, want) {
  if (want === 'B') return src === 'B';
  return src === 'A' || src === 'B';   // B đẩy hộ khi A mất mạng
}

function rowToSnapshot(row) {
  var ts = new Date(row[0]);
  return {
    ok: 1,
    ts: Math.round(ts.getTime() / 1000),
    age: Math.max(0, Math.round((Date.now() - ts.getTime()) / 1000)),
    seq: num(row[2]),
    tw: num(row[3]),
    tb: num(row[4]),
    ph: num(row[5]),
    tds: num(row[6]),
    rn: num(row[7]),
    bat: num(row[8]),
    lat: Number(row[9]) || 0,
    lon: Number(row[10]) || 0,
    al: num(row[11]),
    mode: num(row[12]),
    relay: num(row[13]),
    rel: String(row[15]),
    fl: num(row[16]),
    top: num(row[17]),
    eta: num(row[18]),
    peak: num(row[19]),
    net: 1,
    eth: 0,
    wifi: 0,
    up: String(row[1]),
    ip: 'google-sheet'
  };
}
