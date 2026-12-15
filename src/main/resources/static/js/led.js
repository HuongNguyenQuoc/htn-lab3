// ---------- LED matrix preview (8 rows x 32 cols) ----------
const Matrix = (() => {
  const COLS = 32, ROWS = 8;
  let canvas, ctx, items = [], idx = 0, state = null, timer = null;
  let power = true, brightness = 8;

  // Turn text into an array of columns, each column = 8 booleans.
  function textToColumns(text) {
    const off = document.createElement('canvas');
    const c = off.getContext('2d', { willReadFrequently: true });
    c.font = 'bold 9px monospace';
    const w = Math.max(1, Math.ceil(c.measureText(text).width));
    off.width = w; off.height = ROWS;
    c.font = 'bold 9px monospace';
    c.textBaseline = 'top';
    c.fillStyle = '#fff';
    c.fillText(text, 0, -1);
    const data = c.getImageData(0, 0, w, ROWS).data;
    const cols = [];
    for (let x = 0; x < w; x++) {
      const col = [];
      for (let y = 0; y < ROWS; y++) col.push(data[(y * w + x) * 4 + 3] > 110);
      cols.push(col);
    }
    return cols;
  }

  function draw(frame) {
    const cw = canvas.width / COLS, ch = canvas.height / ROWS;
    ctx.fillStyle = '#111';
    ctx.fillRect(0, 0, canvas.width, canvas.height);
    const alpha = 0.25 + 0.75 * (brightness / 15);
    for (let x = 0; x < COLS; x++) {
      for (let y = 0; y < ROWS; y++) {
        const lit = power && frame && frame[x] && frame[x][y];
        ctx.fillStyle = lit ? `rgba(255,60,40,${alpha})` : '#2a1a18';
        ctx.beginPath();
        ctx.arc(x * cw + cw / 2, y * ch + ch / 2, Math.min(cw, ch) * 0.38, 0, Math.PI * 2);
        ctx.fill();
      }
    }
  }

  function windowAt(cols, start) {
    const f = [];
    for (let x = 0; x < COLS; x++) f.push(cols[start + x] || null);
    return f;
  }

  function startItem() {
    if (!items.length) { draw(null); return; }
    const it = items[idx % items.length];
    const cols = textToColumns(it.text || ' ');
    state = { it, cols, step: 0 };
    tick();
  }

  function next(delay) {
    timer = setTimeout(() => { idx++; startItem(); }, delay);
  }

  function tick() {
    const { it, cols } = state;
    const speed = Math.max(15, it.speed || 55);
    const pause = it.pause ?? 1500;
    if (it.effect === 'PRINT') {
      const pad = Math.floor((COLS - cols.length) / 2);
      draw(windowAt(cols, -Math.max(0, pad)));
      return next(Math.max(1500, pause + 1500));
    }
    if (it.effect === 'BLINK') {
      const pad = Math.floor((COLS - cols.length) / 2);
      const on = state.step % 2 === 0;
      draw(on ? windowAt(cols, -Math.max(0, pad)) : null);
      state.step++;
      if (state.step >= 8) return next(pause);
      timer = setTimeout(tick, 400);
      return;
    }
    // Scroll: text enters from one side and leaves the other side.
    const total = cols.length + COLS;
    const s = state.step;
    const start = it.effect === 'SCROLL_RIGHT' ? cols.length - s : s - COLS;
    draw(windowAt(cols, start));
    state.step++;
    if (state.step > total) return next(pause);
    timer = setTimeout(tick, speed);
  }

  return {
    init(el) { canvas = el; ctx = el.getContext('2d'); draw(null); },
    play(newItems, opts) {
      clearTimeout(timer);
      items = newItems.filter(i => i.text && i.text.trim());
      idx = 0;
      power = opts.power; brightness = opts.brightness;
      startItem();
    },
    setLook(opts) { power = opts.power; brightness = opts.brightness; }
  };
})();

// Remove Vietnamese accents (same idea as server VietnameseTextUtil).
function toAscii(s) {
  return (s || '').replace(/đ/g, 'd').replace(/Đ/g, 'D')
    .normalize('NFD').replace(/[̀-ͯ]/g, '')
    .replace(/[^\x20-\x7E]/g, ' ').replace(/\s{2,}/g, ' ').trim();
}

