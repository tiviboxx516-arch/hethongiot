/*
 ===========================================================================
  TRẠM B  -  ESP32-S3 đặt ở nhà (nhận LoRa + RJ45/WiFi + OLED + web app iPhone)
 ===========================================================================
  Thư viện: Adafruit ST7789 Library + Adafruit GFX Library (cài kèm Adafruit BusIO)  |  Board: ESP32S3 Dev Module, arduino-esp32 core >= 3.0

  Chân (theo Sodo.txt):
    RJ45 W5500: MISO=1 MOSI=4 SCLK=5 CS=6 INT=7  (RST không dùng)
    Màn TFT 1.47" ST7789 172x320: SCL(clk)=13 SDA(mosi)=12 RES=11 DC=10 CS=9 BL=8
    LoRa E32  : ESP17 -> RXD module ; ESP18 <- TXD module ; M0,M1 nối GND

  Cách dùng:
   - Cắm cáp RJ45 vào router là chạy ngay, KHÔNG cần cấu hình WiFi.
   - Hoặc dùng WiFi: kết nối WiFi "PhaoB" (mật khẩu 12345678) -> http://192.168.4.1/config
   - Xem dữ liệu: iPhone cùng mạng -> http://phao.local (hoặc IP hiện trên OLED),
     hoặc nối thẳng WiFi "PhaoB" -> http://192.168.4.1  (không cần router/internet).
     Safari -> Chia sẻ -> "Thêm vào MH chính" = có icon như app.
   - Logic mạng: A có mạng -> A tự đẩy lên Google Sheet (cloud=1) ; A mất mạng -> A gửi LoRa,
     B có internet thì B đẩy lên ; B mất mạng -> chỉ hiển thị cục bộ (web + OLED).
 ===========================================================================
*/
#include <WiFi.h>
#include <ETH.h>
#include <SPI.h>
#include <WebServer.h>
#include <ESPmDNS.h>
#include <HTTPClient.h>
#include <WiFiClientSecure.h>
#include <Preferences.h>
#include <Adafruit_GFX.h>
#include <Adafruit_ST7789.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

#define ETH_MISO 1
#define ETH_MOSI 4
#define ETH_SCLK 5
#define ETH_CS   6
#define ETH_INT  7
#define PIN_LORA_RX 18
#define PIN_LORA_TX 17
#define PIN_OLED_BL 8
#define LORA_BAUD 9600
const char* DEFAULT_SCRIPT_URL = "";     // dán URL Apps Script (/exec) 1 lần
const char* AP_SSID = "PhaoB";
const char* AP_PASS = "12345678";

// BLE cấu hình: app iPhone thấy "AQUA-B" (trạm B cắm điện nên bật thường trực)
#define BLE_DEV_NAME "AQUA-B"
#define BLE_SVC_UUID "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define BLE_RX_UUID  "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
#define BLE_TX_UUID  "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"

#define TFT_SCK 13
#define TFT_MOSI 12
#define TFT_RST 11
#define TFT_DC 10
#define TFT_CS 9
#define TFT_ROT 1            // 1 hoặc 3 = nằm ngang; đổi nếu chữ bị ngược
SPIClass tftSPI(FSPI);       // W5500 dùng SPI3, màn dùng SPI2 -> không xung đột
Adafruit_ST7789 tft(&tftSPI, TFT_CS, TFT_DC, TFT_RST);
GFXcanvas16 cv(320, 172);    // vẽ vào bộ đệm rồi đẩy 1 lần -> không nhấp nháy

Preferences pf;
WebServer web(80);
HardwareSerial LoRa(1);
String cfgSsid, cfgPass, cfgSheet, cfgScript;
volatile bool ethUp = false;
bool netOk = false;
uint32_t lastProbe = 0;

