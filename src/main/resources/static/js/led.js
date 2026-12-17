let ledDevices = [];
let currentLedUid = null;
let ledStomp = null;
let ledState = { playlist: [], brightness: 8, autoBrightness: false, power: true };

// Dot-matrix preview state (32x8 MAX7219 chain of 4 modules)
let previewTimer = null;
let previewIdx = 0;
let previewOffset = 0;
let previewBlinkTick = 0;
let previewCols = [];

document.addEventListener('DOMContentLoaded', async () => {
  const me = await requireAuth('led');
  if (!me) return;

  ledDevices = await apiFetch('/api/devices?type=led');
  if (!ledDevices.length) {
    document.getElementById('ledEmpty').style.display = 'block';
    document.getElementById('ledSubtitle').textContent = 'Chưa có bảng LED';
    return;
  }

  document.getElementById('ledContent').style.display = 'block';
  const select = document.getElementById('ledSelect');
  select.innerHTML = ledDevices
    .map((d) => `<option value="${escapeHtml(d.uid)}">${escapeHtml(d.name)} (${escapeHtml(d.uid)})</option>`)
    .join('');

  select.addEventListener('change', () => selectLed(select.value));
  bindLedActions();
  await selectLed(ledDevices[0].uid);
});

async function selectLed(uid) {
  currentLedUid = uid;
  if (ledStomp) {
    await ledStomp.deactivate();
    ledStomp = null;
  }
  await loadLedContent();
  ledStomp = await connectDeviceStomp(uid, (evt) => {
    if (evt.uid === currentLedUid && evt.type === 'led-status') {
      setLedOnline(!!evt.data?.online);
    }
  });
}

async function loadLedContent() {
  const data = await apiFetch(`/api/led/${currentLedUid}/content`);
  ledState = {
    playlist: data.playlist?.length ? data.playlist : [{ text: 'Xin chào!', effect: 'SCROLL_LEFT', speed: 55, pause: 1500 }],
    brightness: data.brightness ?? 8,
    autoBrightness: !!data.autoBrightness,
    power: !!data.power
  };

  document.getElementById('ledSubtitle').textContent = `${data.name} — ${data.location || 'Chưa đặt vị trí'}`;
  document.getElementById('ledVersionBadge').textContent = 'v' + data.version;
  document.getElementById('inDevName').value = data.name || '';
  document.getElementById('inDevLocation').value = data.location || '';
  document.getElementById('inBrightness').value = ledState.brightness;
  document.getElementById('brightnessVal').textContent = ledState.brightness;
  document.getElementById('inAutoBright').checked = ledState.autoBrightness;
  document.getElementById('inSchEnabled').checked = !!data.scheduleEnabled;
  document.getElementById('inOnTime').value = data.onTime || '07:00';
  document.getElementById('inOffTime').value = data.offTime || '22:00';

  setLedOnline(data.online);
  renderPlaylistEditor();
  restartMatrixPreview();
}

function setLedOnline(online) {
  const b = document.getElementById('ledOnlineBadge');
  b.className = 'badge ' + (online ? 'badge-online' : 'badge-offline');
  b.textContent = online ? '● Trực tuyến' : '● Ngoại tuyến';
}

function toAsciiLocal(str) {
  return String(str || '')
    .replace(/đ/g, 'd').replace(/Đ/g, 'D')
    .normalize('NFD').replace(/[\u0300-\u036f]/g, '')
    .replace(/[^\x20-\x7E]/g, ' ')
    .replace(/\s{2,}/g, ' ')
    .trim();
}

