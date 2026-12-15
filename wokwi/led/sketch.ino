// =====================================================================
// Lab3 3.2 – LED advertising board (ESP32 + MAX7219 8x32 + Wokwi)
// Receives playlist from <TOPIC_PREFIX>/led/<DEVICE_ID>/content (retained),
// saves it in NVS (Preferences) so it still works after a reboot without network.
// To make a second board: copy this Wokwi project and change DEVICE_ID to "led-02".
// =====================================================================
#include <WiFi.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <Preferences.h>
#include <MD_Parola.h>
#include <MD_MAX72xx.h>
#include <SPI.h>

// ---------- Change these to match your server .env ----------
#define TOPIC_PREFIX "htnlab3-h0g5"
#define DEVICE_ID    "led-01"
const char* WIFI_SSID = "Wokwi-GUEST";
const char* WIFI_PASS = "";
const char* MQTT_HOST = "broker.hivemq.com";
const int   MQTT_PORT = 1883;

// ---------- Pins ----------
#define HARDWARE_TYPE MD_MAX72XX::FC16_HW
#define MAX_DEVICES 4
#define PIN_CS   5    // DIN = 23 (MOSI), CLK = 18 (SCK): ESP32 hardware SPI
#define PIN_LDR  34
#define PIN_BTN  4
#define PIN_STATUS_LED 2

MD_Parola P = MD_Parola(HARDWARE_TYPE, PIN_CS, MAX_DEVICES);
WiFiClient wifiClient;
PubSubClient mqtt(wifiClient);
Preferences prefs;

String base = String(TOPIC_PREFIX) + "/led/" + DEVICE_ID;

// ---------- Content ----------
#define MAX_ITEMS 10
struct Item { char text[124]; textEffect_t effect; uint16_t speed; uint16_t pause; };
Item items[MAX_ITEMS];
int itemCount = 0, current = 0;
int brightness = 8;
bool autoBrightness = false, power = true;
long version = 0;

unsigned long lastStatus = 0, lastMqttTry = 0, lastBright = 0, lastBlink = 0;
bool btnLast = false; unsigned long btnT = 0;

textEffect_t effectFromName(const char* e) {
  String s = e ? e : "";
  if (s == "SCROLL_RIGHT") return PA_SCROLL_RIGHT;
  if (s == "PRINT") return PA_PRINT;
  if (s == "BLINK") return PA_FADE;
  return PA_SCROLL_LEFT;
}

void showItem(int i) {
  if (itemCount == 0) return;
  current = i % itemCount;
  Item& it = items[current];
  textEffect_t out = it.effect == PA_PRINT ? PA_NO_EFFECT : it.effect;
  textPosition_t align = it.effect == PA_PRINT || it.effect == PA_FADE ? PA_CENTER : PA_LEFT;
  P.displayText(it.text, align, it.speed, it.pause, it.effect, out);
}

// Parse content JSON (from MQTT or NVS). Returns true if OK.
bool applyContent(const char* json, size_t len) {
  JsonDocument d;
  if (deserializeJson(d, json, len)) return false;
  JsonArray list = d["playlist"].as<JsonArray>();
  int n = 0;
  for (JsonObject o : list) {
    if (n >= MAX_ITEMS) break;
    strlcpy(items[n].text, o["text"] | "", sizeof(items[n].text));
    items[n].effect = effectFromName(o["effect"] | "SCROLL_LEFT");
    items[n].speed = o["speed"] | 55;
    items[n].pause = o["pause"] | 1500;
    n++;
  }
  itemCount = n;
  brightness = d["brightness"] | brightness;
  autoBrightness = d["autoBrightness"] | false;
  power = d["power"] | true;
  version = d["version"] | 0;

  P.displayClear();
  P.displayShutdown(!power);
  P.setIntensity(brightness);
  showItem(0);
  Serial.printf("Content v%ld: %d items, power=%d, brightness=%d\n", version, itemCount, power, brightness);
  return true;
}

