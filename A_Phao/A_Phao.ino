/*
 ===========================================================================
  PHAO A  -  ESP32-S3 đặt trên phao  (giám sát + cảnh báo sớm ao nuôi)
  Logic đo cảm biến lấy theo sketch AQUA LMK đã chạy ổn.
 ===========================================================================
  Thư viện: OneWire, DallasTemperature, TinyGPSPlus   |   arduino-esp32 core >= 3.0

  Sơ đồ chân:
    GPS      ESP RX=14 (<- TX GPS) , ESP TX=13 (-> RX GPS)
    Mưa AO=6      Rơ le IN=4      pH PO=5 (phân áp 10k/5.6k)      TDS AO=8 (0..2.3V, không phân áp)
    DS18B20  DATA=12 (1 cảm biến = nhiệt độ nước; BẮT BUỘC trở 4.7k kéo lên 3.3V, 100nF gần cảm biến)
    LoRa E32 ESP17 -> RXD module ; ESP18 <- TXD module ; M0,M1 nối GND
    Pin (tuỳ chọn) PIN_BAT qua cầu chia 2:1 (mặc định -1 = tắt)
  Đã bỏ cảm biến độ đục, DO và nhiệt độ đáy. Rơ le chỉ điều khiển thủ công (mặc định TẮT khi mở nguồn).

  Cấu hình: giữ nút BOOT khi cấp nguồn (hoặc lệnh Serial "wifi") -> WiFi "PhaoA-Setup" -> 192.168.4.1
             hoặc app iPhone kết nối BLE "AQUA-A" trong 10 phút sau khi cấp nguồn.
  Lệnh Serial / từ app: ph7, ph4, relay1, relay2, relayinv, wifi, reboot
 ===========================================================================
*/
#include <WiFi.h>
#include <WebServer.h>
#include <DNSServer.h>
#include <HTTPClient.h>
#include <WiFiClientSecure.h>
#include <Preferences.h>
#include <OneWire.h>
#include <DallasTemperature.h>
#include <TinyGPSPlus.h>
#include <esp_sleep.h>
#include <time.h>
#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#include <BLE2902.h>

// ------------------------------ CẤU HÌNH ----------------------------------
#define PIN_GPS_RX   14
#define PIN_GPS_TX   13
#define PIN_RAIN      6
#define PIN_RELAY     4
#define PIN_PH        5
#define PIN_TDS       8
#define PIN_TEMP     12
#define PIN_LORA_RX  18      // chân ESP nhận  <- TXD của E32
#define PIN_LORA_TX  17      // chân ESP phát  -> RXD của E32
#define PIN_BAT      -1      // -1 = không đo pin (chỉ bật khi đã đấu cầu chia 2:1; chân hở sẽ đọc sai)
#define PIN_BOOT      0
#define RELAY_ACTIVE_LOW_DEFAULT 0   // sketch AQUA LMK: kích mức HIGH. Module kích LOW -> gõ lệnh relayinv

#define TEST_MODE 0          // 1 = TEST: gửi LoRa mỗi 6 giây, không ngủ, không WiFi/cloud, không chặn ở trang cấu hình
                             //     -> chạy ổn rồi đặt 0 để dùng thật (tiết kiệm pin)
#define SLEEP_ENABLE (!TEST_MODE)
#define LORA_BAUD 9600
#define GPS_BAUD  9600

// --- hiệu chuẩn / phân áp (giống AQUA LMK) ---
static const float DIVIDER_FACTOR = (10000.0f + 5600.0f) / 5600.0f;   // pH: 10k trên, 5.6k dưới
static const bool  PH_HAS_DIVIDER  = true;
static const bool  TDS_HAS_DIVIDER = false;
static const float PH_V7_DEFAULT = 2.50f, PH_V4_DEFAULT = 3.00f;      // đo lại bằng dung dịch chuẩn: lệnh ph7 / ph4
static const float TDS_TEMP_COEFF = 0.02f;
#define BAT_DIV  2.0f
#define RAIN_DRY 4000        // ADC thô khi khô  (đo thực tế rồi chỉnh)
#define RAIN_WET 1200        // ADC thô khi ướt hoàn toàn

// --- DS18B20 chống lỗi (giống AQUA LMK) ---
#define TEMP_RES_BITS 12
#define TEMP_CONV_MS  800
#define TEMP_TRIES    3
#define TEMP_MAX_JUMP_C 5.0f

// DÁN URL Apps Script (đuôi /exec) vào đây MỘT LẦN, sau đó chỉ cần nhập link Google Sheet
const char* DEFAULT_SCRIPT_URL = "";

// BLE cấu hình: app iPhone thấy "AQUA-A". Chỉ bật 10 phút sau khi cấp nguồn để tiết kiệm pin.
#define BLE_DEV_NAME "AQUA-A"
#define BLE_WINDOW_MS 600000UL
#define BLE_SVC_UUID "6E400001-B5A3-F393-E0A9-E50E24DCCA9E"
#define BLE_RX_UUID  "6E400002-B5A3-F393-E0A9-E50E24DCCA9E"
#define BLE_TX_UUID  "6E400003-B5A3-F393-E0A9-E50E24DCCA9E"