struct Data {
  bool valid = false; uint32_t rxMs = 0, seq = 0, alerts = 0, flags = 0;
  int tw = -9999, tb = -9999, ph = -9999, tds = -9999, rn = 0, bat = 0;
  double lat = 0, lon = 0; int mode = 0, relay = 0, cloud = 0, top = 9, eta = 9999, peak = 99;
  char rel[8] = "00000"; String body; String upSrc = "-";
} D;
String pendCmd; uint8_t pendTries = 0; int wantRelay = -1;   // -1 = không chờ xác nhận rơ le
bool needUpload = false;
String rxLine;

const char* ALS[14] = {"pH THAP", "pH CAO", "TDS CAO", "NHIET CAO", "-", "PHAN TANG", "MUA LON",
                       "DB pH", "DB TDS", "DB NHIET", "-", "CB LOI", "PIN YEU", "BAT THUONG"};

// ---------------------------------------------------------------------------
String sheetId(String s) {
  s.trim(); int i = s.indexOf("/d/");
  if (i >= 0) { i += 3; int j = s.indexOf('/', i); return j < 0 ? s.substring(i) : s.substring(i, j); }
  return s;
}
uint8_t crc8x(const String& s) { uint8_t c = 0; for (size_t i = 0; i < s.length(); i++) c ^= s[i]; return c; }
void onEvt(arduino_event_id_t e) {
  if (e == ARDUINO_EVENT_ETH_GOT_IP) ethUp = true;
  else if (e == ARDUINO_EVENT_ETH_DISCONNECTED || e == ARDUINO_EVENT_ETH_STOP) ethUp = false;
}
bool linkUp() { return ethUp || WiFi.status() == WL_CONNECTED; }
bool probeNet() {
  if (!linkUp()) return false;
  WiFiClient c; HTTPClient h; h.setTimeout(2500);
  if (!h.begin(c, "http://connectivitycheck.gstatic.com/generate_204")) return false;
  int code = h.GET(); h.end(); return code == 204;
}
bool cloudSend(const String& body, const char* src) {
  if (!netOk || cfgSheet.length() == 0 || cfgScript.length() == 0) return false;
  WiFiClientSecure cl; cl.setInsecure();
  HTTPClient h; h.setFollowRedirects(HTTPC_FORCE_FOLLOW_REDIRECTS); h.setTimeout(9000);
  bool ok = false;
  String url = cfgScript + "?src=" + src + "&id=" + sheetId(cfgSheet) + "&d=" + body;
  if (h.begin(cl, url)) { ok = (h.GET() == 200); h.end(); }
  if (!ok) netOk = false;          // mất mạng -> các khung sau chỉ hiển thị cục bộ
  return ok;
}

