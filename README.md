# AQUA FLOAT — phao thông minh cho ao nuôi

| Thành phần | File | Vai trò |
|---|---|---|
| Phao A | `A_Phao/A_Phao.ino` | Đo pH, TDS, **1 nhiệt độ nước**, mưa, pin, GPS; tự đánh giá độ tin cậy, dự báo sớm, gửi LoRa hoặc đẩy Google Sheet. |
| Trạm B | `B_Nhan/B_Nhan.ino` | Nhận LoRa, màn TFT 1.47", RJ45/WiFi, web nội bộ, đẩy Google Sheet hộ A, điều khiển rơ le trên A. |
| App iPhone | `ios/` | Tổng quan, xu hướng, cảnh báo, **cấu hình A/B qua Bluetooth**, đọc LAN hoặc Google Sheet. |
| Cloud | `cloud/apps-script.gs` | Google Apps Script ghi/đọc Sheet (khuyến nghị). `cloud/server.js` là bản Node dự phòng. |

---

## 1. Hệ thống chạy thế nào

```
Phao A ──(WiFi)──► Google Sheet  ◄──(apps script JSON)── iPhone
   │
   └──(LoRa E32)──► Trạm B ──(RJ45/WiFi)──► Google Sheet
                       │
                       └── web nội bộ cho iPhone cùng mạng
```

- A có WiFi → tự gửi thẳng lên Sheet (`cloud=1`).
- A mất WiFi → gửi LoRa sang B; B có internet thì đẩy hộ (giữ nguyên `seq` để không trùng dòng).
- Không có internet → vẫn xem được trên web B/OLED và app ở chế độ LAN.
- B gửi lệnh xuống A ngay sau mỗi khung LoRa (A mở cửa sổ nghe 4 giây). Lệnh rơ le được **lặp 2 lần mỗi khung, tối đa 6 khung** cho tới khi khung của A xác nhận đúng trạng thái.

---

## 2. Sơ đồ chân

### Phao A (ESP32-S3)

| Chức năng | GPIO | Ghi chú |
|---|---|---|
| GPS TX → ESP RX / GPS RX ← ESP TX | 14 / 13 | UART 9600 |
| Cảm biến mưa AO | 6 | ADC |
| Rơ le IN | 4 | Mặc định TẮT khi cấp nguồn |
| pH PO | 5 | Qua phân áp 10k/5.6k (hệ số 2.786) |
| TDS AO | 8 | 0–2.3 V, **không** phân áp |
| DS18B20 DATA | 12 | 1 cảm biến nhiệt độ nước, trở 4.7k lên 3V3 |
| LoRa E32 RXD ← ESP TX / TXD → ESP RX | 17 / 18 | M0, M1 nối GND |
| Pin (tuỳ chọn) | −1 (tắt) | Cầu chia 2:1 nếu dùng |

Đã bỏ nhiệt độ đáy, độ đục và DO.

### Trạm B (ESP32-S3)

| Chức năng | GPIO |
|---|---|
| W5500 MISO / MOSI / SCLK / CS / INT | 1 / 4 / 5 / 6 / 7 |
| TFT ST7789 SCL / SDA / RES / DC / CS / BL | 13 / 12 / 11 / 10 / 9 / 8 |
| LoRa E32 RX / TX | 18 / 17 |

---

## 3. Nạp firmware

1. Arduino IDE 2.x → Boards Manager → **esp32 by Espressif 3.x**.
2. Board **ESP32S3 Dev Module**:
   - USB CDC On Boot: **Enabled**
   - Flash Size: theo module (4/8 MB)
   - **Partition Scheme: `Huge APP (3MB No OTA)`** — **bắt buộc cho cả A và B**: A đã 99% bộ nhớ ở partition mặc định (BLE + WiFi + GPS + LoRa), B vượt 1.31 MB (BLE + WiFi + WebServer + TFT).
3. Library Manager:
   - A: **TinyGPSPlus**, **OneWire**, **DallasTemperature**
   - B: **Adafruit ST7735 and ST7789 Library**, **Adafruit GFX Library**, **Adafruit BusIO**
   - BLE, WiFi, WebServer… có sẵn trong core esp32.