function renderPlaylistEditor() {
  const wrap = document.getElementById('playlistContainer');
  wrap.innerHTML = ledState.playlist.map((item, idx) => `
    <div class="playlist-item" data-idx="${idx}">
      <div class="field">
        <label>Nội dung #${idx + 1} (ASCII: <code>${escapeHtml(toAsciiLocal(item.text))}</code>)</label>
        <input type="text" class="pl-text" value="${escapeHtml(item.text)}" maxlength="120" />
      </div>
      <div class="form-row mt-12" style="margin-bottom:0;">
        <div class="field">
          <label>Hiệu ứng</label>
          <select class="pl-effect">
            <option value="SCROLL_LEFT" ${item.effect === 'SCROLL_LEFT' ? 'selected' : ''}>Chạy trái</option>
            <option value="SCROLL_RIGHT" ${item.effect === 'SCROLL_RIGHT' ? 'selected' : ''}>Chạy phải</option>
            <option value="PRINT" ${item.effect === 'PRINT' ? 'selected' : ''}>Đứng yên</option>
            <option value="BLINK" ${item.effect === 'BLINK' ? 'selected' : ''}>Nhấp nháy</option>
          </select>
        </div>
        <div class="field">
          <label>Tốc độ (ms)</label>
          <input type="number" class="pl-speed" min="15" max="200" value="${item.speed || 55}" />
        </div>
        <div class="field">
          <label>Dừng (ms)</label>
          <input type="number" class="pl-pause" min="0" max="10000" value="${item.pause ?? 1500}" />
        </div>
        <div style="display:flex;align-items:flex-end;">
          <button type="button" class="btn btn-danger btn-sm pl-del">Xóa</button>
        </div>
      </div>
    </div>
  `).join('');

  wrap.querySelectorAll('.playlist-item').forEach((node) => {
    const idx = Number(node.dataset.idx);
    node.querySelector('.pl-text').addEventListener('input', (e) => {
      ledState.playlist[idx].text = e.target.value;
      node.querySelector('code').textContent = toAsciiLocal(e.target.value);
      restartMatrixPreview();
    });
    node.querySelector('.pl-effect').addEventListener('change', (e) => {
      ledState.playlist[idx].effect = e.target.value;
      restartMatrixPreview();
    });
    node.querySelector('.pl-speed').addEventListener('change', (e) => {
      ledState.playlist[idx].speed = Number(e.target.value) || 55;
      restartMatrixPreview();
    });
    node.querySelector('.pl-pause').addEventListener('change', (e) => {
      ledState.playlist[idx].pause = Number(e.target.value) || 1500;
    });
    node.querySelector('.pl-del').addEventListener('click', () => {
      if (ledState.playlist.length <= 1) {
        showToast('Cần giữ ít nhất 1 dòng nội dung', 'error');
        return;
      }
      ledState.playlist.splice(idx, 1);
      renderPlaylistEditor();
      restartMatrixPreview();
    });
  });
}

function bindLedActions() {
  document.getElementById('btnAddItem').addEventListener('click', () => {
    if (ledState.playlist.length >= 10) {
      showToast('Tối đa 10 dòng nội dung', 'error');
      return;
    }
    ledState.playlist.push({ text: 'Thông báo mới', effect: 'SCROLL_LEFT', speed: 55, pause: 1500 });
    renderPlaylistEditor();
    restartMatrixPreview();
  });

  document.getElementById('inBrightness').addEventListener('input', (e) => {
    ledState.brightness = Number(e.target.value);
    document.getElementById('brightnessVal').textContent = ledState.brightness;
  });

  document.getElementById('inAutoBright').addEventListener('change', (e) => {
    ledState.autoBrightness = e.target.checked;
  });

  document.getElementById('btnSaveContent').addEventListener('click', async () => {
    try {
      const res = await apiFetch(`/api/led/${currentLedUid}/content`, {
        method: 'PUT',
        body: JSON.stringify({
          playlist: ledState.playlist,
          brightness: ledState.brightness,
          autoBrightness: ledState.autoBrightness,
          power: ledState.power
        })
      });
      document.getElementById('ledVersionBadge').textContent = 'v' + res.version;
      showToast('Đã lưu & đẩy nội dung xuống bảng LED (v' + res.version + ')');
    } catch (e) {
      showToast(e.message, 'error');
    }
  });

  document.getElementById('btnPowerOn').addEventListener('click', () => togglePower(true));
  document.getElementById('btnPowerOff').addEventListener('click', () => togglePower(false));

  document.getElementById('ledScheduleForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      await apiFetch(`/api/led/${currentLedUid}/schedule`, {
        method: 'PUT',
        body: JSON.stringify({
          enabled: document.getElementById('inSchEnabled').checked,
          onTime: document.getElementById('inOnTime').value,
          offTime: document.getElementById('inOffTime').value
        })
      });
      showToast('Đã lưu khung giờ hoạt động bảng LED');
    } catch (e) {
      showToast(e.message, 'error');
    }
  });

  document.getElementById('deviceInfoForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      const updated = await apiFetch(`/api/devices/${currentLedUid}`, {
        method: 'PUT',
        body: JSON.stringify({
          name: document.getElementById('inDevName').value.trim(),
          location: document.getElementById('inDevLocation').value.trim()
        })
      });
      document.getElementById('ledSubtitle').textContent = `${updated.name} — ${updated.location || 'Chưa đặt vị trí'}`;
      showToast('Đã cập nhật tên và vị trí thiết bị');
    } catch (e) {
      showToast(e.message, 'error');
    }
  });
}

