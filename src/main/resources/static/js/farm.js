(async () => {
  const user = await App.requireLogin();
  const rt = App.realtime();
  let uid = null;
  let unsubscribe = null;
  let range = '1h';
  let chart = null;
  let settings = null;
  const $ = id => document.getElementById(id);

  const farms = await App.api('/api/devices?type=farm');
  if (farms.length === 0) {
    $('noFarm').classList.remove('hidden');
    $('farmContent').classList.add('hidden');
    $('editInfoBtn').classList.add('hidden');
    return;
  }
  $('farmSelect').innerHTML = farms.map(f =>
    `<option value="${App.esc(f.uid)}">${App.esc(f.name)} (${App.esc(f.uid)})</option>`).join('');
  $('farmSelect').onchange = () => selectFarm($('farmSelect').value);

  // ---------- Rendering ----------
  function setOnline(online, lastSeen) {
    const b = $('onlineBadge');
    b.textContent = online ? 'online' : 'offline';
    b.className = 'badge ' + (online ? 'online' : 'offline');
    $('lastSeen').textContent = lastSeen ? 'Lần cuối: ' + App.fmtTime(lastSeen) : '';
  }

  function setStat(key, value, digits, bad) {
    const el = $('st-' + key);
    el.querySelector('.value span').textContent = value == null ? '—' : Number(value).toFixed(digits);
    el.classList.toggle('bad', !!bad);
  }

  function renderTelemetry(t) {
    if (!t) return;
    const s = settings || {};
    setStat('temp', t.temp, 1, t.temp != null && t.temp > s.tempMax);
    setStat('hum', t.hum, 0);
    setStat('lux', t.lux, 0);
    setStat('soil', t.soil, 0, t.soil != null && t.soil < s.soilMin);
    setStat('water', t.water, 0, t.water != null && t.water < s.waterMin);
    document.querySelectorAll('input[data-target]').forEach(inp => { inp.checked = !!t[inp.dataset.target]; });
    renderMode(t.mode);
  }

  function renderMode(mode) {
    document.querySelectorAll('#modeSeg button').forEach(b => b.classList.toggle('on', b.dataset.mode === mode));
    $('modeHint').textContent = mode === 'AUTO'
      ? 'AUTO: thiết bị tự bật/tắt theo ngưỡng. Bấm công tắc sẽ chuyển sang MANUAL.'
      : 'MANUAL: bạn điều khiển trực tiếp. Bơm vẫn bị khoá khi bồn cạn nước.';
  }

  function renderSettings(s) {
    settings = s;
    const f = $('settingsForm');
    for (const k of ['soilMin', 'soilMax', 'tempMax', 'lightMin', 'waterMin']) f[k].value = s[k];
    renderMode(s.mode);
  }

  function initChart() {
    chart = new Chart($('chart'), {
      type: 'line',
      data: { labels: [], datasets: [
        { label: 'Nhiệt độ (°C)', data: [], borderColor: '#c0392b', yAxisID: 'y', pointRadius: 0, tension: .3 },
        { label: 'Độ ẩm KK (%)', data: [], borderColor: '#2874a6', yAxisID: 'y', pointRadius: 0, tension: .3 },
        { label: 'Độ ẩm đất (%)', data: [], borderColor: '#7d5a2f', yAxisID: 'y', pointRadius: 0, tension: .3 },
        { label: 'Mực nước (%)', data: [], borderColor: '#17a589', yAxisID: 'y', pointRadius: 0, tension: .3 },
        { label: 'Ánh sáng (lux)', data: [], borderColor: '#d4ac0d', yAxisID: 'y2', pointRadius: 0, tension: .3 }
      ] },
      options: {
        responsive: true, maintainAspectRatio: false, animation: false,
        interaction: { mode: 'index', intersect: false },
        scales: {
          x: { ticks: { maxTicksLimit: 8 } },
          y: { position: 'left', title: { display: true, text: '°C / %' } },
          y2: { position: 'right', grid: { drawOnChartArea: false }, title: { display: true, text: 'lux' } }
        }
      }
    });
  }

  function label(ts) {
    const d = new Date(ts);
    return range === '7d'
      ? d.toLocaleString('vi-VN', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit' })
      : d.toLocaleTimeString('vi-VN', { hour: '2-digit', minute: '2-digit', second: range === '1h' ? '2-digit' : undefined });
  }

  function pushPoint(t) {
    chart.data.labels.push(label(t.ts));
    [t.temp, t.hum, t.soil, t.water, t.lux].forEach((v, i) => chart.data.datasets[i].data.push(v));
  }

  async function loadHistory() {
    let rows = await App.api(`/api/farm/${uid}/history?range=${range}`);
    // Keep the chart light: at most ~400 points.
    const step = Math.ceil(rows.length / 400) || 1;
    rows = rows.filter((_, i) => i % step === 0);
    chart.data.labels = [];
    chart.data.datasets.forEach(d => { d.data = []; });
    rows.forEach(pushPoint);
    chart.update();
  }

  async function loadSchedules() {
    const list = await App.api(`/api/farm/${uid}/schedules`);
    const names = { pump: 'Bơm', fan: 'Quạt', lamp: 'Đèn' };
    $('scheduleList').innerHTML = list.length === 0 ? '<li class="muted">Chưa có lịch</li>' : list.map(s => `
      <li>
        <div class="spacer"><strong>${App.esc(s.runTime)}</strong> – ${App.esc(s.name)}<br>
          <span class="muted">${names[s.target]} ${s.action === 'ON' ? 'BẬT' : 'TẮT'}${s.durationSec ? ' ' + s.durationSec + 's' : ''} · thứ ${App.esc(s.daysOfWeek)}</span></div>
        <label class="switch"><input type="checkbox" data-sid="${s.id}" ${s.enabled ? 'checked' : ''}><span class="slider"></span></label>
        <button class="small danger" data-del="${s.id}">Xoá</button>
      </li>`).join('');
  }

  function alertItem(a) {
    return `<li class="${a.acknowledged ? 'acked' : ''}" data-aid="${a.id}">
      <span class="badge ${a.level}">${a.level}</span>
      <div class="spacer">${App.esc(a.message)}<br><span class="muted">${App.fmtTime(a.createdAt)}</span></div>
      ${a.acknowledged ? '' : `<button class="small secondary" data-ack="${a.id}">Đã xem</button>`}
    </li>`;
  }

  async function loadAlerts() {
    const list = await App.api(`/api/farm/${uid}/alerts`);
    $('alertList').innerHTML = list.length === 0 ? '<li class="muted">Không có cảnh báo</li>' : list.map(alertItem).join('');
  }

  // ---------- Select device ----------
  async function selectFarm(newUid) {
    uid = newUid;
    if (unsubscribe) unsubscribe();
    const latest = await App.api(`/api/farm/${uid}/latest`);
    renderSettings(latest.settings);
    renderTelemetry(latest.telemetry);
    setOnline(latest.online, latest.lastSeen);
    $('location').textContent = latest.location || '';
    await Promise.all([loadHistory(), loadSchedules(), loadAlerts()]);

    unsubscribe = rt.subscribe(uid, ev => {
      if (ev.type === 'telemetry') {
        renderTelemetry(ev.data);
        setOnline(true, ev.data.ts);
        pushPoint(ev.data);
        chart.update();
      } else if (ev.type === 'status') {
        setOnline(ev.data.online, ev.data.lastSeen);
      } else if (ev.type === 'alert') {
        const list = $('alertList');
        if (list.querySelector('.muted')) list.innerHTML = '';
        list.insertAdjacentHTML('afterbegin', alertItem(ev.data));
        App.toast('Cảnh báo: ' + ev.data.message, ev.data.level === 'CRITICAL');
      }
    });
  }

  // ---------- Events ----------
  document.querySelectorAll('input[data-target]').forEach(inp => {
    inp.onchange = App.safe(async () => {
      const body = { target: inp.dataset.target, state: inp.checked };
      if (inp.dataset.target === 'pump' && inp.checked) body.duration = Number($('pumpDuration').value) || 0;
      try {
        await App.api(`/api/farm/${uid}/control`, { method: 'POST', body });
        renderMode('MANUAL');
        App.toast('Đã gửi lệnh ' + (inp.checked ? 'BẬT ' : 'TẮT ') + inp.dataset.target);
      } catch (e) { inp.checked = !inp.checked; throw e; }
    });
  });

  document.querySelectorAll('#modeSeg button').forEach(b => {
    b.onclick = App.safe(async () => {
      const s = await App.api(`/api/farm/${uid}/mode`, { method: 'PUT', body: { mode: b.dataset.mode } });
      renderSettings(s);
      App.toast('Đã chuyển sang ' + s.mode);
    });
  });

  document.querySelectorAll('#rangeSeg button').forEach(b => {
    b.onclick = App.safe(async () => {
      range = b.dataset.range;
      document.querySelectorAll('#rangeSeg button').forEach(x => x.classList.toggle('on', x === b));
      await loadHistory();
    });
  });

  $('settingsForm').onsubmit = App.safe(async e => {
    e.preventDefault();
    const f = e.target;
    const body = {};
    for (const k of ['soilMin', 'soilMax', 'tempMax', 'lightMin', 'waterMin']) body[k] = Number(f[k].value);
    renderSettings(await App.api(`/api/farm/${uid}/settings`, { method: 'PUT', body }));
    App.toast('Đã lưu ngưỡng và gửi xuống thiết bị');
  });

  $('scheduleForm').onsubmit = App.safe(async e => {
    e.preventDefault();
    const f = e.target;
    await App.api(`/api/farm/${uid}/schedules`, { method: 'POST', body: {
      name: f.name.value, target: f.target.value, action: f.action.value, runTime: f.runTime.value,
      durationSec: Number(f.durationSec.value) || 0, daysOfWeek: f.daysOfWeek.value, enabled: true
    } });
    f.name.value = '';
    await loadSchedules();
    App.toast('Đã thêm lịch');
  });

  $('scheduleList').onclick = App.safe(async e => {
    const del = e.target.dataset.del;
    if (del && confirm('Xoá lịch này?')) {
      await App.api(`/api/farm/${uid}/schedules/${del}`, { method: 'DELETE' });
      await loadSchedules();
    }
  });
  $('scheduleList').onchange = App.safe(async e => {
    const sid = e.target.dataset.sid;
    if (sid) await App.api(`/api/farm/${uid}/schedules/${sid}`, { method: 'PUT', body: { enabled: e.target.checked } });
  });

  $('alertList').onclick = App.safe(async e => {
    const id = e.target.dataset.ack;
    if (!id) return;
    const a = await App.api(`/api/farm/${uid}/alerts/${id}/ack`, { method: 'PUT' });
    e.target.closest('li').outerHTML = alertItem(a);
  });

  $('editInfoBtn').onclick = App.safe(async () => {
    const cur = farms.find(f => f.uid === uid);
    const name = prompt('Tên nông trại:', cur.name);
    if (name === null) return;
    const loc = prompt('Vị trí:', cur.location);
    if (loc === null) return;
    const d = await App.api(`/api/devices/${uid}`, { method: 'PUT', body: { name, location: loc } });
    Object.assign(cur, d);
    $('farmSelect').selectedOptions[0].textContent = `${d.name} (${d.uid})`;
    $('location').textContent = d.location;
    App.toast('Đã cập nhật');
  });

  initChart();
  await selectFarm(farms[0].uid);
})().catch(e => { if (e.message !== 'not logged in' && e.message !== 'forbidden') App.toast(e.message, true); });