void publishStatus() {
  JsonDocument d;
  d["online"] = true;
  d["type"] = "led";
  d["fw"] = "1.0";
  d["version"] = version;
  d["power"] = power;
  d["brightness"] = brightness;
  d["item"] = current;
  d["items"] = itemCount;
  d["ip"] = WiFi.localIP().toString();
  d["rssi"] = WiFi.RSSI();
  char buf[256];
  serializeJson(d, buf);
  mqtt.publish((base + "/status").c_str(), buf, true);
  lastStatus = millis();
}

void onMessage(char* topic, byte* payload, unsigned int len) {
  Serial.printf("MQTT <- %s (%u bytes)\n", topic, len);
  if (applyContent((const char*)payload, len)) {
    prefs.putString("content", String((const char*)payload).substring(0, len)); // save for next boot
    publishStatus();
  }
}

void connectMqtt() {
  if (mqtt.connected() || millis() - lastMqttTry < 3000) return;
  lastMqttTry = millis();
  String clientId = String("esp32-") + DEVICE_ID + "-" + String((uint32_t)ESP.getEfuseMac(), HEX);
  String willTopic = base + "/status";
  Serial.print("MQTT connecting... ");
  if (mqtt.connect(clientId.c_str(), nullptr, nullptr, willTopic.c_str(), 1, true, "{\"online\":false}")) {
    Serial.println("MQTT connected");
    mqtt.subscribe((base + "/content").c_str(), 1);
    publishStatus();
  } else {
    Serial.printf("failed, rc=%d\n", mqtt.state());
  }
}

void setup() {
  Serial.begin(115200);
  pinMode(PIN_BTN, INPUT_PULLUP);
  pinMode(PIN_STATUS_LED, OUTPUT);

  P.begin();
  P.setIntensity(brightness);
  P.displayText("Dang ket noi...", PA_CENTER, 50, 0, PA_SCROLL_LEFT, PA_SCROLL_LEFT);

  // Load last content from flash (works offline)
  prefs.begin("ledboard", false);
  String saved = prefs.getString("content", "");
  if (saved.length() > 0) applyContent(saved.c_str(), saved.length());

  WiFi.begin(WIFI_SSID, WIFI_PASS, 6);
  mqtt.setServer(MQTT_HOST, MQTT_PORT);
  mqtt.setBufferSize(4096);   // playlist JSON can be large
  mqtt.setCallback(onMessage);
}

void loop() {
  bool wifiOk = WiFi.status() == WL_CONNECTED;
  if (wifiOk) {
    connectMqtt();
    mqtt.loop();
  }

  // Status LED: ON = MQTT ok, blinking = Wi-Fi ok but no MQTT, OFF = no Wi-Fi
  if (mqtt.connected()) digitalWrite(PIN_STATUS_LED, HIGH);
  else if (wifiOk && millis() - lastBlink > 300) { lastBlink = millis(); digitalWrite(PIN_STATUS_LED, !digitalRead(PIN_STATUS_LED)); }
  else if (!wifiOk) digitalWrite(PIN_STATUS_LED, LOW);

  // Button: next item
  bool b = digitalRead(PIN_BTN) == LOW;
  if (b && !btnLast && millis() - btnT > 200) { showItem(current + 1); if (mqtt.connected()) publishStatus(); }
  if (b != btnLast) btnT = millis();
  btnLast = b;

  // Auto brightness from LDR (more light -> brighter display)
  if (autoBrightness && millis() - lastBright > 1000) {
    lastBright = millis();
    int a = analogRead(PIN_LDR);              // Wokwi LDR module: bright = low value
    int level = map(a, 4095, 0, 0, 15);
    P.setIntensity(constrain(level, 0, 15));
  }

  // Run the animation; when one item ends go to the next one
  if (power && P.displayAnimate() && itemCount > 0) showItem(current + 1);

  // Heartbeat so the server knows we are online
  if (mqtt.connected() && millis() - lastStatus > 10000) publishStatus();
}
