// =====================================================================
// Lab3 3.1 – Smart farm node (ESP32 + Wokwi)
// Sensors: DHT22, LDR module, potentiometer (soil), HC-SR04 (water tank)
// Outputs: 3 relays (pump / fan / lamp), LCD 2004 I2C, buzzer
// MQTT: broker.hivemq.com, topics <TOPIC_PREFIX>/farm/<DEVICE_ID>/...
// Safety logic runs HERE on the device (auto irrigation + dry-run protection).
// =====================================================================
#include <WiFi.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <DHTesp.h>
#include <LiquidCrystal_I2C.h>

// ---------- Change these to match your server .env ----------
#define TOPIC_PREFIX "htnlab3-h0g5"
#define DEVICE_ID    "farm-01"
const char* WIFI_SSID = "Wokwi-GUEST";
const char* WIFI_PASS = "";
const char* MQTT_HOST = "broker.hivemq.com";
const int   MQTT_PORT = 1883;

// ---------- Pins ----------
#define PIN_DHT     15
#define PIN_LDR     34   // ADC1 (ADC2 cannot be used together with Wi-Fi)
#define PIN_SOIL    35   // ADC1, potentiometer simulates soil moisture
#define PIN_TRIG    5
#define PIN_ECHO    18
#define PIN_PUMP    26
#define PIN_FAN     27
#define PIN_LAMP    25
#define PIN_BTN_MODE 32  // AUTO <-> MANUAL
#define PIN_BTN_PUMP 33  // local pump on/off
#define PIN_BUZZER  19

#define TANK_DEPTH_CM 200.0  // distance sensor -> tank bottom

DHTesp dht;
LiquidCrystal_I2C lcd(0x27, 20, 4);
WiFiClient wifiClient;
PubSubClient mqtt(wifiClient);

String base = String(TOPIC_PREFIX) + "/farm/" + DEVICE_ID;

// ---------- State ----------
float temp = NAN, hum = NAN, lux = 0, soil = 0, water = 0;
bool autoMode = true;
// index 0 = pump, 1 = fan, 2 = lamp
const char* NAMES[3] = {"pump", "fan", "lamp"};
const int   PINS[3]  = {PIN_PUMP, PIN_FAN, PIN_LAMP};
bool out[3] = {false, false, false};
unsigned long holdUntil[3] = {0, 0, 0}; // command with duration: keep state until this time

struct Config { float soilMin = 30, soilMax = 60, tempMax = 32, lightMin = 300, waterMin = 15; } cfg;

unsigned long lastRead = 0, lastTelemetry = 0, lastLcd = 0, lastBeep = 0, lastMqttTry = 0;
bool changed = false;

// ---------- Helpers ----------
void setOutput(int i, bool on) {
  if (i == 0 && on && water < cfg.waterMin) on = false; // dry-run protection
  if (out[i] != on) { out[i] = on; changed = true; }
  digitalWrite(PINS[i], on ? HIGH : LOW);
}

float readLux() {
  // Formula from Wokwi docs (photoresistor sensor), adapted for ESP32 12-bit ADC / 3.3V
  const float GAMMA = 0.7, RL10 = 50;
  int a = analogRead(PIN_LDR);
  float v = a / 4095.0 * 3.3;
  if (v >= 3.29) v = 3.29;
  if (v <= 0.01) v = 0.01;
  float r = 2000 * v / (1 - v / 3.3);
  return pow(RL10 * 1e3 * pow(10, GAMMA) / r, 1 / GAMMA);
}

float readWaterPercent() {
  digitalWrite(PIN_TRIG, LOW);  delayMicroseconds(2);
  digitalWrite(PIN_TRIG, HIGH); delayMicroseconds(10);
  digitalWrite(PIN_TRIG, LOW);
  long us = pulseIn(PIN_ECHO, HIGH, 30000);
  if (us == 0) return water; // timeout: keep old value
  float cm = us / 58.0;
  float pct = (TANK_DEPTH_CM - cm) / TANK_DEPTH_CM * 100.0;
  return constrain(pct, 0, 100);
}