(async () => {
  await App.requireLogin();
  const rt = App.realtime();
  const $ = id => document.getElementById(id);
  const EFFECTS = [['SCROLL_LEFT', 'Chạy sang trái'], ['SCROLL_RIGHT', 'Chạy sang phải'], ['PRINT', 'Đứng yên'], ['BLINK', 'Nhấp nháy']];
  let devices = await App.api('/api/devices?type=led');
  let uid = null, current = null, unsubscribe = null;
  Matrix.init($('matrix'));

  if (devices.length === 0) { $('noLed').classList.remove('hidden'); return; }

  function renderList() {
    $('ledList').innerHTML = devices.map(d => `
      <div class="led-item ${d.uid === uid ? 'selected' : ''}" data-uid="${App.esc(d.uid)}">
        <strong>${App.esc(d.name)}</strong><br>
        <span class="muted">${App.esc(d.uid)} · ${App.esc(d.location || '')}</span><br>
        <span class="badge ${d.online ? 'online' : 'offline'}">${d.online ? 'online' : 'offline'}</span>
      </div>`).join('');
  }
  $('ledList').onclick = e => {
    const el = e.target.closest('.led-item');
    if (el) App.safe(select)(el.dataset.uid);
  };

  function setOnline(online) {
    $('onlineBadge').textContent = online ? 'online' : 'offline';
    $('onlineBadge').className = 'badge ' + (online ? 'online' : 'offline');
    const d = devices.find(x => x.uid === uid);
    if (d) { d.online = online; renderList(); }
  }

  // ----- Playlist editor -----
  function rowHtml(it) {
    return `<div class="playlist-row">
      <div class="text-col"><label>Nội dung</label><input class="p-text" maxlength="120" value="${App.esc(it.text)}"></div>
      <div><label>Hiệu ứng</label><select class="p-effect">${EFFECTS.map(([v, t]) =>
        `<option value="${v}" ${v === it.effect ? 'selected' : ''}>${t}</option>`).join('')}</select></div>
      <div><label>Tốc độ (ms)</label><input class="p-speed" type="number" min="15" max="200" value="${it.speed}"></div>
      <div><label>Dừng (ms)</label><input class="p-pause" type="number" min="0" max="10000" value="${it.pause}"></div>
      <div><button class="small danger p-del" title="Xoá">✕</button></div>
    </div>`;
  }

  function readPlaylist() {
    return [...document.querySelectorAll('.playlist-row')].map(r => ({
      text: r.querySelector('.p-text').value,
      effect: r.querySelector('.p-effect').value,
      speed: Number(r.querySelector('.p-speed').value) || 55,
      pause: Number(r.querySelector('.p-pause').value) || 0
    }));
  }

  function look() {
    return { power: $('power').checked, brightness: Number($('brightness').value) };
  }

  function preview() {
    Matrix.play(readPlaylist().map(i => Object.assign({}, i, { text: toAscii(i.text) })), look());
  }

  function renderContent(c) {
    current = c;
    $('ledName').textContent = c.name;
    $('ledLocation').textContent = c.location || '';
    setOnline(c.online);
    $('playlist').innerHTML = c.playlist.map(rowHtml).join('');
    $('power').checked = c.power;
    $('brightness').value = c.brightness;
    $('brightVal').textContent = c.brightness;
    $('autoBrightness').checked = c.autoBrightness;
    $('schedEnabled').checked = c.scheduleEnabled;
    $('onTime').value = c.onTime || '07:00';
    $('offTime').value = c.offTime || '22:00';
    preview();
  }

  let previewTimer = null;
  $('playlist').addEventListener('input', () => { clearTimeout(previewTimer); previewTimer = setTimeout(preview, 500); });
  $('playlist').addEventListener('change', preview);
  $('playlist').onclick = e => {
    if (e.target.classList.contains('p-del')) {
      if (document.querySelectorAll('.playlist-row').length <= 1) return App.toast('Cần ít nhất 1 dòng', true);
      e.target.closest('.playlist-row').remove();
      preview();
    }
  };
  $('addRow').onclick = () => {
    if (document.querySelectorAll('.playlist-row').length >= 10) return App.toast('Tối đa 10 dòng', true);
    $('playlist').insertAdjacentHTML('beforeend', rowHtml({ text: '', effect: 'SCROLL_LEFT', speed: 55, pause: 1500 }));
  };
  $('brightness').oninput = () => { $('brightVal').textContent = $('brightness').value; Matrix.setLook(look()); };

  $('saveContent').onclick = App.safe(async () => {
    const c = await App.api(`/api/led/${uid}/content`, { method: 'PUT', body: {
      playlist: readPlaylist(), brightness: Number($('brightness').value),
      autoBrightness: $('autoBrightness').checked, power: $('power').checked
    } });
    renderContent(c);
    App.toast('Đã gửi nội dung phiên bản v' + c.version);
  });

  $('power').onchange = App.safe(async () => {
    const c = await App.api(`/api/led/${uid}/power`, { method: 'PUT', body: { power: $('power').checked } });
    current = c;
    Matrix.setLook(look());
    App.toast(c.power ? 'Đã bật bảng LED' : 'Đã tắt bảng LED');
  });

  $('saveSchedule').onclick = App.safe(async () => {
    const c = await App.api(`/api/led/${uid}/schedule`, { method: 'PUT', body: {
      enabled: $('schedEnabled').checked, onTime: $('onTime').value, offTime: $('offTime').value
    } });
    current = c;
    App.toast(c.scheduleEnabled ? `Bảng sẽ tự bật ${c.onTime} – tắt ${c.offTime}` : 'Đã tắt lịch hoạt động');
  });

  $('editInfoBtn').onclick = App.safe(async () => {
    const d = devices.find(x => x.uid === uid);
    const name = prompt('Tên bảng LED:', d.name);
    if (name === null) return;
    const loc = prompt('Vị trí:', d.location);
    if (loc === null) return;
    Object.assign(d, await App.api(`/api/devices/${uid}`, { method: 'PUT', body: { name, location: loc } }));
    $('ledName').textContent = d.name;
    $('ledLocation').textContent = d.location;
    renderList();
    App.toast('Đã cập nhật');
  });

  async function select(newUid) {
    uid = newUid;
    renderList();
    $('ledContent').classList.remove('hidden');
    $('deviceVersion').textContent = '';
    if (unsubscribe) unsubscribe();
    renderContent(await App.api(`/api/led/${uid}/content`));
    unsubscribe = rt.subscribe(uid, ev => {
      if (ev.type !== 'led-status' && ev.type !== 'status') return;
      setOnline(ev.data.online);
      const info = ev.data.info;
      if (info && info.version != null) {
        const ok = current && info.version === current.version;
        $('deviceVersion').textContent = `Bảng đang chạy v${info.version}` + (ok ? ' ✓' : ' (đang đồng bộ…)');
      }
    });
  }

  await select(devices[0].uid);
})().catch(e => { if (e.message !== 'not logged in' && e.message !== 'forbidden') App.toast(e.message, true); });
