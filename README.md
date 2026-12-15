# Lab3 – Thiết kế HTN: Nông trại thông minh (3.1) + Bảng LED quảng cáo (3.2)

Một server Spring Boot dùng chung cho cả 2 bài. Thiết bị (Wokwi ESP32 hoặc thiết bị ảo) nói chuyện với server qua MQTT;
người dùng dùng web (máy tính / điện thoại) để giám sát và điều khiển.

```
Wokwi ESP32 farm-01 ─┐                              ┌─ Web (PC/điện thoại): đăng nhập Supabase
Wokwi ESP32 led-01.. ─┼─ MQTT ─ broker.hivemq.com ─ Paho ─ Spring Boot ─ REST + WebSocket/STOMP ─┘
tools/sim-device.mjs ─┘                               │  kiểm tra JWT Supabase (Spring Security)
                                                      └─ JDBC → Supabase Postgres; Supabase Admin API
```

- Logic an toàn (tự tưới theo ngưỡng, **chặn bơm khi bồn cạn**) chạy **trên thiết bị**.
- Server: lưu lịch sử, đẩy cấu hình xuống thiết bị, lịch hẹn giờ, cảnh báo, phát hiện offline, quản lý người dùng & quyền sở hữu thiết bị.

## Thư mục

| Đường dẫn | Nội dung |
|---|---|
| `src/main/java/vn/htn/lab3/` | `config/` bảo mật + WebSocket, `mqtt/` gateway, `service/`, `web/` REST controller, `supabase/` Admin API |
| `src/main/resources/db/migration/V1__init.sql` | Bảng + trigger đồng bộ `profiles` + bật RLS |
| `src/main/resources/static/` | Giao diện web: `index.html` (đăng nhập), `farm.html`, `led.html`, `admin.html` |
| `tools/sim-device.mjs` | Thiết bị ảo (farm + LED) để test không cần Wokwi |
| `wokwi/farm/`, `wokwi/led/` | `sketch.ino`, `diagram.json`, `libraries.txt` cho Wokwi |

## Topic MQTT (`P` = `TOPIC_PREFIX` trong `.env`)

| Topic | Chiều | Nội dung |
|---|---|---|
| `P/farm/{id}/telemetry` | thiết bị → server | `temp, hum, lux, soil, water, pump, fan, lamp, mode` (5 s/lần + khi đổi trạng thái) |
| `P/farm/{id}/cmd` | server → thiết bị | `{"target":"pump","state":true,"duration":30}` hoặc `{"mode":"AUTO"}` |
| `P/farm/{id}/config` | server → thiết bị (retained) | `mode, soilMin, soilMax, tempMax, lightMin, waterMin` |
| `P/led/{id}/content` | server → thiết bị (retained) | `playlist[{text,effect,speed,pause}], brightness, autoBrightness, power, version` |
| `P/{farm,led}/{id}/status` | thiết bị → server (retained, LWT) | `{"online":true,...}` / `{"online":false}` |

Thiết bị im lặng quá 30 giây → server đánh dấu offline và tạo cảnh báo.

## API chính

- `GET /api/public-config` (không cần đăng nhập), `GET /api/me`
- `GET/POST /api/devices`, `PUT /api/devices/{uid}` (đổi tên/vị trí), `PUT /api/devices/{uid}/assign`, `DELETE /api/devices/{uid}` (tạo/gán/xoá: chỉ ADMIN)
- `/api/farm/{uid}/latest | history?range=1h|24h|7d | control | mode | settings | schedules | alerts`
- `/api/led/{uid}/content | power | schedule`
- `/api/admin/users` (tạo, sửa, `/{id}/lock`, `/{id}/password`, xoá) · `/api/logs`
- Không có token → **401**; thiết bị không phải của mình → **403**.
- Realtime: STOMP `ws://<host>/ws`, kênh `/topic/device/{uid}` (chỉ chủ thiết bị hoặc admin được subscribe).

## Cài đặt