// ----------------------------- LoRa ----------------------------------------
// A chỉ mở cửa sổ nghe 4s sau mỗi khung -> gửi lệnh 2 lần/khung, lặp tới khi A xác nhận trạng thái rơ le.
void sendCmd(const String& c) {
  String b = "C," + c; char tail[8]; snprintf(tail, sizeof tail, "*%02X\n", crc8x(b));
  LoRa.print(b); LoRa.print(tail); LoRa.flush();
}
void parseLine(String line) {
  Serial.println("[RAW] " + line);
  int p = line.lastIndexOf("P,"), s = line.indexOf('*', p);
  if (p < 0 || s < 0) { Serial.println("[BAD] khong phai khung P"); return; }
  String body = line.substring(p, s);
  if (crc8x(body) != (uint8_t)strtol(line.substring(s + 1).c_str(), nullptr, 16)) { Serial.println("[BAD] sai CRC (nhieu hoac cat khung)"); return; }
  body = body.substring(2);
  String t[20]; int n = 0, st = 0;
  for (int i = 0; i <= (int)body.length() && n < 20; i++)
    if (i == (int)body.length() || body[i] == ',') { t[n++] = body.substring(st, i); st = i + 1; }
  if (n < 18) return;
  D.seq = t[0].toInt(); D.tw = t[1].toInt(); D.tb = t[2].toInt(); D.ph = t[3].toInt(); D.tds = t[4].toInt();
  D.rn = t[5].toInt(); D.bat = t[6].toInt(); D.lat = t[7].toDouble(); D.lon = t[8].toDouble();
  D.alerts = strtoul(t[9].c_str(), nullptr, 16); D.mode = t[10].toInt(); D.relay = t[11].toInt(); D.cloud = t[12].toInt();
  strncpy(D.rel, t[13].c_str(), 6); D.rel[5] = 0; D.flags = strtoul(t[14].c_str(), nullptr, 16);
  D.top = t[15].toInt(); D.eta = t[16].toInt(); D.peak = t[17].toInt();
  D.body = body; D.valid = true; D.rxMs = millis();
  Serial.println("RX: " + body);
  if (D.cloud) D.upSrc = "A"; else { D.upSrc = "-"; needUpload = true; }
  if (wantRelay >= 0 && D.relay == wantRelay) { pendCmd = ""; pendTries = 0; wantRelay = -1; }   // A đã bật/tắt đúng
  uint8_t maxTries = wantRelay >= 0 ? 6 : 1;                     // lệnh hiệu chuẩn chỉ gửi 1 khung: gửi lặp sẽ chụp lại điện áp sai
  if (pendCmd.length() && pendTries < maxTries) {                // A chỉ nghe 4s sau mỗi khung -> gửi 2 lần cho chắc
    delay(250); sendCmd(pendCmd);
    delay(700); sendCmd(pendCmd);
    pendTries++;
  } else {                                                       // không có lệnh -> gửi ACK để A biết B nghe được
    delay(250);
    sendCmd("ack" + String(D.seq));
  }
}
void loraPoll() {
  while (LoRa.available()) {
    char c = LoRa.read();
    if (c == '\n') { parseLine(rxLine); rxLine = ""; }
    else if (c != '\r' && rxLine.length() < 200) rxLine += c;
  }
}