// Ngưỡng cảnh báo
#define PH_LO 6.5f
#define PH_HI 9.0f
#define TDS_HIGH 1000.0f     // ppm
#define T_HIGH 33.0f
#define RAIN_HEAVY 60
#define STRAT_DT 2.0f        // chênh nhiệt mặt-đáy (°C)
#define STRAT_MIN 30         // duy trì (phút)
#define PRE_MIN 120.0f       // cảnh báo sớm nếu dự báo chạm ngưỡng trong 120 phút
#define BAT_LOW_MV 3500
#define BAT_OK_MV  3650
#define EMA_A 0.25f
#define TREND_MS 120000UL    // 2 phút lấy 1 điểm xu hướng
#define TW_N 15              // cửa sổ trượt 15 điểm = 30 phút

// bit cảnh báo (phải trùng với B và Google Script) — bit 4 và 10 để trống (trước là độ đục)
#define AL_PH_LOW (1UL<<0)
#define AL_PH_HIGH (1UL<<1)
#define AL_TDS_HIGH (1UL<<2)
#define AL_T_HIGH (1UL<<3)
#define AL_STRAT (1UL<<5)
#define AL_RAIN (1UL<<6)
#define AL_PRE_PH (1UL<<7)
#define AL_PRE_TDS (1UL<<8)
#define AL_PRE_T (1UL<<9)
#define AL_SENSOR (1UL<<11)
#define AL_BATLOW (1UL<<12)
#define AL_ANOM (1UL<<13)
#define CRIT_MASK 0x3FUL

// cờ độ tin cậy mỗi kênh (5 bit/kênh)
#define FL_RANGE 1
#define FL_FLAT  2
#define FL_NOISE 4
#define FL_DRIFT 8

enum { CH_TW, CH_TB, CH_PH, CH_TDS, NCH };
//                      Tw    Tb    pH    TDS
const float LO[NCH]   = {  0,    0,  0.0f,    0};   // pH 0..14: chặn số rác bằng dải điện áp đầu đo trong calcPh()
const float HI[NCH]   = { 50,   50, 14.0f, 3000};
const float STEP[NCH] = {  3,    3,  1.5,  500};
const float FEPS[NCH] = {0.01, 0.01, 0.002, 0.3};
const uint16_t FN[NCH]= { 240,  240,   60,   60};
const float NSD[NCH]  = { 0.6,  0.6,  0.4,  100};
const float DRT[NCH]  = {   4,    4,  1.0,  400};   // /giờ
const float SGM[NCH]  = {0.15, 0.15, 0.05,    5};
const float SREF[NCH] = { 0.5,  0.5,  0.2,   40};

// Chế độ tiết kiệm năng lượng: 0 ổn định, 1 theo dõi, 2 cảnh báo, 3 pin yếu
const uint16_t MEAS_S[4] = {120, 30, 10, 300};
const uint16_t TX_S[4]   = {300, 120, 30, 900};

// ------------------------------ BIẾN TOÀN CỤC ------------------------------
struct Ch {
  float v = NAN, ema = NAN, ev = 0, prev = NAN, z = 0, slope = 0;
  uint16_t flat = 0; uint8_t spike = 0;
  float h[10]; uint8_t hn = 0, hi = 0;
  float tv[TW_N]; double tt[TW_N]; uint8_t tn = 0; uint32_t lastTrend = 0;
  uint8_t score = 9, fl = 0;
} ch[NCH];

struct TS {                      // 1 cảm biến DS18B20
  DeviceAddress a; bool found = false; float t = NAN; bool valid = false;
  uint32_t lastGood = 0; uint8_t spike = 0; uint8_t fail = 0;
} ts[2];
int tsCount = 0;

Preferences pf;
WebServer web(80);
DNSServer dns;
OneWire oneWire(PIN_TEMP);
DallasTemperature tempSensor(&oneWire);
TinyGPSPlus gps;
HardwareSerial LoRa(1);
HardwareSerial GPSser(2);

String cfgSsid, cfgPass, cfgSheet, cfgScript;
float calV7 = PH_V7_DEFAULT, calV4 = PH_V4_DEFAULT;
bool relayOn = false;
bool relayActLow = RELAY_ACTIVE_LOW_DEFAULT;
void setRelay(bool on) { relayOn = on; digitalWrite(PIN_RELAY, (on ^ relayActLow) ? HIGH : LOW); }
float rainPct = 0, batMv = 0, phVoltage = NAN, tdsVoltage = NAN;
int rainRaw = 0;
double lat = 0, lon = 0;
uint32_t alerts = 0, lastAlertsSent = 0, seq = 0;
uint8_t baseMode = 0; bool lowBat = false;
int topIdx = 9; int etaMin = 9999;
uint8_t anomHour[24]; uint32_t lastAnomCount = 0;
uint32_t lastMeas = 0, lastTx = 0, stratMs = 0, lastEval = 0, curMeasMs = 120000UL;
bool lastCloudOk = false;