4. Mở `A_Phao/A_Phao.ino` và `B_Nhan/B_Nhan.ino` → Upload.
5. A đặt `TEST_MODE 0` (chạy thật: ngủ tiết kiệm pin, gửi theo chu kỳ: đo 2 phút/lần, LoRa 5 phút/lần). Muốn test nhanh thì đổi thành `1` (gửi LoRa mỗi 6 giây, không ngủ/WiFi).

E32 hai đầu phải cùng kênh, cùng tốc độ không khí, UART 9600 8N1, chế độ trong suốt (M0 = M1 = GND).

---

## 4. Cấu hình bằng app (Bluetooth)

- Bật nguồn A → khoảng **5 giây** sau phát BLE tên **`AQUA-A`** (10 phút), LoRa gửi khung đầu ngay.
- B cắm điện → phát BLE thường trực tên **`AQUA-B`**.
- App → tab **Thiết bị** → quét → kết nối → nhập:
  - WiFi: bấm **Quét WiFi** → thiết bị quét tại chỗ → chọn mạng trong danh sách (không phải gõ tay tên WiFi)
  - Mật khẩu WiFi
  - Link Google Sheet
  - URL Apps Script (`/exec`)
  - Đảo mức rơ le (nếu module kích LOW)
  - Với A: hiệu chuẩn pH 7 / pH 4, bật/tắt rơ le ngay
- Bấm **Lưu & khởi động lại**.

Giao thức BLE dùng Nordic UART (`6E400001-…`), lệnh dạng text:

| Lệnh | Ý nghĩa |
|---|---|
| `INFO` | Trả JSON cấu hình + điện áp pH |
| `SET key=value` | `ssid`, `pass`, `sheet`, `script`, `rlow`, `relay`, `ph7`, `ph4` |
| `SAVE` | Ghi NVS và khởi động lại |
| `REBOOT` | Khởi động lại |
| `SCAN` | Quét WiFi tại thiết bị, trả `SCAN START` → `NET {"s":..,"r":..,"e":..}` → `NET END` |

Vẫn có đường cấu hình cũ: giữ nút **BOOT** khi cấp nguồn → WiFi `PhaoA-Setup` → `http://192.168.4.1`; B: WiFi `PhaoB` (mật khẩu `12345678`) → `http://192.168.4.1/config`.

---

## 5. Google Sheet (cloud)

1. Tạo Google Sheet mới.
2. Trong Sheet: **Tiện ích mở rộng → Apps Script**, dán toàn bộ `cloud/apps-script.gs`.
3. **Triển khai → Tuỳ chọn triển khai mới → Ứng dụng web**:
   - Thực thi dưới dạng: **Tôi**
   - Ai có quyền truy cập: **Mọi người**
4. Copy URL kết thúc bằng `/exec`, dán vào cấu hình BLE của A và B (mục URL Apps Script) và vào app (Cài đặt → Google Sheet).
5. Dán link Google Sheet vào cấu hình BLE (firmware tự tách `id`).

Script tạo sheet `Data` với 20 cột: `time, src, seq, tw, tb, ph, tds, rain, bat, lat, lon, alerts, mode, relay, cloud, rel, flags, top, eta, peak`.

App đọc:
- `?action=latest&device=A`
- `?action=history&device=A&n=120`

Bản Node (`cloud/server.js`) vẫn dùng được nhưng app hiện đọc JSON của Apps Script, không phải API cũ của Node.

---

## 6. Hiệu chuẩn pH (quan trọng)

1. Rửa đầu đo, ngâm vào dung dịch chuẩn **pH 7.0**, đợi 1–2 phút.
2. Trong app (tab Thiết bị, đang kết nối `AQUA-A`) bấm **pH 7.0**. Ghi lại điện áp hiển thị.
3. Rửa sạch, ngâm dung dịch **pH 4.0**, bấm **pH 4.0**.
4. Chênh lệch điện áp (span) phải **0.3–0.6 V** với module 5 V thông dụng (0.2–0.4 V với module 3.3 V). Span âm hoặc quá nhỏ = làm lại đúng thứ tự pH 7 trước, pH 4 sau.

