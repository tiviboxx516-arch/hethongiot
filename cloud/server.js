/*
  AQUA FLOAT · cloud tối giản (Node.js, KHÔNG cần thư viện ngoài)
  -----------------------------------------------------------------
  Chạy:
      node server.js                 # cổng 8080
      PORT=9000 node server.js       # đổi cổng

  Thiết bị gọi:
      POST /api/ingest?device=PHAO-A      body JSON
  App iOS gọi:
      GET  /api/latest?device=PHAO-A
      GET  /api/history?device=PHAO-A&n=96
      GET  /api/devices

  Dữ liệu lưu vào data.json cùng thư mục (mất file = mất lịch sử).
  Đặt sau reverse proxy có HTTPS nếu mở ra internet.
*/

const http = require('http');
const fs = require('fs');
const path = require('path');

const PORT = Number(process.env.PORT || 8080);
const DB_FILE = path.join(__dirname, 'data.json');
const MAX_HISTORY = 2000;

/** device -> { latest: object, hist: object[], seqs: number[] } */
const devices = Object.create(null);

function load() {
  try {
    const raw = JSON.parse(fs.readFileSync(DB_FILE, 'utf8'));
    for (const [id, d] of Object.entries(raw)) {
      devices[id] = { latest: d.latest || null, hist: d.hist || [], seqs: [] };
    }
    console.log(`Đã nạp ${Object.keys(devices).length} thiết bị từ ${DB_FILE}`);
  } catch (e) {
    console.log('Bắt đầu với dữ liệu trống');
  }
}

let saveTimer = null;
function save() {
  if (saveTimer) return;
  saveTimer = setTimeout(() => {
    saveTimer = null;
    const out = {};
    for (const [id, d] of Object.entries(devices)) out[id] = { latest: d.latest, hist: d.hist };
    fs.writeFile(DB_FILE, JSON.stringify(out), () => {});
  }, 1000);
}

function cors(res) {
  res.setHeader('Access-Control-Allow-Origin', '*');
  res.setHeader('Access-Control-Allow-Methods', 'GET,POST,OPTIONS');
  res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
}

function json(res, code, obj) {
  cors(res);
  res.writeHead(code, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' });
  res.end(JSON.stringify(obj));
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > 64 * 1024) { reject(new Error('body quá lớn')); req.destroy(); return; }
      chunks.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

function getDevice(res, id) {
  if (!id) { json(res, 400, { error: 'thiếu device' }); return null; }
  return devices[id] || null;
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const p = url.pathname;
  const device = url.searchParams.get('device') || '';

  if (req.method === 'OPTIONS') { cors(res); res.writeHead(204); res.end(); return; }

  try {
    // -------- thiết bị đẩy dữ liệu --------
    if (req.method === 'POST' && p === '/api/ingest') {
      if (!device) return json(res, 400, { error: 'thiếu device' });
      const body = await readBody(req);
      let data;
      try { data = JSON.parse(body); } catch { return json(res, 400, { error: 'JSON lỗi' }); }
      if (typeof data !== 'object' || data === null) return json(res, 400, { error: 'JSON lỗi' });

      const d = devices[device] || (devices[device] = { latest: null, hist: [], seqs: [] });
      const seq = Number(data.seq);
      const nowMs = Date.now();
      // chỉ coi là trùng nếu cùng seq trong 10 phút (A/B chuyển tiếp cách nhau vài giây;
      // seq reset sau khi phao mất điện không bị chặn oan)
      d.seqs = d.seqs.filter((x) => nowMs - x.t < 600000);
      if (Number.isFinite(seq) && d.seqs.some((x) => x.seq === seq)) {
        return json(res, 200, { ok: true, dup: true });
      }
      if (Number.isFinite(seq)) {
        d.seqs.push({ seq, t: nowMs });
        if (d.seqs.length > 300) d.seqs.shift();
      }
      data.received = nowMs;
      d.latest = data;
      d.hist.push(data);
      if (d.hist.length > MAX_HISTORY) d.hist.splice(0, d.hist.length - MAX_HISTORY);
      save();
      return json(res, 200, { ok: true });
    }

    // -------- app đọc dữ liệu --------
    if (req.method === 'GET' && p === '/api/latest') {
      const d = getDevice(res, device);
      if (!d) return;
      return json(res, 200, d.latest || { dev: device, alerts: [] });
    }

    if (req.method === 'GET' && p === '/api/history') {
      const d = getDevice(res, device);
      if (!d) return;
      const n = Math.min(500, Math.max(1, Number(url.searchParams.get('n') || 96)));
      return json(res, 200, { items: d.hist.slice(-n) });
    }

    if (req.method === 'GET' && p === '/api/devices') {
      return json(res, 200, {
        devices: Object.keys(devices).map((id) => ({
          device: id,
          lastSeen: devices[id].latest ? devices[id].latest.received || 0 : 0,
          samples: devices[id].hist.length,
        })),
      });
    }

    // -------- trang kiểm tra nhanh --------
    if (req.method === 'GET' && p === '/') {
      cors(res);
      const rows = Object.keys(devices)
        .map((id) => `<li><b>${id}</b> — ${devices[id].hist.length} mẫu, cập nhật ${devices[id].latest?.received ? new Date(devices[id].latest.received).toLocaleString('vi-VN') : '—'}</li>`)
        .join('');
      res.writeHead(200, { 'Content-Type': 'text/html; charset=utf-8' });
      return res.end(`<!doctype html><meta charset=utf-8><body style="font-family:system-ui;background:#071521;color:#e8f4fa;padding:24px">
        <h2>AQUA FLOAT cloud</h2><p>Thiết bị đang gửi dữ liệu:</p><ul>${rows || '<li>chưa có</li>'}</ul>
        <p>API: <code>/api/latest?device=PHAO-A</code> · <code>/api/history?device=PHAO-A&n=96</code></p></body>`);
    }

    json(res, 404, { error: 'not found' });
  } catch (e) {
    json(res, 500, { error: String(e.message || e) });
  }
});

load();
server.listen(PORT, () => {
  console.log(`AQUA FLOAT cloud nghe ở cổng ${PORT}`);
  console.log(`Ví dụ: http://<ip-may-chu>:${PORT}/api/latest?device=PHAO-A`);
});