// ------------------------------ TIỆN ÍCH -----------------------------------
String sheetId(String s) {
  s.trim();
  int i = s.indexOf("/d/");
  if (i >= 0) { i += 3; int j = s.indexOf('/', i); return j < 0 ? s.substring(i) : s.substring(i, j); }
  return s;
}
uint8_t crc8x(const String& s) { uint8_t c = 0; for (size_t i = 0; i < s.length(); i++) c ^= s[i]; return c; }

// giống AQUA LMK: trung bình 12 mẫu, trả về Volt
float readAdcVoltage(int pin) {
  uint32_t totalMv = 0; const int samples = 12;
  for (int i = 0; i < samples; i++) { totalMv += analogReadMilliVolts(pin); delayMicroseconds(250); }
  return (totalMv / (float)samples) / 1000.0f;
}
float calcPh(float v) {
  if (!isfinite(v) || v < 0.2f || v > 3.2f) return NAN;   // đầu đo hở / mất nguồn: không lấy số rác
  float span = calV4 - calV7;
  if (span < 0.05f) return NAN;          // pH4 phải cao hơn pH7; span âm = hiệu chuẩn ngược -> bỏ
  float x = 7.0f + (v - calV7) * (4.0f - 7.0f) / span;
  if (x < 0.0f || x > 14.0f) return NAN;
  return x;
}
float calcTds(float v, float tC) {
  if (!isfinite(v)) return NAN;
  float t = isfinite(tC) ? tC : 25.0f;
  float comp = 1.0f + TDS_TEMP_COEFF * (t - 25.0f);
  if (comp <= 0.0f) comp = 1.0f;
  float x = v / comp;
  float ppm = (133.42f * x * x * x - 255.86f * x * x + 857.39f * x) * 0.5f;
  return ppm < 0 ? 0 : ppm;
}
int localHour() {
  if (gps.time.isValid() && gps.date.isValid() && gps.date.year() > 2020) return (gps.time.hour() + 7) % 24;
  time_t t = time(nullptr);
  if (t > 1700000000) { struct tm tmv; localtime_r(&t, &tmv); return tmv.tm_hour; }
  return -1;
}

// --------------------------- CẤU HÌNH / PORTAL ------------------------------
bool portalOn = false; uint32_t portalStart = 0;
void loadCfg() {
  pf.begin("phao", false);
  cfgSsid = pf.getString("ssid", ""); cfgPass = pf.getString("pass", "");
  cfgSheet = pf.getString("sheet", ""); cfgScript = pf.getString("script", DEFAULT_SCRIPT_URL);
  if (cfgScript.length() == 0) cfgScript = DEFAULT_SCRIPT_URL;
  calV7 = pf.getFloat("pv7", PH_V7_DEFAULT); calV4 = pf.getFloat("pv4", PH_V4_DEFAULT);   // volt (khoá mới, không lẫn bản cũ)
  relayActLow = pf.getBool("rlow", RELAY_ACTIVE_LOW_DEFAULT);
}
void startPortal() {
  WiFi.mode(WIFI_STA);
  int n = WiFi.scanNetworks();                              // gợi ý tên mạng trong datalist
  String opts;
  for (int i = 0; i < n && i < 15; i++) opts += "<option value=\"" + WiFi.SSID(i) + "\">";
  WiFi.mode(WIFI_AP);
  WiFi.softAP("PhaoA-Setup");
  dns.start(53, "*", WiFi.softAPIP());
  web.on("/", [opts]() {
    String h = "<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1'>"
               "<body style='font-family:sans-serif;max-width:420px;margin:auto;padding:12px'><h2>Cấu hình Phao A</h2>"
               "<form action=/save method=post>WiFi (SSID)<br><input name=ssid list=l style='width:100%' value='" + cfgSsid + "'>"
               "<datalist id=l>" + opts + "</datalist><br>Mật khẩu WiFi<br><input name=pass type=password style='width:100%'><br>"
               "Link Google Sheet<br><input name=sheet style='width:100%' value='" + cfgSheet + "'><br>"
               "URL Apps Script (chỉ nhập 1 lần)<br><input name=script style='width:100%' value='" + cfgScript + "'><br><br>"
               "<button style='padding:10px 20px'>Lưu &amp; khởi động lại</button></form></body>";
    web.send(200, "text/html; charset=utf-8", h);
  });
  web.on("/save", HTTP_POST, []() {
    pf.putString("ssid", web.arg("ssid")); pf.putString("pass", web.arg("pass"));
    pf.putString("sheet", web.arg("sheet")); pf.putString("script", web.arg("script"));
    web.send(200, "text/html; charset=utf-8", "<meta charset=utf-8><h3>Đã lưu. Phao đang khởi động lại...</h3>");
    delay(1500); ESP.restart();
  });
  web.onNotFound([]() { web.sendHeader("Location", "http://192.168.4.1/"); web.send(302, "text/plain", ""); });
  web.begin();
  portalOn = true; portalStart = millis();
  Serial.println("[PORTAL] AP PhaoA-Setup / http://192.168.4.1 (3 phut, BLE + LoRa van chay)");
}
// Portal chạy nền trong loop(): KHÔNG chặn BLE/LoRa như bản cũ (portal 3 phút làm A "im lặng" ngay sau khi nạp).
void portalTick() {
  if (!portalOn) return;
  dns.processNextRequest(); web.handleClient();
  if (millis() - portalStart > 180000UL) {
    web.stop(); dns.stop(); WiFi.mode(WIFI_OFF); portalOn = false;
    Serial.println("[PORTAL] het 3 phut, tat AP");
  }
}