Code chấp nhận pH **0–14** (đo được cả dung dịch kiềm mạnh như pH 12). Chỉ khi **điện áp đầu đo ra ngoài 0.2–3.2 V** (hở dây, mất nguồn module) mới coi là lỗi: firmware gửi `-9999` / `ph:-1`, app hiện `—` và bật cảnh báo cảm biến thay vì hiện lại số cũ (lỗi cũ: đo pH 12 mà app vẫn hiện 6.65 của ao).

Có thể hiệu chuẩn từ web B: nút **pH 7.0 / pH 4.0** (lệnh đi LoRa xuống A).

---

## 7. Điều khiển rơ le từ B

- Web B → **Bật / Tắt** → lệnh `relay1` / `relay2`.
- B gửi lệnh 2 lần trong cửa sổ nghe của A, lặp tối đa 6 khung; khi khung kế tiếp của A báo đúng trạng thái, B dừng gửi.
- Nếu rơ le không nhảy dù trạng thái trên web đã đổi: bật **Đảo mức rơ le** (app hoặc lệnh `relayinv`) vì module đang kích mức LOW.
- Khoảng cách LoRa xa làm tăng số khung cần lặp; chờ 10–30 giây.

---

## 8. App iPhone

- SwiftUI thuần, **iOS 15+**, giao diện tối, hiệu ứng nước, thẻ kính, biểu đồ tự vẽ (không cần thư viện ngoài).
- 5 tab: Tổng quan, Xu hướng, Cảnh báo, Thiết bị (BLE), Cài đặt.
- Nguồn dữ liệu: **LAN** (`phao.local` / IP trạm B) hoặc **Google Sheet** (URL Apps Script).
- Lịch sử LAN chỉ lưu RAM trong phiên app; lịch sử dài hạn nằm trong Sheet.

### Tạo `.ipa` khi chỉ có Windows

Máy này không có Xcode nên **không ký được IPA trực tiếp**. Cách chuẩn:

1. Đưa thư mục này lên GitHub (giữ `.github/workflows/build-ipa.yml`). Workflow tự tìm `ios/project.yml` nên đặt ở gốc repo hay thư mục con đều được.
2. Actions → **Build AquaFloat IPA** → Run workflow. Runner là **`macos-15`** (GitHub đã khai tử `macos-14` từ 11/2026 — đây chính là lỗi `The configuration 'macos-14-arm64-us-default' is not supported`).
3. Tải artifact `AquaFloat-ipa` → giải nén `AquaFloat-unsigned.ipa`.
4. Ký và cài bằng **Sideloadly** hoặc **AltStore** với Apple ID.

Lưu ý: IPA tạo ra **chưa ký**, không cài thẳng bằng AirDrop. Apple ID miễn phí hết hạn sau **7 ngày**; tài khoản Developer 99 USD/năm ký 1 năm. iOS sẽ hỏi quyền **Bluetooth** và **Mạng nội bộ** — phải cho phép.

### App Android (`.apk`)

- Kotlin + Jetpack Compose, **Android 8.0+** (API 26), 5 tab như bản iOS, cấu hình A/B qua Bluetooth và biểu đồ tự vẽ.
- **10 mức nước** (bản 1.3): tab **Cài đặt** → *Mực nước* → chọn 1 trong 10 mức **0.3 m → 3.0 m**. Nhiệt độ, pH, TDS, mưa, pin, rơ le, cảnh báo, GPS và lịch sử 3 giờ đi theo mức đang chọn; chuyển mức là biểu đồ đổi ngay. Bản APK này **không đọc LAN / Google Sheet** nữa (dữ liệu lấy theo mức nước), nên tải `A_Phao.ino` 1.3 vẫn cấu hình được WiFi/Sheet qua BLE.
- APK trong thư mục `build/` đã **ký sẵn** bằng `android/aqua-release.jks` (mật khẩu `aquafloat`, alias `aquafloat`) nên cài trực tiếp: bật *Cài đặt từ nguồn không xác định* rồi mở file.
- Lần đầu mở app, cấp quyền **Thiết bị lân cận / Bluetooth** để quét AQUA-A, AQUA-B. Android không hỏi quyền mạng nội bộ.
- Build lại: `cd android` rồi `gradle assembleRelease` (cần JDK 17+ và Android SDK 34; `local.properties` trỏ tới SDK).

