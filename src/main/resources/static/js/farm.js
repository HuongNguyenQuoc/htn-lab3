let farmDevices = [];
let currentUid = null;
let currentRange = '24h';
let stompClient = null;
let historyChart = null;
let currentSettings = null;

document.addEventListener('DOMContentLoaded', async () => {
  const me = await requireAuth('farm');
  if (!me) return;

  farmDevices = await apiFetch('/api/devices?type=farm');
  const select = document.getElementById('farmSelect');
  if (!farmDevices.length) {
    document.getElementById('emptyState').style.display = 'block';
    document.getElementById('farmSubtitle').textContent = 'Chưa có thiết bị nông trại';
    return;
  }

  document.getElementById('farmContent').style.display = 'block';
  select.innerHTML = farmDevices
    .map((d) => `<option value="${escapeHtml(d.uid)}">${escapeHtml(d.name)} (${escapeHtml(d.uid)})</option>`)
    .join('');

  select.addEventListener('change', () => selectFarm(select.value));
  bindActions();
  await selectFarm(farmDevices[0].uid);
});

async function selectFarm(uid) {
  currentUid = uid;
  if (stompClient) {
    await stompClient.deactivate();
    stompClient = null;
  }
  await Promise.all([loadLatest(), loadHistory(currentRange), loadSchedules(), loadAlerts()]);
  stompClient = await connectDeviceStomp(uid, handleRealtimeEvent);
}

function handleRealtimeEvent(evt) {
  if (evt.uid !== currentUid) return;
  if (evt.type === 'telemetry') {
    renderTelemetry(evt.data);
    setOnline(true);
  } else if (evt.type === 'status') {
    setOnline(!!evt.data?.online);
  } else if (evt.type === 'alert') {
    showToast('Cảnh báo mới: ' + evt.data?.message, 'error');
    loadAlerts();
  }
}

async function loadLatest() {
  const data = await apiFetch(`/api/farm/${currentUid}/latest`);
  document.getElementById('farmSubtitle').textContent = `${data.name} — ${data.location || 'Chưa đặt vị trí'}`;
  setOnline(data.online);
  currentSettings = data.settings;
  if (data.settings) {
    renderSettings(data.settings);
    renderMode(data.settings.mode);
  }
  if (data.telemetry) {
    renderTelemetry(data.telemetry);
  }
}

function setOnline(online) {
  const badge = document.getElementById('onlineBadge');
  badge.className = 'badge ' + (online ? 'badge-online' : 'badge-offline');
  badge.textContent = online ? '● Trực tuyến' : '● Ngoại tuyến';
}

function renderMode(mode) {
  const badge = document.getElementById('modeBadge');
  badge.textContent = mode;
  badge.className = 'badge ' + (mode === 'AUTO' ? 'badge-info' : 'badge-warn');
}

function renderTelemetry(t) {
  document.getElementById('valTemp').textContent = t.temp != null ? `${t.temp.toFixed(1)} °C` : '-- °C';
  document.getElementById('valHum').textContent = t.hum != null ? `${t.hum.toFixed(1)} %` : '-- %';
  document.getElementById('valLux').textContent = t.lux != null ? `${Math.round(t.lux)} lux` : '-- lux';
  document.getElementById('valSoil').textContent = t.soil != null ? `${t.soil.toFixed(0)} %` : '-- %';
  document.getElementById('valWater').textContent = t.water != null ? `${t.water.toFixed(0)} %` : '-- %';
  document.getElementById('subLastSeen').textContent = 'Cập nhật: ' + formatTime(t.ts);

  document.getElementById('barSoil').style.width = `${Math.max(0, Math.min(100, t.soil ?? 0))}%`;
  const waterPct = Math.max(0, Math.min(100, t.water ?? 0));
  const barWater = document.getElementById('barWater');
  barWater.style.width = `${waterPct}%`;
  const lowWater = currentSettings && t.water != null && t.water < currentSettings.waterMin;
  barWater.style.background = lowWater ? '#ef4444' : '#38bdf8';

  document.getElementById('statePump').textContent = 'Trạng thái: ' + (t.pump ? 'ĐANG BẬT' : 'Đang tắt');
  document.getElementById('stateFan').textContent = 'Trạng thái: ' + (t.fan ? 'ĐANG BẬT' : 'Đang tắt');
  document.getElementById('stateLamp').textContent = 'Trạng thái: ' + (t.lamp ? 'ĐANG BẬT' : 'Đang tắt');
  if (t.mode) renderMode(t.mode);
}

function renderSettings(s) {
  document.getElementById('inSoilMin').value = s.soilMin;
  document.getElementById('inSoilMax').value = s.soilMax;
  document.getElementById('inTempMax').value = s.tempMax;
  document.getElementById('inLightMin').value = s.lightMin;
  document.getElementById('inWaterMin').value = s.waterMin;
}

async function loadHistory(range) {
  currentRange = range;
  document.querySelectorAll('.range-btn').forEach((b) => {
    b.className = 'btn btn-sm range-btn ' + (b.dataset.range === range ? '' : 'btn-secondary');
  });
  const rows = await apiFetch(`/api/farm/${currentUid}/history?range=${range}`);
  const labels = rows.map((r) => new Date(r.ts).toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit' }));
  const ctx = document.getElementById('historyChart').getContext('2d');
  if (historyChart) historyChart.destroy();
  historyChart = new Chart(ctx, {
    type: 'line',
    data: {
      labels,
      datasets: [
        { label: 'Nhiệt độ (°C)', data: rows.map((r) => r.temp), borderColor: '#f59e0b', tension: 0.25 },
        { label: 'Độ ẩm đất (%)', data: rows.map((r) => r.soil), borderColor: '#10b981', tension: 0.25 },
        { label: 'Mực nước (%)', data: rows.map((r) => r.water), borderColor: '#38bdf8', tension: 0.25 }
      ]
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { labels: { color: '#e2e8f0' } } },
      scales: {
        x: { ticks: { color: '#94a3b8', maxTicksLimit: 10 }, grid: { color: '#1f2937' } },
        y: { ticks: { color: '#94a3b8' }, grid: { color: '#1f2937' } }
      }
    }
  });
}