// ----------------------------- WEB -----------------------------------------
const char PAGE[] PROGMEM = R"HTML(<!doctype html><html lang="vi"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover">
<meta name="apple-mobile-web-app-capable" content="yes"><meta name="apple-mobile-web-app-title" content="Phao Ao">
<meta name="apple-mobile-web-app-status-bar-style" content="black-translucent"><meta name="theme-color" content="#082f3d">
<title>Phao thông minh</title><style>
:root{--bg:#082f3d;--card:#0f4457;--tx:#eaf6f8;--mu:#8fb7c2;--ok:#2fbf71;--wa:#f0a020;--er:#e5484d;--bl:#3b9eff}
*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--tx);font:15px -apple-system,Segoe UI,sans-serif;padding:env(safe-area-inset-top) 12px 24px}
h1{font-size:19px;margin:14px 0 4px}#hd{color:var(--mu);font-size:13px;margin-bottom:10px}
.g{display:grid;grid-template-columns:1fr 1fr;gap:8px}.c{background:var(--card);border-radius:12px;padding:10px}
.c small{color:var(--mu);display:block}.c b{font-size:24px}.c i{font-style:normal;font-size:12px;color:var(--mu)}
.al{border-radius:10px;padding:8px 10px;margin:6px 0;font-size:14px}.r{background:#5a1d20;border-left:4px solid var(--er)}
.o{background:#5a4010;border-left:4px solid var(--wa)}.y{background:#4a4a14;border-left:4px solid #d7d733}.b{background:#123a5e;border-left:4px solid var(--bl)}
.k{background:#0d3a2a;border-left:4px solid var(--ok)}h2{font-size:15px;margin:16px 0 6px;color:var(--mu)}
button{background:#1e6f8a;color:#fff;border:0;border-radius:8px;padding:9px 12px;margin:3px 3px 3px 0;font-size:14px}
.rl{display:flex;justify-content:space-between;padding:5px 0;border-bottom:1px solid #1b566b}a{color:#7fd0ff}
</style></head><body><h1>🐟 Phao giám sát ao nuôi</h1><div id="hd">Đang tải…</div><div id="al"></div>
<div class="g" id="g"></div><h2>Độ tin cậy cảm biến</h2><div class="c" id="rl"></div>
<h2>Dự báo &amp; xu hướng</h2><div class="c" id="pr"></div>
<h2>Kết nối</h2><div class="c" id="ln"></div>
<h2>Điều khiển phao (gửi qua LoRa)</h2><div class="c">Relay:
<button onclick="cmd('relay1')">Bật</button><button onclick="cmd('relay2')">Tắt</button><br>
Hiệu chuẩn: <button onclick="cal('ph7')">pH 7.0</button><button onclick="cal('ph4')">pH 4.0</button>
<div id="ms" style="color:var(--mu);font-size:12px;margin-top:6px">Lệnh được gửi khi phao truyền gói kế tiếp.</div></div>
<p><a href="/config">⚙ Cấu hình mạng / Google Sheet</a></p>
<script>
const AL=["pH thấp","pH cao","TDS cao (nước mặn / nhiều chất hòa tan bất thường)","Nhiệt độ nước cao","","","Mưa lớn – chú ý pH/độ mặn","Dự báo: pH sắp chạm ngưỡng","Dự báo: TDS sắp vượt ngưỡng","Dự báo: nhiệt độ sắp vượt ngưỡng","","Cảm biến có vấn đề – xem mục độ tin cậy","Pin phao yếu","Có biến động bất thường"];
const SEV=[0,0,0,0,0,0,3,1,1,1,1,2,0,2],CL=["r","o","y","b"];
const MODE=["Ổn định – đo thưa","Theo dõi – tăng tần suất đo","Đang cảnh báo – theo dõi sát","Pin yếu – giảm tần suất truyền"];
const CH=["Nhiệt độ nước","","pH","TDS"];
const FL=["Mất kết nối / ngoài dải đo","Dữ liệu đứng bất thường","Dữ liệu đang dao động bất thường","Có dấu hiệu trôi số liệu","Nền ánh sáng đầu đo lệch (kiểm tra LED tắt/bật)"];
const $=i=>document.getElementById(i),f=(v,k,d)=>v==-9999?'--':(v/k).toFixed(d);
function card(t,v,u,s){return `<div class="c"><small>${t}</small><b>${v}</b> <i>${u}</i>${s?`<br><i>${s}</i>`:''}</div>`}
function render(d){
 if(!d.ok){$('hd').textContent='Chưa nhận được dữ liệu từ phao qua LoRa…';return}
 const lost=d.age>1500;
 $('hd').innerHTML=`Gói #${d.seq} · cách đây ${d.age<120?d.age+' giây':Math.round(d.age/60)+' phút'} · <b>${MODE[d.mode]}</b>`+(lost?' · <span style="color:#f66">MẤT TÍN HIỆU PHAO</span>':'');
 let a='';for(let i=0;i<14;i++)if(d.al>>i&1)a+=`<div class="al ${CL[SEV[i]]}">${AL[i]}</div>`;
 if(!a)a='<div class="al k">Nước ao ổn định, chưa có cảnh báo.</div>';$('al').innerHTML=a;
 if(d.al&63&&navigator.vibrate)navigator.vibrate(300);
  
 $('g').innerHTML=card('pH',f(d.ph,100,2),'')+card('TDS hòa tan',d.tds==-9999?'--':d.tds,'ppm')+
  card('Nhiệt độ nước',f(d.tw,100,1),'°C')+
  card('Mưa',d.rn,'%')+card('Pin phao',(d.bat/1000).toFixed(2),'V')+card('Relay',d.relay?'ĐANG BẬT':'tắt','')+
  card('Vị trí',d.lat?'GPS':'--','',d.lat?`<a href="https://maps.google.com/?q=${d.lat},${d.lon}">Mở bản đồ</a>`:'chưa có fix');
 let r='';for(let i=0;i<4;i++){if(!CH[i])continue;const s=+d.rel[i],fl=d.fl>>(5*i)&31;let m=[];for(let j=0;j<5;j++)if(fl>>j&1)m.push(FL[j]);
  const t=s>=8?'Tốt':s>=5?'Trung bình – theo dõi':'Kém – cần vệ sinh / hiệu chuẩn lại';
  r+=`<div class="rl"><span>${CH[i]}</span><span style="color:${s>=8?'#2fbf71':s>=5?'#f0a020':'#e5484d'}">Độ tin cậy: ${t}</span></div>`+(m.length?`<div style="font-size:12px;color:#f0a020">• ${m.join('<br>• ')}</div>`:'')}
 $('rl').innerHTML=r;
 let p='';p+=d.top<5?`Chỉ số biến động nổi bật nhất: <b>${CH[d.top]}</b><br>`:'Chưa có chỉ số nào biến động đáng chú ý.<br>';
 p+=d.eta<9999?`⚠ Dự báo có chỉ số chạm ngưỡng sau khoảng <b>${d.eta} phút</b><br>`:'Chưa dự báo chỉ số nào chạm ngưỡng trong 2 giờ tới.<br>';
 p+=d.peak<24?`Ao thường biến động vào khoảng <b>${d.peak}h</b> mỗi ngày`:'Chưa đủ dữ liệu để xác định giờ biến động.';$('pr').innerHTML=p;
 $('ln').innerHTML=`Phao → B: LoRa ${lost?'<b style="color:#f66">mất</b>':'tốt'}<br>Mạng B: ${d.eth?'RJ45 ':''}${d.wifi?'WiFi ':''}${!d.eth&&!d.wifi?'không có ':''}· Internet: ${d.net?'<b style="color:#2fbf71">có</b>':'<b style="color:#f0a020">không (chỉ xem cục bộ)</b>'}<br>Dữ liệu lên Google Sheet: ${d.up=='A'?'phao tự đẩy':d.up=='B'?'trạm B đẩy hộ':'chưa'}<br>IP: ${d.ip}`}
async function tick(){try{render(await (await fetch('/api')).json())}catch(e){$('hd').textContent='Không kết nối được trạm B'}}
async function cmd(c){const r=await fetch('/cmd?c='+c);$('ms').textContent=(await r.text())}
function cal(c){if(confirm('Chỉ hiệu chuẩn khi đầu đo đang ngâm đúng dung dịch chuẩn. Tiếp tục?'))cmd(c)}
tick();setInterval(tick,4000);
</script></body></html>)HTML";

String configPage() {
  String h = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
             "<body style='font-family:sans-serif;max-width:420px;margin:auto;padding:12px'><h2>Cấu hình trạm B</h2>"
             "<p>Nếu đã cắm RJ45 thì có thể bỏ qua WiFi.</p><form action=/save method=post>WiFi (SSID)<br>"
             "<input name=ssid style='width:100%' value='" + cfgSsid + "'><br>Mật khẩu WiFi<br><input name=pass type=password style='width:100%'><br>"
             "Link Google Sheet<br><input name=sheet style='width:100%' value='" + cfgSheet + "'><br>"
             "URL Apps Script (nhập 1 lần)<br><input name=script style='width:100%' value='" + cfgScript + "'><br><br>"
             "<button style='padding:10px 20px'>Lưu &amp; khởi động lại</button></form></body>";
  return h;
}
String ipStr() { return ethUp ? ETH.localIP().toString() : (WiFi.status() == WL_CONNECTED ? WiFi.localIP().toString() : WiFi.softAPIP().toString()); }
String apiJson() {
  char b[700];
  snprintf(b, sizeof b,
    "{\"ok\":%d,\"age\":%lu,\"seq\":%lu,\"tw\":%d,\"tb\":%d,\"ph\":%d,\"tds\":%d,\"rn\":%d,\"bat\":%d,"
    "\"lat\":%.5f,\"lon\":%.5f,\"al\":%lu,\"fl\":%lu,\"mode\":%d,\"relay\":%d,\"rel\":\"%s\",\"top\":%d,\"eta\":%d,\"peak\":%d,"
    "\"net\":%d,\"eth\":%d,\"wifi\":%d,\"up\":\"%s\",\"ip\":\"%s\"}",
    D.valid, D.valid ? (millis() - D.rxMs) / 1000 : 0, (unsigned long)D.seq, D.tw, D.tb, D.ph, D.tds, D.rn, D.bat,
    D.lat, D.lon, (unsigned long)D.alerts, (unsigned long)D.flags, D.mode, D.relay, D.rel, D.top, D.eta, D.peak,
    netOk, ethUp, WiFi.status() == WL_CONNECTED, D.upSrc.c_str(), ipStr().c_str());
  return String(b);
}
void setupWeb() {
  web.on("/", []() { web.send_P(200, "text/html; charset=utf-8", PAGE); });
  web.on("/api", []() { web.sendHeader("Cache-Control", "no-store"); web.send(200, "application/json", apiJson()); });
  web.on("/cmd", []() {
    String c = web.arg("c");
    bool okc = c == "relay1" || c == "relay2" || c == "ph7" || c == "ph4";
    if (!okc) { web.send(400, "text/plain; charset=utf-8", "Lệnh không hợp lệ"); return; }
    pendCmd = c; pendTries = 0; wantRelay = c == "relay1" ? 1 : (c == "relay2" ? 0 : -1);
    web.send(200, "text/plain; charset=utf-8", "Đã xếp lệnh '" + c + "', gửi lặp tới khi phao xác nhận.");
  });
  web.on("/config", []() { web.send(200, "text/html; charset=utf-8", configPage()); });
  web.on("/save", HTTP_POST, []() {
    pf.putString("ssid", web.arg("ssid")); pf.putString("pass", web.arg("pass"));
    pf.putString("sheet", web.arg("sheet")); pf.putString("script", web.arg("script"));
    web.send(200, "text/html; charset=utf-8", "<meta charset=utf-8><h3>Đã lưu. Đang khởi động lại...</h3>");
    delay(1500); ESP.restart();
  });
  web.begin();
}

// ----------------------------- OLED ----------------------------------------
String fm(int v, float k, int dp) { if (v == -9999) return "--"; return String(v / k, dp); }
void drawOled() {
  cv.fillScreen(ST77XX_BLACK); cv.setTextWrap(false);
  cv.fillRect(0, 0, 320, 20, ST77XX_BLUE);
  cv.setTextSize(2); cv.setTextColor(ST77XX_WHITE); cv.setCursor(6, 3); cv.print("TRAM B");
  cv.setTextColor(netOk ? ST77XX_GREEN : ST77XX_YELLOW); cv.setCursor(190, 3); cv.print(netOk ? "NET OK" : "LOCAL");
  if (!D.valid) {
    cv.setTextColor(ST77XX_YELLOW); cv.setCursor(10, 70); cv.print("Cho tin hieu LoRa...");
  } else {
    char b[48]; uint32_t age = (millis() - D.rxMs) / 1000;
    cv.setTextColor(ST77XX_CYAN);
    snprintf(b, sizeof b, "pH %s TDS %s", fm(D.ph, 100, 2).c_str(), fm(D.tds, 1, 0).c_str()); cv.setCursor(6, 26); cv.print(b);
    cv.setTextColor(ST77XX_WHITE);
    snprintf(b, sizeof b, "Nhiet nuoc %s C", fm(D.tw, 100, 1).c_str()); cv.setCursor(6, 48); cv.print(b);
    snprintf(b, sizeof b, "Mua %d%%  Pin %.2fV", D.rn, D.bat / 1000.0); cv.setCursor(6, 70); cv.print(b);
    snprintf(b, sizeof b, "Mode %d  Relay %s", D.mode, D.relay ? "ON" : "off"); cv.setCursor(6, 92); cv.print(b);
    cv.setTextColor(age > 1500 ? ST77XX_RED : ST77XX_GREEN);
    snprintf(b, sizeof b, "LoRa %lus  #%lu", (unsigned long)age, (unsigned long)D.seq); cv.setCursor(6, 114); cv.print(b);
    String a = "";
    for (int i = 0; i < 14; i++) if (D.alerts >> i & 1) { a += ALS[i]; a += ' '; }
    if (a.length()) {
      cv.setTextColor(ST77XX_RED); cv.setCursor(6, 134); cv.print(a.substring(0, 26));
      if (a.length() > 26) { cv.setCursor(6, 152); cv.print(a.substring(26, 52)); }
    } else { cv.setTextColor(ST77XX_GREEN); cv.setCursor(6, 134); cv.print("Nuoc ao on dinh"); }
  }
  cv.setTextSize(1); cv.setTextColor(0xBDF7); cv.setCursor(200, 163); cv.print(ipStr());
  tft.drawRGBBitmap(0, 0, cv.getBuffer(), 320, 172);
}

// --------------------------- BLE CẤU HÌNH (app) -----------------------------
BLECharacteristic* bleTx = nullptr;
String bleBuf;
String bSsid, bPass, bSheet, bScript;

void bleSend(const String& s) {
  if (!bleTx) return;
  for (size_t i = 0; i < s.length(); i += 18) {
    size_t n = s.length() - i < 18 ? s.length() - i : 18;
    bleTx->setValue((uint8_t*)s.c_str() + i, n);
    bleTx->notify();
    delay(12);
  }
}
String bleJson() {
  return "{\"dev\":\"" BLE_DEV_NAME "\",\"fw\":\"1.2\",\"ssid\":\"" + bSsid +
         "\",\"sheet\":\"" + bSheet + "\",\"script\":\"" + bScript +
         "\",\"pass\":" + (bPass.length() ? "1" : "0") +
         ",\"net\":" + (netOk ? "1" : "0") + ",\"eth\":" + (ethUp ? "1" : "0") +
         ",\"wifi\":" + (WiFi.status() == WL_CONNECTED ? "1" : "0") +
         ",\"ip\":\"" + ipStr() + "\",\"seq\":" + String((unsigned long)D.seq) + "}\n";
}
void bleSave() {
  pf.putString("ssid", bSsid); pf.putString("pass", bPass);
  pf.putString("sheet", bSheet); pf.putString("script", bScript);
}
bool scanReq = false;                                  // app yêu cầu quét WiFi -> loop() xử lý
// Quét WiFi tại trạm B; giữ nguyên AP_STA vì B đang chạy web/cloud.
void bleScanWifi() {
  bleSend("SCAN START\n");
  int n = WiFi.scanNetworks(false, true);
  for (int i = 0; i < n && i < 20; i++) {
    String s = WiFi.SSID(i);
    if (!s.length()) continue;
    s.replace("\\", "\\\\"); s.replace("\"", "\\\"");
    bleSend("NET {\"s\":\"" + s + "\",\"r\":" + String(WiFi.RSSI(i)) +
            ",\"e\":" + String(WiFi.encryptionType(i) == WIFI_AUTH_OPEN ? 0 : 1) + "}\n");
    delay(30);
  }
  bleSend("NET END\n");
  WiFi.scanDelete();
}
void bleCmd(String c) {
  c.trim();
  if (c == "INFO" || c == "GET") { bleSend(bleJson()); return; }
  if (c == "SCAN") { scanReq = true; return; }
  if (c.startsWith("SET ")) {
    String kv = c.substring(4); int eq = kv.indexOf('=');
    if (eq < 1) { bleSend("ERR key=value\n"); return; }
    String k = kv.substring(0, eq), v = kv.substring(eq + 1); k.trim(); v.trim();
    if (k == "ssid") bSsid = v;
    else if (k == "pass") bPass = v;
    else if (k == "sheet") bSheet = v;
    else if (k == "script") bScript = v;
    else { bleSend("ERR unknown key\n"); return; }
    bleSend("OK " + k + "\n");
    return;
  }
  if (c == "SAVE" || c == "SAVE=1") {
    bleSave();
    bleSend("OK SAVED\n");
    delay(500); ESP.restart();
  }
  if (c == "REBOOT") { bleSend("OK REBOOT\n"); delay(300); ESP.restart(); }
  bleSend("ERR cmd\n");
}
class BleRx : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* ch) override {
    bleBuf += String(ch->getValue().c_str());          // app gửi 20 byte/gói -> ghép lại theo '\n'
    int i;
    while ((i = bleBuf.indexOf('\n')) >= 0) {
      String cmd = bleBuf.substring(0, i);
      bleBuf.remove(0, i + 1);
      if (cmd.length()) bleCmd(cmd);
    }
    if (bleBuf.length() > 400) bleBuf = "";
  }
};
class BleSrv : public BLEServerCallbacks {
  void onDisconnect(BLEServer*) override { BLEDevice::startAdvertising(); }   // cho điện thoại kết nối lại
};
void startBle() {
  bSsid = cfgSsid; bPass = cfgPass; bSheet = cfgSheet; bScript = cfgScript;
  BLEDevice::init(BLE_DEV_NAME);
  BLEServer* srv = BLEDevice::createServer();
  srv->setCallbacks(new BleSrv());
  BLEService* svc = srv->createService(BLE_SVC_UUID);
  bleTx = svc->createCharacteristic(BLE_TX_UUID, BLECharacteristic::PROPERTY_NOTIFY);
  bleTx->addDescriptor(new BLE2902());   // iOS bắt buộc có CCCD mới nhận notify
  BLECharacteristic* rx = svc->createCharacteristic(BLE_RX_UUID, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_WRITE_NR);
  rx->setCallbacks(new BleRx());
  svc->start();
  BLEAdvertising* adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(BLE_SVC_UUID);
  adv->setScanResponse(true);
  BLEDevice::startAdvertising();
  Serial.println("[BLE] " BLE_DEV_NAME " san sang cau hinh");
}

// ----------------------------- SETUP / LOOP --------------------------------
void setup() {
  Serial.begin(115200);
  pinMode(PIN_OLED_BL, OUTPUT); digitalWrite(PIN_OLED_BL, HIGH);
  tftSPI.begin(TFT_SCK, -1, TFT_MOSI, TFT_CS);
  tft.init(172, 320); tft.setRotation(TFT_ROT); tft.fillScreen(ST77XX_BLACK);
  tft.setTextSize(2); tft.setTextColor(ST77XX_WHITE); tft.setCursor(10, 70); tft.print("Khoi dong tram B...");
  pf.begin("phao", false);
  cfgSsid = pf.getString("ssid", ""); cfgPass = pf.getString("pass", "");
  cfgSheet = pf.getString("sheet", ""); cfgScript = pf.getString("script", DEFAULT_SCRIPT_URL);
  if (cfgScript.length() == 0) cfgScript = DEFAULT_SCRIPT_URL;
  LoRa.setRxBufferSize(1024);
  LoRa.begin(LORA_BAUD, SERIAL_8N1, PIN_LORA_RX, PIN_LORA_TX);
  WiFi.onEvent(onEvt);
  WiFi.mode(WIFI_AP_STA);
  WiFi.softAP(AP_SSID, AP_PASS);
  if (cfgSsid.length()) WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
  ETH.begin(ETH_PHY_W5500, 1, ETH_CS, ETH_INT, -1, SPI3_HOST, ETH_SCLK, ETH_MISO, ETH_MOSI);
  MDNS.begin("phao"); MDNS.addService("http", "tcp", 80);
  setupWeb();
  startBle();
}
void loop() {
  if (scanReq) { scanReq = false; bleScanWifi(); }
  loraPoll();
  web.handleClient();
  static uint32_t lastDraw = 0;
  if (millis() - lastDraw > 1000) { lastDraw = millis(); drawOled(); }
  if (millis() - lastProbe > (netOk ? 60000UL : 15000UL)) { lastProbe = millis(); netOk = probeNet(); }
  if (needUpload) {                      // A không đẩy được mây -> B đẩy hộ nếu B có internet
    needUpload = false;
    if (netOk && D.valid && cloudSend(D.body, "B")) D.upSrc = "B";
  }
}