---

## 9. Ngưỡng & chế độ (trong `A_Phao.ino`)

| Thông số | Giá trị |
|---|---|
| pH | 6.5 – 9.0 (`PH_LO`, `PH_HI`) |
| TDS | ≤ 1000 ppm (`TDS_HIGH`) |
| Nhiệt độ nước | ≤ 33 °C (`T_HIGH`) |
| Mưa lớn | ≥ 60 % (`RAIN_HEAVY`) |
| Dự báo trước | 120 phút (`PRE_MIN`) |
| Chế độ | 0 ổn định / 1 theo dõi / 2 cảnh báo / 3 pin yếu |

Bit cảnh báo: 0 pH thấp, 1 pH cao, 2 TDS cao, 3 nhiệt cao, 6 mưa, 7–9 dự báo pH/TDS/nhiệt, 11 cảm biến, 12 pin yếu, 13 bất thường. Bit 4, 5, 10 để trống.

---

## 10. Lỗi thường gặp

| Hiện tượng | Kiểm tra |
|---|---|
| Nạp A xong không thấy BLE, B không nhận LoRa | Bản fw ≤ 1.2 tự mở portal cấu hình **chặn 3 phút** ở lần khởi động (khi chưa lưu WiFi) nên A "im lặng". Fw **1.3**: portal chạy nền, BLE có sau ~5 giây, LoRa gửi ngay. Hoặc để `TEST_MODE 1` khi test nhanh |
| Không thấy `AQUA-A` | A chỉ phát BLE 10 phút sau khi cấp nguồn → reset A; bật Bluetooth + quyền trong iOS |
| App không lưu cấu hình | Bấm **Lưu & khởi động lại**, chờ A/B khởi động lại rồi kết nối lại |
| pH ra 0.60 hoặc số vô lý | Hiệu chuẩn lại pH 7 → pH 4; kiểm tra `PH_HAS_DIVIDER` và điện áp trong app |
| Đo pH 12 mà app hiện số cũ (6.65) | Đã sửa ở fw 1.2: nạp lại `A_Phao.ino`; nếu vẫn cũ, nạp cả app 1.2 (app cũ giữ số cuối) |
| Bấm **Quét WiFi** không ra mạng | A chỉ quét khi còn trong 10 phút BLE; B luôn quét. Chờ ~5–10 giây, giữ app ở tab Thiết bị |
| Không có nhiệt độ | Thiếu trở 4.7k, sai chân 12, DS18B20 lỗi |
| B không nhận LoRa | Đảo 17/18, khác kênh/tốc độ không khí, thiếu anten, nguồn E32 yếu |
| Rơ le không nhảy | Bật đảo mức rơ le; kiểm tra chân 4 và nguồn module |
| B không lên mạng dây | SPI 1/4/5/6/7, W5500 3V3, thử `ETH_PHY_ADDR` 0/1 |
| Không ghi được Sheet | URL phải kết thúc `/exec`, quyền “Mọi người”, đúng link Sheet |
| App LAN không thấy B | Chung WiFi/RJ45, cho quyền mạng nội bộ, nhập IP trực tiếp |
| Sketch B quá lớn | Chọn Partition Scheme **Huge APP (3MB)** |

---

## 11. Giới hạn đã biết

- LoRa một chiều A → B; lệnh B → A chỉ gửi trong cửa sổ 4 giây sau mỗi khung, nên có độ trễ.
- “8 km” chỉ đạt với E32-433T30D, anten tốt, thẳng tầm nhìn.
- Lịch sử trên app LAN là RAM; muốn xem nhiều ngày phải dùng Google Sheet.
- A ngủ tiết kiệm pin sau 10 phút cấu hình BLE; muốn cấu hình lại phải reset A.
- AP cấu hình và web B không có mật khẩu mạnh, chỉ nên dùng trong LAN.
- Không OTA, không thẻ SD, không RTC: giờ lấy từ GPS (A) và NTP (B).
- Google Apps Script có hạn mức gọi/ngày; app đang đọc mỗi 15 giây ở chế độ Sheet.