// ------------------------------ DS18B20 (chống lỗi) -------------------------
bool findTempSensors() {                       // tìm tối đa 2 con DS18B20 hợp lệ (CRC + họ 0x28)
  tsCount = 0; oneWire.reset_search();
  DeviceAddress a;
  while (tsCount < 2 && oneWire.search(a)) {
    if (OneWire::crc8(a, 7) == a[7] && a[0] == 0x28) {
      memcpy(ts[tsCount].a, a, sizeof(DeviceAddress));
      ts[tsCount].found = true;
      tempSensor.setResolution(ts[tsCount].a, TEMP_RES_BITS);
      tsCount++;
    }
  }
  for (int i = tsCount; i < 2; i++) ts[i].found = false;
  return tsCount > 0;
}
void readTemps(uint32_t holdMs) {
  if (tsCount < 2) findTempSensors();          // thiếu cảm biến -> tìm lại (giống cơ chế search lại của AQUA LMK)
  bool got[2] = {false, false};
  for (int tr = 0; tr < TEMP_TRIES; tr++) {
    if (tsCount == 0 && !findTempSensors()) { delay(100); continue; }
    tempSensor.requestTemperatures();          // không chờ trong thư viện, ta tự chờ đủ 800 ms
    delay(TEMP_CONV_MS);
    for (int i = 0; i < tsCount; i++) {
      if (got[i]) continue;
      float t = tempSensor.getTempC(ts[i].a);  // thư viện kiểm CRC scratchpad
      bool ok = (t != DEVICE_DISCONNECTED_C) && t > -55.0f && t < 125.0f && fabsf(t - 85.0f) >= 0.01f;  // 85°C = giá trị reset
      if (ok && ts[i].valid && fabsf(t - ts[i].t) > TEMP_MAX_JUMP_C) { if (++ts[i].spike < 3) ok = false; }  // loại spike lẻ
      if (ok) { ts[i].t = t; ts[i].valid = true; ts[i].lastGood = millis(); ts[i].fail = 0; ts[i].spike = 0; got[i] = true; }
      else ts[i].fail++;
    }
    if (got[0] && (tsCount < 2 || got[1])) break;
  }
  bool lost = false;
  for (int i = 0; i < 2; i++) {
    if (got[i]) continue;
    if (ts[i].fail >= TEMP_TRIES) lost = true;
    if (ts[i].valid && millis() - ts[i].lastGood > holdMs) { ts[i].valid = false; ts[i].t = NAN; }   // giữ giá trị tốt cuối trong holdMs
  }
  if (lost) tsCount = 0;                       // ép tìm lại ở lần đo sau
}
float tempOf(int idx) { return (idx < 2 && ts[idx].valid) ? ts[idx].t : NAN; }

// ------------------------------ XỬ LÝ KÊNH ---------------------------------
void calcSlope(Ch& s) {
  if (s.tn < 4) { s.slope = 0; return; }
  double sx = 0, sy = 0, sxx = 0, sxy = 0; int n = s.tn; double t0 = s.tt[0];
  for (int i = 0; i < n; i++) { double x = s.tt[i] - t0, y = s.tv[i]; sx += x; sy += y; sxx += x * x; sxy += x * y; }
  double den = n * sxx - sx * sx;
  s.slope = den > 1e-9 ? (float)((n * sxy - sx * sy) / den) : 0;   // đơn vị / giờ
}
void processCh(int c, float x) {
  Ch& s = ch[c]; uint8_t fl = 0;
  if (isnan(x) || x < LO[c] || x > HI[c]) { fl |= FL_RANGE; s.v = NAN; }
  else {
    s.v = x;
    if (!isnan(s.prev)) {
      float d = fabsf(x - s.prev);
      if (d > STEP[c]) { s.spike = min(10, s.spike + 2); } else if (s.spike) s.spike--;
      if (d < FEPS[c] && !(c == CH_TDS && x < 5)) { if (s.flat < 65000) s.flat++; } else s.flat = 0;
    }
    s.prev = x;
    s.h[s.hi] = x; s.hi = (s.hi + 1) % 10; if (s.hn < 10) s.hn++;
    if (isnan(s.ema)) { s.ema = x; s.ev = 0; s.z = 0; }
    else {
      float dv = x - s.ema, sg = max(sqrtf(s.ev), SGM[c]);
      s.z = dv / sg; s.ema += EMA_A * dv; s.ev = (1 - EMA_A) * (s.ev + EMA_A * dv * dv);   // EMA + phương sai trượt
    }
    if (s.tn == 0 || millis() - s.lastTrend >= TREND_MS) {            // cửa sổ trượt hồi quy tuyến tính
      s.lastTrend = millis();
      if (s.tn == TW_N) { for (int i = 1; i < TW_N; i++) { s.tv[i - 1] = s.tv[i]; s.tt[i - 1] = s.tt[i]; } s.tn--; }
      s.tv[s.tn] = s.ema; s.tt[s.tn] = millis() / 3600000.0; s.tn++;
      calcSlope(s);
    }
    if (s.flat >= FN[c]) fl |= FL_FLAT;
    if (s.hn >= 6) {
      float m = 0; for (int i = 0; i < s.hn; i++) m += s.h[i]; m /= s.hn;
      float v = 0; for (int i = 0; i < s.hn; i++) v += (s.h[i] - m) * (s.h[i] - m);
      if (sqrtf(v / s.hn) > NSD[c]) fl |= FL_NOISE;
    }
    if (s.spike >= 4) fl |= FL_NOISE;
    if (s.tn >= 6 && fabsf(s.slope) > DRT[c]) fl |= FL_DRIFT;
  }
  s.fl = fl;
  int sc = 9;
  if (fl & FL_RANGE) sc = 0;
  else { if (fl & FL_FLAT) sc -= 4; if (fl & FL_NOISE) sc -= 3; if (fl & FL_DRIFT) sc -= 2; }
  s.score = max(sc, 0);
}
bool okCh(int c) { return ch[c].score >= 4 && !isnan(ch[c].ema); }

