// Virtual devices for testing the server without Wokwi.
//   cd tools && npm install && node sim-device.mjs
// Options (env vars): DEVICES=farm-01,led-01,led-02  MQTT_URL=...  TOPIC_PREFIX=...
// By default MQTT_URL and TOPIC_PREFIX are read from ../.env
import mqtt from 'mqtt';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const here = dirname(fileURLToPath(import.meta.url));
const envFile = join(here, '..', '.env');
const fileEnv = {};
if (existsSync(envFile)) {
  for (const line of readFileSync(envFile, 'utf8').split('\n')) {
    const m = line.match(/^\s*([A-Z_]+)\s*=\s*(.*)\s*$/);
    if (m) fileEnv[m[1]] = m[2];
  }
}
const MQTT_URL = (process.env.MQTT_URL || fileEnv.MQTT_URL || 'tcp://broker.hivemq.com:1883').replace(/^tcp:/, 'mqtt:');
const P = process.env.TOPIC_PREFIX || fileEnv.TOPIC_PREFIX || 'htnlab3-x7k2';
const DEVICES = (process.env.DEVICES || 'farm-01,led-01,led-02').split(',').map(s => s.trim()).filter(Boolean);

console.log(`Broker ${MQTT_URL}  prefix "${P}"  devices: ${DEVICES.join(', ')}`);

// ---------------- Farm ----------------
function startFarm(id) {
  const base = `${P}/farm/${id}`;
  const st = {
    temp: 29, hum: 65, lux: 800, soil: 45, water: 80,
    pump: false, fan: false, lamp: false, mode: 'AUTO',
    pumpOffAt: 0,
    cfg: { soilMin: 30, soilMax: 60, tempMax: 32, lightMin: 300, waterMin: 15 }
  };
  const client = mqtt.connect(MQTT_URL, {
    clientId: `sim-${id}-${Math.random().toString(16).slice(2, 8)}`,
    will: { topic: `${base}/status`, payload: JSON.stringify({ online: false }), retain: true, qos: 1 }
  });

  const publishTelemetry = () => {
    const { pumpOffAt, cfg, ...data } = st;
    client.publish(`${base}/telemetry`, JSON.stringify(data));
  };

  client.on('connect', () => {
    console.log(`[${id}] connected`);
    client.publish(`${base}/status`, JSON.stringify({ online: true, fw: 'sim-1.0', type: 'farm' }), { retain: true, qos: 1 });
    client.subscribe([`${base}/cmd`, `${base}/config`]);
  });

  client.on('message', (topic, buf) => {
    let msg;
    try { msg = JSON.parse(buf.toString()); } catch { return; }
    if (topic.endsWith('/config')) {
      Object.assign(st.cfg, msg);
      if (msg.mode) st.mode = msg.mode;
      console.log(`[${id}] config`, msg);
    } else {
      console.log(`[${id}] cmd`, msg);
      if (msg.mode) st.mode = msg.mode;
      if (msg.target && ['pump', 'fan', 'lamp'].includes(msg.target)) {
        if (!msg.scheduled) st.mode = 'MANUAL';
        let on = !!msg.state;
        if (msg.target === 'pump' && on && st.water < st.cfg.waterMin) {
          console.log(`[${id}] pump blocked: tank too low`);
          on = false;
        }
        st[msg.target] = on;
        if (msg.target === 'pump') st.pumpOffAt = on && msg.duration ? Date.now() + msg.duration * 1000 : 0;
      }
    }
    publishTelemetry();
  });

  setInterval(() => {
    // Physics (very simple)
    const t = Date.now() / 60000;
    st.temp = +(29 + 4 * Math.sin(t) + (st.fan ? -1.5 : 0) + (Math.random() - 0.5)).toFixed(1);
    st.hum = +(65 - 10 * Math.sin(t) + (Math.random() - 0.5) * 2).toFixed(1);
    st.lux = Math.max(0, Math.round(700 + 600 * Math.sin(t / 2) + (st.lamp ? 150 : 0)));
    st.soil = +Math.min(100, Math.max(0, st.soil + (st.pump ? 3 : -0.6))).toFixed(1);
    st.water = +Math.min(100, Math.max(0, st.water + (st.pump ? -1.5 : 0.3))).toFixed(1);
    if (st.pumpOffAt && Date.now() > st.pumpOffAt) { st.pump = false; st.pumpOffAt = 0; }

    // AUTO logic (same idea as the ESP32 firmware)
    const c = st.cfg;
    if (st.mode === 'AUTO') {
      if (st.soil < c.soilMin) st.pump = true;
      if (st.soil > c.soilMax) st.pump = false;
      st.fan = st.temp > c.tempMax;
      st.lamp = st.lux < c.lightMin;
    }
    if (st.water < c.waterMin) st.pump = false; // dry-run protection always on
    publishTelemetry();
  }, 5000);
}

// ---------------- LED ----------------
function startLed(id) {
  const base = `${P}/led/${id}`;
  let content = { version: 0, playlist: [], power: true, brightness: 8 };
  let item = 0;
  const client = mqtt.connect(MQTT_URL, {
    clientId: `sim-${id}-${Math.random().toString(16).slice(2, 8)}`,
    will: { topic: `${base}/status`, payload: JSON.stringify({ online: false }), retain: true, qos: 1 }
  });
  const status = () => client.publish(`${base}/status`, JSON.stringify({
    online: true, type: 'led', fw: 'sim-1.0', version: content.version, power: content.power,
    brightness: content.brightness, item, items: content.playlist.length
  }), { retain: true, qos: 1 });

  client.on('connect', () => {
    console.log(`[${id}] connected`);
    client.subscribe(`${base}/content`);
    status();
  });
  client.on('message', (_t, buf) => {
    try { content = JSON.parse(buf.toString()); } catch { return; }
    item = 0;
    console.log(`[${id}] content v${content.version} power=${content.power} brightness=${content.brightness}`);
    content.playlist.forEach((p, i) => console.log(`   ${i + 1}. [${p.effect}] ${p.text}`));
    status();
  });
  setInterval(() => {
    if (content.playlist.length) item = (item + 1) % content.playlist.length;
    status(); // heartbeat so the server keeps the board "online"
  }, 10000);
}

for (const id of DEVICES) {
  if (id.startsWith('farm')) startFarm(id);
  else if (id.startsWith('led')) startLed(id);
  else console.warn('Unknown device type for', id, '(name must start with farm or led)');
}