1. **Supabase**: tạo project, tắt *Allow new users to sign up*, lấy URL, publishable key, secret key, chuỗi kết nối **Session pooler** (cổng 5432).
2. Chép `.env.example` thành `.env` và điền giá trị. `TOPIC_PREFIX` nên có vài ký tự ngẫu nhiên để không trùng người khác.
3. Chạy server:
   ```bash
   ./mvnw spring-boot:run
   ```
   Lần đầu Flyway tạo bảng, server tạo tài khoản admin (từ `.env`) và nếu `SEED_DEMO=true` thì tạo dữ liệu mẫu:

   | Tài khoản | Mật khẩu | Thiết bị |
   |---|---|---|
   | `ADMIN_EMAIL` | `ADMIN_PASSWORD` | xem tất cả |
   | `user1@htnlab3.local` | `User123456!` | `farm-01`, `led-01` |
   | `user2@htnlab3.local` | `User123456!` | `led-02` |

   Log in ra địa chỉ `http://localhost:8080` và `http://<IP-LAN>:8080` (điện thoại cùng Wi-Fi).
4. Test: `./mvnw test` (test đầy đủ với DB thật: `./mvnw test -Dit=true`).

## Thiết bị ảo (không cần Wokwi)

```bash
cd tools
npm install
node sim-device.mjs                 # mặc định farm-01, led-01, led-02
DEVICES=farm-01 node sim-device.mjs # chỉ 1 thiết bị
```
Script tự đọc `MQTT_URL` và `TOPIC_PREFIX` từ `../.env`.

## Wokwi

1. Vào https://wokwi.com → *New project* → **ESP32**.
2. Dán `wokwi/farm/sketch.ino`, `diagram.json`; tạo file `libraries.txt` (Library Manager) và dán nội dung.
3. Sửa `TOPIC_PREFIX` ở đầu `sketch.ino` cho **giống** `.env`. Bấm ▶.
4. Serial Monitor hiện `MQTT connected` → web thấy số liệu.
5. Bảng LED làm tương tự với `wokwi/led/`. Muốn có `led-02`: nhân bản project, đổi `DEVICE_ID` thành `"led-02"`.

Linh kiện nông trại: DHT22 (GPIO15), LDR (GPIO34), biến trở giả lập độ ẩm đất (GPIO35), HC-SR04 đo mực nước (TRIG 5, ECHO 18),
3 relay bơm/quạt/đèn (26/27/25) + LED tải, LCD 2004 I2C (SDA 21, SCL 22), nút AUTO/MANUAL (32), nút bơm (33), buzzer (19).

Linh kiện bảng LED: MAX7219 8×32 (DIN 23, CLK 18, CS 5), LDR tự chỉnh độ sáng (GPIO34), nút chuyển nội dung (GPIO4), LED trạng thái (GPIO2).

## Kịch bản demo

1. Đăng nhập **user1** → trang Nông trại: số liệu đổi theo thời gian thực, biểu đồ chạy.
2. Trong Wokwi kéo biến trở độ ẩm đất xuống thấp → ở chế độ AUTO bơm tự bật; kéo lên → bơm tắt.
3. Kéo khoảng cách HC-SR04 lên cao (bồn cạn) → bơm bị khoá, buzzer kêu, web hiện cảnh báo CRITICAL.
4. Bấm công tắc Quạt trên web → chế độ chuyển MANUAL, relay quạt trong Wokwi bật.
5. Tạo lịch tưới ở phút kế tiếp → đến giờ bơm tự chạy theo số giây đã đặt.
6. Trang Bảng LED: sửa nội dung có dấu tiếng Việt → bấm Lưu → ma trận Wokwi chạy chữ đã bỏ dấu, web hiện “Bảng đang chạy vN ✓”.
7. Đăng nhập **user2** → chỉ thấy `led-02`; gọi API `farm-01` bị 403.
8. Đăng nhập **admin** → tạo user mới, gán thiết bị, khoá tài khoản, xem nhật ký hoạt động.
9. Dừng Wokwi → sau khoảng 30 giây web hiện *offline*.

> Lưu ý: project Supabase gói free tự tạm dừng sau 7 ngày không dùng → mở dashboard kiểm tra trước hôm demo.
