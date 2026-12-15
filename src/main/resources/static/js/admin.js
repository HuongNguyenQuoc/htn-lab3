(async () => {
  const me = await App.requireLogin(true);
  const $ = id => document.getElementById(id);
  const esc = App.esc;
  let users = [];

  function ownerOptions(selected) {
    return `<option value="">— Chưa gán —</option>` + users.map(u =>
      `<option value="${u.id}" ${u.id === selected ? 'selected' : ''}>${esc(u.email)}</option>`).join('');
  }

  async function loadUsers() {
    users = await App.api('/api/admin/users');
    $('userRows').innerHTML = users.map(u => `
      <tr data-id="${u.id}">
        <td>${esc(u.email)}</td>
        <td>${esc(u.fullName)}</td>
        <td><span class="badge ${u.role}">${u.role}</span></td>
        <td><span class="badge ${u.active ? 'online' : 'offline'}">${u.active ? 'Hoạt động' : 'Đã khoá'}</span></td>
        <td class="row">
          <button class="small secondary" data-act="edit">Sửa</button>
          ${u.id === me.id ? '' : `<button class="small secondary" data-act="lock">${u.active ? 'Khoá' : 'Mở khoá'}</button>`}
          <button class="small secondary" data-act="pw">Đặt lại MK</button>
          ${u.id === me.id ? '' : `<button class="small danger" data-act="del">Xoá</button>`}
        </td>
      </tr>`).join('');
    document.querySelector('#deviceForm .owner-select').innerHTML = ownerOptions(null);
  }

  async function loadDevices() {
    const devices = await App.api('/api/devices');
    $('deviceRows').innerHTML = devices.map(d => `
      <tr data-uid="${esc(d.uid)}">
        <td><strong>${esc(d.uid)}</strong></td>
        <td>${d.type === 'farm' ? 'Nông trại' : 'Bảng LED'}</td>
        <td>${esc(d.name)}<br><span class="muted">${esc(d.location)}</span></td>
        <td><span class="badge ${d.online ? 'online' : 'offline'}">${d.online ? 'online' : 'offline'}</span></td>
        <td><select class="assign">${ownerOptions(d.ownerId)}</select></td>
        <td><button class="small danger" data-act="del-device">Xoá</button></td>
      </tr>`).join('');
  }

  async function loadLogs() {
    const logs = await App.api('/api/logs');
    $('logRows').innerHTML = logs.map(l => `
      <tr>
        <td>${App.fmtTime(l.createdAt)}</td>
        <td>${esc(l.actorEmail || '')}</td>
        <td>${esc(l.deviceUid || '')}</td>
        <td>${esc(l.action)}</td>
        <td>${esc(l.detail || '')}</td>
      </tr>`).join('');
  }

  $('userForm').onsubmit = App.safe(async e => {
    e.preventDefault();
    const f = e.target;
    await App.api('/api/admin/users', { method: 'POST', body: {
      email: f.email.value.trim(), password: f.password.value, fullName: f.fullName.value, role: f.role.value
    } });
    f.reset();
    App.toast('Đã tạo tài khoản');
    await Promise.all([loadUsers(), loadLogs()]);
    await loadDevices();
  });

  $('userRows').onclick = App.safe(async e => {
    const act = e.target.dataset.act;
    if (!act) return;
    const id = e.target.closest('tr').dataset.id;
    const u = users.find(x => x.id === id);
    if (act === 'edit') {
      const fullName = prompt('Họ tên:', u.fullName);
      if (fullName === null) return;
      const role = prompt('Vai trò (USER hoặc ADMIN):', u.role);
      if (role === null) return;
      await App.api(`/api/admin/users/${id}`, { method: 'PUT', body: { fullName, role: role.toUpperCase() } });
      App.toast('Đã cập nhật. Người dùng cần đăng nhập lại để vai trò mới có hiệu lực.');
    } else if (act === 'lock') {
      await App.api(`/api/admin/users/${id}/lock`, { method: 'PUT', body: { locked: u.active } });
      App.toast(u.active ? 'Đã khoá tài khoản' : 'Đã mở khoá');
    } else if (act === 'pw') {
      const password = prompt('Mật khẩu mới cho ' + u.email + ' (≥ 6 ký tự):');
      if (!password) return;
      await App.api(`/api/admin/users/${id}/password`, { method: 'PUT', body: { password } });
      App.toast('Đã đặt lại mật khẩu');
    } else if (act === 'del') {
      if (!confirm('Xoá vĩnh viễn tài khoản ' + u.email + '? Thiết bị của họ sẽ thành chưa gán.')) return;
      await App.api(`/api/admin/users/${id}`, { method: 'DELETE' });
      App.toast('Đã xoá tài khoản');
    }
    await loadUsers();
    await Promise.all([loadDevices(), loadLogs()]);
  });

  $('deviceForm').onsubmit = App.safe(async e => {
    e.preventDefault();
    const f = e.target;
    await App.api('/api/devices', { method: 'POST', body: {
      uid: f.uid.value.trim(), type: f.type.value, name: f.name.value, location: f.location.value,
      ownerId: f.ownerId.value || null
    } });
    f.reset();
    App.toast('Đã thêm thiết bị');
    await Promise.all([loadDevices(), loadLogs()]);
  });

  $('deviceRows').onchange = App.safe(async e => {
    if (!e.target.classList.contains('assign')) return;
    const uid = e.target.closest('tr').dataset.uid;
    await App.api(`/api/devices/${uid}/assign`, { method: 'PUT', body: { ownerId: e.target.value || null } });
    App.toast('Đã gán chủ sở hữu cho ' + uid);
    await loadLogs();
  });

  $('deviceRows').onclick = App.safe(async e => {
    if (e.target.dataset.act !== 'del-device') return;
    const uid = e.target.closest('tr').dataset.uid;
    if (!confirm('Xoá thiết bị ' + uid + ' và toàn bộ dữ liệu của nó?')) return;
    await App.api(`/api/devices/${uid}`, { method: 'DELETE' });
    App.toast('Đã xoá ' + uid);
    await Promise.all([loadDevices(), loadLogs()]);
  });

  $('reloadLogs').onclick = App.safe(loadLogs);

  await loadUsers();
  await Promise.all([loadDevices(), loadLogs()]);
})().catch(e => { if (e.message !== 'not logged in' && e.message !== 'forbidden') App.toast(e.message, true); });