void readSensors() {
  TempAndHumidity th = dht.getTempAndHumidity();
  if (!isnan(th.temperature)) { temp = th.temperature; hum = th.humidity; }
  lux = readLux();
  soil = analogRead(PIN_SOIL) / 4095.0 * 100.0;
  water = readWaterPercent();
}

void autoControl() {
  unsigned long now = millis();
  if (autoMode) {
    // Pump with hysteresis: ON below soilMin, OFF above soilMax
    if (now >= holdUntil[0]) {
      if (soil < cfg.soilMin) setOutput(0, true);
      else if (soil > cfg.soilMax) setOutput(0, false);
    }
    if (now >= holdUntil[1] && !isnan(temp)) setOutput(1, temp > cfg.tempMax);
    if (now >= holdUntil[2]) setOutput(2, lux < cfg.lightMin);
  } else {
    // MANUAL: only end timed commands
    for (int i = 0; i < 3; i++) {
      if (holdUntil[i] && now >= holdUntil[i]) { holdUntil[i] = 0; setOutput(i, false); }
    }
  }
  if (out[0] && water < cfg.waterMin) setOutput(0, false); // always protect pump
}

// ---------- MQTT ----------
void publishTelemetry() {
  JsonDocument d;
  if (!isnan(temp)) d["temp"] = round(temp * 10) / 10.0;
  if (!isnan(hum))  d["hum"]  = round(hum * 10) / 10.0;
  d["lux"] = round(lux);
  d["soil"] = round(soil * 10) / 10.0;
  d["water"] = round(water * 10) / 10.0;
  d["pump"] = out[0]; d["fan"] = out[1]; d["lamp"] = out[2];
  d["mode"] = autoMode ? "AUTO" : "MANUAL";
  char buf[256];
  serializeJson(d, buf);
  mqtt.publish((base + "/telemetry").c_str(), buf);
  lastTelemetry = millis();
  changed = false;
}

void onMessage(char* topic, byte* payload, unsigned int len) {
  JsonDocument d;
  if (deserializeJson(d, payload, len)) return;
  String t = topic;
  Serial.printf("MQTT <- %s : %.*s\n", topic, len, (char*)payload);

  if (t.endsWith("/config")) {
    cfg.soilMin  = d["soilMin"]  | cfg.soilMin;
    cfg.soilMax  = d["soilMax"]  | cfg.soilMax;
    cfg.tempMax  = d["tempMax"]  | cfg.tempMax;
    cfg.lightMin = d["lightMin"] | cfg.lightMin;
    cfg.waterMin = d["waterMin"] | cfg.waterMin;
    if (d["mode"].is<const char*>()) autoMode = String((const char*)d["mode"]) == "AUTO";
  } else if (t.endsWith("/cmd")) {
    if (d["mode"].is<const char*>()) autoMode = String((const char*)d["mode"]) == "AUTO";
    if (d["target"].is<const char*>()) {
      String target = d["target"].as<const char*>();
      for (int i = 0; i < 3; i++) {
        if (target == NAMES[i]) {
          bool on = d["state"] | false;
          int dur = d["duration"] | 0;
          holdUntil[i] = (on && dur > 0) ? millis() + dur * 1000UL : 0;
          setOutput(i, on);
          if (i == 0 && on && !out[0]) Serial.println("Pump blocked: water tank too low!");
        }
      }
    }
  }
  changed = true;
}

void connectMqtt() {
  if (mqtt.connected() || millis() - lastMqttTry < 3000) return;
  lastMqttTry = millis();
  String clientId = String("esp32-") + DEVICE_ID + "-" + String((uint32_t)ESP.getEfuseMac(), HEX);
  String willTopic = base + "/status";
  Serial.print("MQTT connecting... ");
  if (mqtt.connect(clientId.c_str(), nullptr, nullptr, willTopic.c_str(), 1, true, "{\"online\":false}")) {
    Serial.println("MQTT connected");
    String st = "{\"online\":true,\"type\":\"farm\",\"fw\":\"1.0\",\"ip\":\"" + WiFi.localIP().toString() + "\"}";
    mqtt.publish(willTopic.c_str(), st.c_str(), true);
    mqtt.subscribe((base + "/cmd").c_str(), 1);
    mqtt.subscribe((base + "/config").c_str(), 1);
    publishTelemetry();
  } else {
    Serial.printf("failed, rc=%d\n", mqtt.state());
  }
}