async function loadSchedules() {
  const list = await apiFetch(`/api/farm/${currentUid}/schedules`);
  const tbody = document.getElementById('scheduleList');
  if (!list.length) {
    tbody.innerHTML = '<tr><td colspan="5" class="muted">Chưa có lịch hẹn nào</td></tr>';
    return;
  }
  tbody.innerHTML = list.map((s) => `
    <tr>
      <td>${escapeHtml(s.name)}</td>
      <td>${escapeHtml(s.runTime)} (${s.durationSec}s)</td>
      <td>${escapeHtml(s.target)} ${escapeHtml(s.action)}</td>
      <td>
        <button class="btn btn-sm ${s.enabled ? '' : 'btn-secondary'}" onclick="toggleSchedule(${s.id}, ${!s.enabled})">
          ${s.enabled ? 'Đang bật' : 'Tạm tắt'}
        </button>
      </td>
      <td><button class="btn btn-danger btn-sm" onclick="deleteSchedule(${s.id})">Xóa</button></td>
    </tr>
  `).join('');
}

async function loadAlerts() {
  const list = await apiFetch(`/api/farm/${currentUid}/alerts`);
  const tbody = document.getElementById('alertList');
  if (!list.length) {
    tbody.innerHTML = '<tr><td colspan="4" class="muted">Không có cảnh báo nào</td></tr>';
    return;
  }
  tbody.innerHTML = list.map((a) => {
    const cls = a.level === 'CRITICAL' ? 'badge-danger' : a.level === 'WARN' ? 'badge-warn' : 'badge-info';
    return `
      <tr>
        <td><span class="badge ${cls}">${escapeHtml(a.level)}</span></td>
        <td>${escapeHtml(a.message)}</td>
        <td>${formatTime(a.createdAt)}</td>
        <td>${a.acknowledged ? '<span class="muted">Đã xem</span>' : `<button class="btn btn-secondary btn-sm" onclick="ackAlert(${a.id})">Xác nhận</button>`}</td>
      </tr>
    `;
  }).join('');
}

function bindActions() {
  document.getElementById('btnModeAuto').addEventListener('click', () => changeMode('AUTO'));
  document.getElementById('btnModeManual').addEventListener('click', () => changeMode('MANUAL'));

  document.querySelectorAll('[data-relay]').forEach((btn) => {
    btn.addEventListener('click', async () => {
      try {
        const body = {
          target: btn.dataset.relay,
          state: btn.dataset.state === 'true',
          duration: btn.dataset.duration ? Number(btn.dataset.duration) : 0
        };
        await apiFetch(`/api/farm/${currentUid}/control`, { method: 'POST', body: JSON.stringify(body) });
        renderMode('MANUAL');
        showToast('Đã gửi lệnh điều khiển xuống thiết bị');
      } catch (e) {
        showToast(e.message, 'error');
      }
    });
  });

  document.getElementById('settingsForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      const body = {
        soilMin: Number(document.getElementById('inSoilMin').value),
        soilMax: Number(document.getElementById('inSoilMax').value),
        tempMax: Number(document.getElementById('inTempMax').value),
        lightMin: Number(document.getElementById('inLightMin').value),
        waterMin: Number(document.getElementById('inWaterMin').value)
      };
      currentSettings = await apiFetch(`/api/farm/${currentUid}/settings`, { method: 'PUT', body: JSON.stringify(body) });
      showToast('Đã lưu và đẩy ngưỡng mới qua MQTT');
    } catch (e) {
      showToast(e.message, 'error');
    }
  });

  document.querySelectorAll('.range-btn').forEach((b) => {
    b.addEventListener('click', () => loadHistory(b.dataset.range));
  });

  document.getElementById('scheduleForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      const body = {
        name: document.getElementById('schName').value.trim(),
        target: document.getElementById('schTarget').value,
        action: 'ON',
        runTime: document.getElementById('schTime').value,
        durationSec: Number(document.getElementById('schDuration').value),
        daysOfWeek: document.getElementById('schDays').value.trim(),
        enabled: true
      };
      await apiFetch(`/api/farm/${currentUid}/schedules`, { method: 'POST', body: JSON.stringify(body) });
      document.getElementById('schName').value = '';
      showToast('Đã thêm lịch hẹn');
      await loadSchedules();
    } catch (e) {
      showToast(e.message, 'error');
    }
  });
}

async function changeMode(mode) {
  try {
    currentSettings = await apiFetch(`/api/farm/${currentUid}/mode`, { method: 'PUT', body: JSON.stringify({ mode }) });
    renderMode(mode);
    showToast('Đã chuyển sang chế độ ' + mode);
  } catch (e) {
    showToast(e.message, 'error');
  }
}

window.toggleSchedule = async (id, enabled) => {
  await apiFetch(`/api/farm/${currentUid}/schedules/${id}`, { method: 'PUT', body: JSON.stringify({ enabled }) });
  await loadSchedules();
};

window.deleteSchedule = async (id) => {
  await apiFetch(`/api/farm/${currentUid}/schedules/${id}`, { method: 'DELETE' });
  showToast('Đã xóa lịch hẹn');
  await loadSchedules();
};

window.ackAlert = async (id) => {
  await apiFetch(`/api/farm/${currentUid}/alerts/${id}/ack`, { method: 'PUT' });
  await loadAlerts();
};