void preAlert(int c, float thr, bool up, uint32_t bit, float& etaBest) {
  if (!okCh(c) || ch[c].tn < 6) return;
  float sl = ch[c].slope, dist = thr - ch[c].ema;
  if (up ? (dist > 0 && sl > 0) : (dist < 0 && sl < 0)) {
    float eta = dist / sl * 60.0f;
    if (eta < PRE_MIN) { alerts |= bit; if (eta < etaBest) etaBest = eta; }
  }
}
void evaluate() {
  alerts = 0; float etaBest = 9999;
  uint32_t now = millis(), dt = now - lastEval; lastEval = now;
  if (okCh(CH_PH)) { float p = ch[CH_PH].ema; if (p < PH_LO) alerts |= AL_PH_LOW; if (p > PH_HI) alerts |= AL_PH_HIGH; }
  if (okCh(CH_TDS) && ch[CH_TDS].ema > TDS_HIGH) alerts |= AL_TDS_HIGH;
  if (okCh(CH_TW) && ch[CH_TW].ema > T_HIGH) alerts |= AL_T_HIGH;
  if (rainPct > RAIN_HEAVY) alerts |= AL_RAIN;
  preAlert(CH_PH, PH_LO, false, AL_PRE_PH, etaBest); preAlert(CH_PH, PH_HI, true, AL_PRE_PH, etaBest);
  preAlert(CH_TDS, TDS_HIGH, true, AL_PRE_TDS, etaBest);
  preAlert(CH_TW, T_HIGH, true, AL_PRE_T, etaBest);
  etaMin = etaBest < 9999 ? (int)etaBest : 9999;
  float best = 0; topIdx = 9; bool anyBad = false;
  for (int c = 0; c < NCH; c++) {
    if (ch[c].score < 5) anyBad = true;
    if (!okCh(c)) continue;
    float sc = max(fabsf(ch[c].z), fabsf(ch[c].slope) / SREF[c]);
    if (sc > best) { best = sc; topIdx = c; }
  }
  if (best < 1.5f) topIdx = 9;
  if (anyBad) alerts |= AL_SENSOR;
  if (best > 3.5f) alerts |= AL_ANOM;
  if (lowBat) alerts |= AL_BATLOW;
  int h = localHour();
  if ((alerts & (AL_ANOM | AL_PRE_PH | AL_PRE_TDS | AL_PRE_T | CRIT_MASK)) && millis() - lastAnomCount > 600000UL) {
    lastAnomCount = millis();
    if (h >= 0 && anomHour[h] < 250) anomHour[h]++;
  }
  if (alerts & CRIT_MASK) baseMode = 2;
  else if (alerts & (AL_ANOM | AL_PRE_PH | AL_PRE_TDS | AL_PRE_T | AL_SENSOR)) baseMode = 1;
  else baseMode = 0;
}
int peakHour() {
  int bi = -1, bv = 2;
  for (int i = 0; i < 24; i++) if (anomHour[i] > bv) { bv = anomHour[i]; bi = i; }
  return bi < 0 ? 99 : bi;
}