// ---------- Buttons (simple debounce) ----------
bool pressed(int pin, bool& last, unsigned long& t) {
  bool now = digitalRead(pin) == LOW;
  bool hit = now && !last && millis() - t > 200;
  if (now != last) t = millis();
  last = now;
  return hit;
}
bool bModeLast = false, bPumpLast = false;
unsigned long bModeT = 0, bPumpT = 0;

// ---------- LCD ----------
void drawLcd() {
  char line[21];
  lcd.setCursor(0, 0);
  snprintf(line, sizeof(line), "T:%4.1fC H:%3.0f%% L:%-4.0f", isnan(temp) ? 0 : temp, isnan(hum) ? 0 : hum, min(lux, 9999.0f));
  lcd.print(line);
  lcd.setCursor(0, 1);
  snprintf(line, sizeof(line), "Dat:%3.0f%%  Nuoc:%3.0f%% ", soil, water);
  lcd.print(line);
  lcd.setCursor(0, 2);
  snprintf(line, sizeof(line), "Bom:%-3s Quat:%-3s Den:%-3s", out[0] ? "ON" : "OFF", out[1] ? "ON" : "OFF", out[2] ? "ON" : "OFF");
  lcd.print(line);
  lcd.setCursor(0, 3);
  snprintf(line, sizeof(line), "%-6s %-13s", autoMode ? "AUTO" : "MANUAL",
           water < cfg.waterMin ? "!! HET NUOC" : (mqtt.connected() ? "MQTT OK" : "MQTT ..."));
  lcd.print(line);
}

void setup() {
  Serial.begin(115200);
  for (int i = 0; i < 3; i++) { pinMode(PINS[i], OUTPUT); digitalWrite(PINS[i], LOW); }
  pinMode(PIN_TRIG, OUTPUT);
  pinMode(PIN_ECHO, INPUT);
  pinMode(PIN_BTN_MODE, INPUT_PULLUP);
  pinMode(PIN_BTN_PUMP, INPUT_PULLUP);
  pinMode(PIN_BUZZER, OUTPUT);
  dht.setup(PIN_DHT, DHTesp::DHT22);

  lcd.init();
  lcd.backlight();
  lcd.print("Smart farm " DEVICE_ID);
  lcd.setCursor(0, 1);
  lcd.print("Ket noi Wi-Fi...");

  WiFi.begin(WIFI_SSID, WIFI_PASS, 6);
  while (WiFi.status() != WL_CONNECTED) { delay(250); Serial.print("."); }
  Serial.println("\nWi-Fi connected: " + WiFi.localIP().toString());

  mqtt.setServer(MQTT_HOST, MQTT_PORT);
  mqtt.setBufferSize(1024);
  mqtt.setCallback(onMessage);
  lcd.clear();
}

void loop() {
  if (WiFi.status() != WL_CONNECTED) WiFi.reconnect();
  connectMqtt();
  mqtt.loop();

  if (pressed(PIN_BTN_MODE, bModeLast, bModeT)) {
    autoMode = !autoMode;
    Serial.println(autoMode ? "Mode: AUTO" : "Mode: MANUAL");
    changed = true;
  }
  if (pressed(PIN_BTN_PUMP, bPumpLast, bPumpT)) {
    autoMode = false;            // local control = MANUAL
    holdUntil[0] = 0;
    setOutput(0, !out[0]);
    changed = true;
  }

  if (millis() - lastRead > 1000) {
    lastRead = millis();
    readSensors();
    autoControl();
  }

  // Alarm: tank too low -> short beep every 3 s
  if (water < cfg.waterMin && millis() - lastBeep > 3000) {
    lastBeep = millis();
    tone(PIN_BUZZER, 1800, 200);
  }

  if (mqtt.connected() && (changed || millis() - lastTelemetry > 5000)) publishTelemetry();
  if (millis() - lastLcd > 500) { lastLcd = millis(); drawLcd(); }
}