async function togglePower(power) {
  try {
    const res = await apiFetch(`/api/led/${currentLedUid}/power`, {
      method: 'PUT',
      body: JSON.stringify({ power })
    });
    ledState.power = res.power;
    document.getElementById('ledVersionBadge').textContent = 'v' + res.version;
    showToast(power ? 'Đã BẬT bảng LED' : 'Đã TẮT bảng LED');
    drawMatrixFrame();
  } catch (e) {
    showToast(e.message, 'error');
  }
}

function rasterizeTextToColumns(text) {
  const clean = toAsciiLocal(text) || ' ';
  const off = document.createElement('canvas');
  const ctx = off.getContext('2d');
  ctx.font = 'bold 8px monospace';
  const w = Math.max(32, Math.ceil(ctx.measureText(clean).width) + 2);
  off.width = w;
  off.height = 8;
  ctx.fillStyle = '#000';
  ctx.fillRect(0, 0, w, 8);
  ctx.fillStyle = '#fff';
  ctx.font = 'bold 8px monospace';
  ctx.textBaseline = 'top';
  ctx.fillText(clean, 1, 0);

  const img = ctx.getImageData(0, 0, w, 8).data;
  const cols = [];
  for (let x = 0; x < w; x++) {
    let bits = 0;
    for (let y = 0; y < 8; y++) {
      if (img[(y * w + x) * 4] > 90) {
        bits |= (1 << y);
      }
    }
    cols.push(bits);
  }
  return cols;
}

function restartMatrixPreview() {
  if (previewTimer) clearInterval(previewTimer);
  previewIdx = 0;
  loadCurrentSlide();
  const speed = Math.max(25, Math.min(200, ledState.playlist[previewIdx]?.speed || 55));
  previewTimer = setInterval(stepMatrixPreview, speed);
}

function loadCurrentSlide() {
  const item = ledState.playlist[previewIdx] || { text: 'READY', effect: 'SCROLL_LEFT', speed: 55 };
  const ascii = toAsciiLocal(item.text) || 'READY';
  previewCols = rasterizeTextToColumns(ascii);
  previewOffset = item.effect === 'SCROLL_RIGHT' ? -previewCols.length : 32;
  previewBlinkTick = 0;
  document.getElementById('asciiPreviewLabel').textContent =
    `Đang hiển thị [${previewIdx + 1}/${ledState.playlist.length}] (${item.effect}): "${ascii}"`;
}

function stepMatrixPreview() {
  const item = ledState.playlist[previewIdx];
  if (!item) return;

  if (item.effect === 'SCROLL_LEFT') {
    previewOffset--;
    if (previewOffset < -previewCols.length - 4) {
      previewIdx = (previewIdx + 1) % ledState.playlist.length;
      loadCurrentSlide();
    }
  } else if (item.effect === 'SCROLL_RIGHT') {
    previewOffset++;
    if (previewOffset > 36) {
      previewIdx = (previewIdx + 1) % ledState.playlist.length;
      loadCurrentSlide();
    }
  } else {
    previewBlinkTick++;
    if (previewBlinkTick > 36) {
      previewIdx = (previewIdx + 1) % ledState.playlist.length;
      loadCurrentSlide();
    }
  }
  drawMatrixFrame();
}

function drawMatrixFrame() {
  const canvas = document.getElementById('ledCanvas');
  const ctx = canvas.getContext('2d');
  ctx.fillStyle = '#090b10';
  ctx.fillRect(0, 0, canvas.width, canvas.height);

  const item = ledState.playlist[previewIdx] || { effect: 'SCROLL_LEFT' };
  const blinkOff = item.effect === 'BLINK' && Math.floor(previewBlinkTick / 5) % 2 === 1;
  const alpha = 0.25 + (ledState.brightness / 15) * 0.75;

  const pitch = 20;
  const r = 7;

  for (let col = 0; col < 32; col++) {
    let srcCol;
    if (item.effect === 'PRINT' || item.effect === 'BLINK') {
      srcCol = col;
    } else {
      srcCol = col - previewOffset;
    }
    const bits = (srcCol >= 0 && srcCol < previewCols.length) ? previewCols[srcCol] : 0;

    for (let row = 0; row < 8; row++) {
      const lit = ledState.power && !blinkOff && ((bits & (1 << row)) !== 0);
      const cx = col * pitch + 10;
      const cy = row * pitch + 12;

      ctx.beginPath();
      ctx.arc(cx, cy, r, 0, Math.PI * 2);
      if (lit) {
        ctx.fillStyle = `rgba(255, 42, 42, ${alpha.toFixed(2)})`;
        ctx.shadowColor = '#ff2a2a';
        ctx.shadowBlur = 8;
      } else {
        ctx.fillStyle = '#1d191c';
        ctx.shadowBlur = 0;
      }
      ctx.fill();
    }
  }
  ctx.shadowBlur = 0;
}