// ------------------------------ ĐO ĐẠC -------------------------------------
void measure() {
  readTemps(curMeasMs * 2 + 10000UL);
  float t1 = tempOf(0);                                          // 1 cảm biến = nhiệt độ nước (mặt)
  float pv = readAdcVoltage(PIN_PH);  phVoltage = PH_HAS_DIVIDER ? pv * DIVIDER_FACTOR : pv;
  float tv = readAdcVoltage(PIN_TDS); tdsVoltage = TDS_HAS_DIVIDER ? tv * DIVIDER_FACTOR : tv;
  float ph = calcPh(phVoltage);
  float tds = calcTds(tdsVoltage, isnan(t1) ? 25.0f : t1);
  rainRaw = analogRead(PIN_RAIN);
  rainPct = constrain((float)(RAIN_DRY - rainRaw) * 100.0f / (RAIN_DRY - RAIN_WET), 0, 100);
  if (PIN_BAT >= 0) {
    batMv = readAdcVoltage(PIN_BAT) * BAT_DIV * 1000.0f;
    if (batMv < BAT_LOW_MV && batMv > 1000) lowBat = true; else if (batMv > BAT_OK_MV) lowBat = false;
  }
  processCh(CH_TW, t1); processCh(CH_PH, ph); processCh(CH_TDS, tds);
  evaluate();
  if ((alerts & CRIT_MASK) & ~lastAlertsSent) lastTx = 0;       // cảnh báo mới -> gửi ngay
  Serial.printf("[%lu] T=%.2f pH=%.2f (%.3fV, cal7=%.3f cal4=%.3f) TDS=%.0f (%.3fV) mua=%d(raw %d) bat=%.0fmV relay=%d al=%lX mode=%d\n",
                millis() / 1000, t1, ph, phVoltage, calV7, calV4, tds, tdsVoltage, (int)rainPct, rainRaw, batMv, relayOn, alerts, lowBat ? 3 : baseMode);
}

// ------------------------------ GỬI DỮ LIỆU --------------------------------
int iv(float x, float k) { return isnan(x) ? -9999 : (int)lroundf(x * k); }
// kênh đang ngoài dải (lỗi đầu đo): gửi -9999 thay vì EMA cũ (tránh app hiện số cũ như pH 6.65 khi đo dung dịch pH 12)
int ivCh(int c, float k) { return (ch[c].fl & FL_RANGE) ? -9999 : iv(ch[c].ema, k); }
// 18 trường: seq,tw,tb,ph,tds,rain,bat,lat,lon,alerts,mode,relay,cloud,rel,flags,top,eta,peak
String buildBody(bool cloudFlag) {
  uint32_t fl = 0; char rel[8];
  for (int c = 0; c < NCH; c++) { fl |= ((uint32_t)ch[c].fl) << (5 * c); rel[c] = '0' + ch[c].score; }
  rel[NCH] = 0;
  char b[220];
  snprintf(b, sizeof b, "%lu,%d,%d,%d,%d,%d,%d,%.5f,%.5f,%lX,%d,%d,%d,%s,%lX,%d,%d,%d",
           (unsigned long)seq, iv(ch[CH_TW].ema, 100), iv(ch[CH_TB].ema, 100), ivCh(CH_PH, 100),
           ivCh(CH_TDS, 1), (int)rainPct, (int)batMv, lat, lon,
           (unsigned long)alerts, lowBat ? 3 : baseMode, relayOn ? 1 : 0, cloudFlag ? 1 : 0, rel,
           (unsigned long)fl, topIdx, etaMin, peakHour());
  return String(b);
}
bool cloudSend(const String& body) {
  if (cfgSsid.length() == 0 || cfgSheet.length() == 0 || cfgScript.length() == 0) return false;
  WiFi.mode(WIFI_STA); WiFi.begin(cfgSsid.c_str(), cfgPass.c_str());
  uint32_t t0 = millis();
  while (WiFi.status() != WL_CONNECTED && millis() - t0 < 10000) delay(100);
  bool ok = false;
  if (WiFi.status() == WL_CONNECTED) {
    configTime(7 * 3600, 0, "pool.ntp.org");
    WiFiClientSecure cl; cl.setInsecure();
    HTTPClient h; h.setFollowRedirects(HTTPC_FORCE_FOLLOW_REDIRECTS); h.setTimeout(9000);
    String url = cfgScript + "?src=A&id=" + sheetId(cfgSheet) + "&d=" + body;
    if (h.begin(cl, url)) { int code = h.GET(); ok = (code == 200); h.end(); }
  }
  WiFi.disconnect(true, false); WiFi.mode(WIFI_OFF);
  return ok;
}
bool calCapture(bool seven) {
  float v = readAdcVoltage(PIN_PH) * (PH_HAS_DIVIDER ? DIVIDER_FACTOR : 1.0f);
  if (!(v > 0.10f && v < 4.50f)) { Serial.println("[CAL] dien ap pH bat thuong: " + String(v, 3) + "V"); return false; }
  if (seven) { calV7 = v; pf.putFloat("pv7", v); } else { calV4 = v; pf.putFloat("pv4", v); }
  float span = calV4 - calV7;
  Serial.printf("[CAL] pH%s = %.3fV -> span %.3fV\n", seven ? "7" : "4", v, span);
  if (span < 0.05f) Serial.println("[CAL] SAI: phai hieu chuan pH 7 TRUOC roi pH 4 (pH4 phai co dien ap CAO hon)");
  return true;
}
void handleCmd(String c) {
  c.trim();
  if (c == "ph7") calCapture(true);
  else if (c == "ph4") calCapture(false);
  else if (c == "relay1") setRelay(true);
  else if (c == "relay2" || c == "relay0") setRelay(false);
  else if (c == "relayinv") { relayActLow = !relayActLow; pf.putBool("rlow", relayActLow); setRelay(relayOn); }
  else if (c == "wifi") { pf.putBool("portal", true); delay(200); ESP.restart(); }
  else if (c == "reboot") { delay(200); ESP.restart(); }
  else if (c.startsWith("ack")) { Serial.println("[ACK] Tram B da nhan goi #" + c.substring(3)); return; }
  else return;
  Serial.println("CMD OK: " + c);
}
void pollLoRa(uint32_t ms) {
  uint32_t t0 = millis(); String line;
  while (millis() - t0 < ms) {
    while (LoRa.available()) {
      char x = LoRa.read();
      if (x == '\n') {
        int p = line.indexOf("C,"), s = line.indexOf('*');
        if (p >= 0 && s > p) {
          String body = line.substring(p, s);
          if (crc8x(body) == (uint8_t)strtol(line.substring(s + 1).c_str(), nullptr, 16)) handleCmd(body.substring(2));
        }
        line = "";
      } else if (x != '\r' && line.length() < 80) line += x;
    }
    delay(5);
  }
}
void readGPS(uint32_t ms) {
  uint32_t t0 = millis();
  while (millis() - t0 < ms) { while (GPSser.available()) gps.encode(GPSser.read()); delay(2); }
  if (gps.location.isValid() && gps.location.age() < 5000) { lat = gps.location.lat(); lon = gps.location.lng(); }
}
void sendCycle() {
  readGPS(1200);
  seq++;
  bool crit = (alerts & CRIT_MASK) != 0;
  bool cloudOk = false;
  if (!TEST_MODE && !portalOn && (!lowBat || crit)) cloudOk = cloudSend(buildBody(true));   // portal đang mở: không đổi WiFi kẻo mất AP
  lastCloudOk = cloudOk;
  String body = "P," + buildBody(cloudOk);
  char tail[8]; snprintf(tail, sizeof tail, "*%02X\n", crc8x(body));
  LoRa.print(body); LoRa.print(tail); LoRa.flush();
  lastAlertsSent = alerts & CRIT_MASK;
  Serial.println("[TX] " + body + " cloud=" + String(cloudOk));
  pollLoRa(4000);                                                  // cửa sổ nhận lệnh từ B (đủ cho B gửi lặp)
}
void idleSleep(uint32_t ms) {
  if (ms < 1500 || !SLEEP_ENABLE) { delay(ms < 1500 ? ms : 500); return; }
  Serial.flush();
  esp_sleep_enable_timer_wakeup((uint64_t)ms * 1000ULL);
  esp_light_sleep_start();
}

// --------------------------- BLE CẤU HÌNH (app) -----------------------------
BLECharacteristic* bleTx = nullptr;
String bleBuf;
bool scanReq = false;                                  // app yêu cầu quét WiFi -> loop() xử lý (không chặn BLE task)
bool bleOn = false; uint32_t bleStartMs = 0;
String bSsid, bPass, bSheet, bScript;
bool bRelayLow = false;
float bCal7 = PH_V7_DEFAULT, bCal4 = PH_V4_DEFAULT;

void bleSend(const String& s) {
  if (!bleTx) return;
  for (size_t i = 0; i < s.length(); i += 18) {   // BLE mặc định 20 byte/kênh -> chia 18 cho chắc
    size_t n = s.length() - i < 18 ? s.length() - i : 18;
    bleTx->setValue((uint8_t*)s.c_str() + i, n);
    bleTx->notify();
    delay(12);
  }
}
String bleJson() {
  float p = (isnan(ch[CH_PH].ema) || (ch[CH_PH].fl & FL_RANGE)) ? -1 : ch[CH_PH].ema;
  float pv = isfinite(phVoltage) ? phVoltage : -1;
  String j = "{\"dev\":\"" BLE_DEV_NAME "\",\"fw\":\"1.3\",\"ssid\":\"" + bSsid +
             "\",\"sheet\":\"" + bSheet + "\",\"script\":\"" + bScript +
             "\",\"rlow\":" + (bRelayLow ? "1" : "0") +
             ",\"cal7\":" + String(bCal7, 3) + ",\"cal4\":" + String(bCal4, 3) +
             ",\"span\":" + String(bCal4 - bCal7, 3) +
             ",\"phv\":" + String(pv, 3) + ",\"ph\":" + String(p, 2) +
             ",\"relay\":" + (relayOn ? "1" : "0") + ",\"pass\":" + (bPass.length() ? "1" : "0") + "}\n";
  return j;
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
    else if (k == "rlow") { bRelayLow = v.toInt() != 0; relayActLow = bRelayLow; setRelay(relayOn); }
    else if (k == "relay") setRelay(v.toInt() != 0);
    else if (k == "calreset") {
      calV7 = PH_V7_DEFAULT; calV4 = PH_V4_DEFAULT;
      pf.putFloat("pv7", calV7); pf.putFloat("pv4", calV4);
      bCal7 = calV7; bCal4 = calV4;
    }
    else if (k == "ph7" || k == "ph4") {
      bool seven = (k == "ph7");
      if (!calCapture(seven)) { bleSend("ERR cal voltage\n"); return; }
      bCal7 = calV7; bCal4 = calV4;
      bleSend("OK " + k + " span=" + String(bCal4 - bCal7, 3) + "\n");
      return;
    }
    else { bleSend("ERR unknown key\n"); return; }
    bleSend("OK " + k + "\n");
    return;
  }
  if (c == "SAVE" || c == "SAVE=1") {
    pf.putString("ssid", bSsid); pf.putString("pass", bPass);
    pf.putString("sheet", bSheet); pf.putString("script", bScript);
    pf.putBool("rlow", bRelayLow); pf.putBool("portal", false);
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
void startBle() {
  if (bleOn) return;
  bSsid = cfgSsid; bPass = cfgPass; bSheet = cfgSheet; bScript = cfgScript;
  bRelayLow = relayActLow; bCal7 = calV7; bCal4 = calV4;
  BLEDevice::init(BLE_DEV_NAME);
  BLEServer* srv = BLEDevice::createServer();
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
  bleOn = true; bleStartMs = millis();
  Serial.println("[BLE] " BLE_DEV_NAME " san sang cau hinh (10 phut)");
}
void stopBle() {
  if (!bleOn) return;
  BLEDevice::stopAdvertising();
  BLEDevice::deinit(true);
  bleTx = nullptr; bleOn = false;
  Serial.println("[BLE] tat de tiet kiem pin");
}
// Quét WiFi tại phao (app chọn mạng thay vì gõ tay). Gọi từ loop() vì scan đồng bộ vài giây.
void bleScanWifi() {
  bleSend("SCAN START\n");
  WiFi.mode(WIFI_STA);
  WiFi.disconnect(false, false);                       // chỉ quét, không xoá cấu hình đã lưu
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
  if (portalOn) { WiFi.mode(WIFI_AP); WiFi.softAP("PhaoA-Setup"); }   // đang mở portal thì trả lại AP
  else WiFi.mode(WIFI_OFF);                                           // trả lại chế độ tiết kiệm pin
}

// ------------------------------ SETUP / LOOP -------------------------------
void setup() {
  Serial.begin(115200);
  Serial.println("\n[BOOT] Phao A fw 1.3 - BLE " BLE_DEV_NAME " 10 phut, LoRa TX theo chu ky");
  loadCfg();
  digitalWrite(PIN_RELAY, relayActLow ? HIGH : LOW);   // ghi mức TẮT trước khi đặt OUTPUT để rơ le không giật
  pinMode(PIN_RELAY, OUTPUT); setRelay(false);          // luôn TẮT khi mở nguồn
  pinMode(PIN_BOOT, INPUT_PULLUP);
  analogReadResolution(12);
  analogSetPinAttenuation(PIN_RAIN, ADC_11db); analogSetPinAttenuation(PIN_PH, ADC_11db); analogSetPinAttenuation(PIN_TDS, ADC_11db);
  if (PIN_BAT >= 0) analogSetPinAttenuation(PIN_BAT, ADC_11db);
  LoRa.setRxBufferSize(1024);
  LoRa.begin(LORA_BAUD, SERIAL_8N1, PIN_LORA_RX, PIN_LORA_TX);
  GPSser.begin(GPS_BAUD, SERIAL_8N1, PIN_GPS_RX, PIN_GPS_TX);
  tempSensor.begin(); tempSensor.setWaitForConversion(false);
  findTempSensors();
  Serial.printf("[TEMP] tim thay %d cam bien DS18B20 (can 2; kiem tra tro 4.7k + day)\n", tsCount);
  memset(anomHour, 0, sizeof anomHour);
  delay(2500);
  if ((!TEST_MODE && cfgSsid.length() == 0) || pf.getBool("portal", false) || digitalRead(PIN_BOOT) == LOW) {
    pf.putBool("portal", false);
    startPortal();                  // chạy nền trong loop(), không chặn LoRa/BLE
  }
  startBle();                       // BLE bật sau portal vài giây (trước đây portal chặn 3 phút -> A "im lặng")
  measure(); lastMeas = millis(); lastTx = 0;
}
void loop() {
  portalTick();
  uint32_t now = millis();
  if (bleOn && millis() - bleStartMs > BLE_WINDOW_MS) stopBle();
  if (scanReq && bleOn) { scanReq = false; bleScanWifi(); }
  while (Serial.available()) { String l = Serial.readStringUntil('\n'); handleCmd(l); }
  uint8_t m = lowBat ? 3 : baseMode;
  uint32_t measMs = MEAS_S[m] * 1000UL, txMs = TX_S[m] * 1000UL;
  if (lowBat && (alerts & CRIT_MASK)) { measMs = 60000UL; txMs = 120000UL; }   // pin yếu nhưng đang cảnh báo: ưu tiên dữ liệu quan trọng
  if (TEST_MODE) { measMs = 5000UL; txMs = 6000UL; }
  curMeasMs = measMs;
  if (now - lastMeas >= measMs) { measure(); lastMeas = millis(); }
  now = millis();
  if (lastTx == 0 || now - lastTx >= txMs) { sendCycle(); lastTx = millis(); }
  now = millis();
  uint32_t ea = now - lastMeas, eb = now - lastTx;
  uint32_t a = ea >= measMs ? 0 : measMs - ea, b = eb >= txMs ? 0 : txMs - eb;
  if (bleOn) delay(20); else if (portalOn) delay(10); else idleSleep(min(a, b));
}