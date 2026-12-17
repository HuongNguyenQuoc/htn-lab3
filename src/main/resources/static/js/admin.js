let allUsers = [];
let allDevices = [];

document.addEventListener('DOMContentLoaded', async () => {
  const me = await requireAuth('admin', true);
  if (!me) return;

  bindAdminForms();
  await reloadAll();
});

async function reloadAll() {
  const [users, devices, logs] = await Promise.all([
    apiFetch('/api/admin/users'),
    apiFetch('/api/devices'),
    apiFetch('/api/logs')
  ]);
  allUsers = users;
  allDevices = devices;
  renderOwnerDropdown();
  renderUsers(users);
  renderDevices(devices);
  renderLogs(logs);
}

function renderOwnerDropdown() {
  const sel = document.getElementById('dOwner');
  sel.innerHTML = '<option value="">-- Chưa gán --</option>' +
    allUsers.map((u) => `<option value="${u.id}">${escapeHtml(u.email)} (${u.role})</option>`).join('');
}

function renderUsers(users) {
  const tbody = document.getElementById('usersTable');
  tbody.innerHTML = users.map((u) => `
    <tr>
      <td>${escapeHtml(u.email)}</td>
      <td>${escapeHtml(u.fullName || '—')}</td>
      <td><span class="badge ${u.role === 'ADMIN' ? 'badge-warn' : 'badge-info'}">${u.role}</span></td>
      <td><span class="badge ${u.active ? 'badge-online' : 'badge-offline'}">${u.active ? 'Hoạt động' : 'Đang khóa'}</span></td>
      <td class="flex-gap">
        <button class="btn btn-secondary btn-sm" onclick="toggleBan('${u.id}', ${u.active})">${u.active ? 'Khóa' : 'Mở khóa'}</button>
        <button class="btn btn-secondary btn-sm" onclick="resetPass('${u.id}', '${escapeHtml(u.email)}')">Đổi MK</button>
        <button class="btn btn-danger btn-sm" onclick="removeUser('${u.id}', '${escapeHtml(u.email)}')">Xóa</button>
      </td>
    </tr>
  `).join('');
}

function renderDevices(devices) {
  const tbody = document.getElementById('devicesTable');
  const optionsHtml = (selectedId) =>
    '<option value="">-- Chưa gán --</option>' +
    allUsers.map((u) =>
      `<option value="${u.id}" ${u.id === selectedId ? 'selected' : ''}>${escapeHtml(u.email)}</option>`
    ).join('');

  tbody.innerHTML = devices.map((d) => `
    <tr>
      <td><code>${escapeHtml(d.uid)}</code></td>
      <td><span class="badge badge-info">${escapeHtml(d.type)}</span></td>
      <td><strong>${escapeHtml(d.name)}</strong><div class="muted">${escapeHtml(d.location || '—')}</div></td>
      <td><span class="badge ${d.online ? 'badge-online' : 'badge-offline'}">${d.online ? 'Online' : 'Offline'}</span></td>
      <td>
        <select onchange="assignDevice('${escapeHtml(d.uid)}', this.value)" style="min-width:180px;">
          ${optionsHtml(d.ownerId)}
        </select>
      </td>
      <td><button class="btn btn-danger btn-sm" onclick="removeDevice('${escapeHtml(d.uid)}')">Xóa</button></td>
    </tr>
  `).join('');
}

function renderLogs(logs) {
  const tbody = document.getElementById('logsTable');
  if (!logs.length) {
    tbody.innerHTML = '<tr><td colspan="5" class="muted">Chưa có nhật ký nào</td></tr>';
    return;
  }
  tbody.innerHTML = logs.map((l) => `
    <tr>
      <td>${formatTime(l.createdAt)}</td>
      <td>${escapeHtml(l.actorEmail || 'system')}</td>
      <td><code>${escapeHtml(l.deviceUid || '—')}</code></td>
      <td><span class="badge badge-info">${escapeHtml(l.action)}</span></td>
      <td>${escapeHtml(l.detail || '')}</td>
    </tr>
  `).join('');
}

function bindAdminForms() {
  document.getElementById('btnRefreshAll').addEventListener('click', reloadAll);

  document.getElementById('createUserForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      await apiFetch('/api/admin/users', {
        method: 'POST',
        body: JSON.stringify({
          email: document.getElementById('uEmail').value.trim(),
          password: document.getElementById('uPassword').value,
          fullName: document.getElementById('uFullName').value.trim(),
          role: document.getElementById('uRole').value
        })
      });
      ev.target.reset();
      showToast('Đã tạo tài khoản mới trên Supabase');
      await reloadAll();
    } catch (e) {
      showToast(e.message, 'error');
    }
  });

  document.getElementById('createDeviceForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    try {
      const ownerId = document.getElementById('dOwner').value || null;
      await apiFetch('/api/devices', {
        method: 'POST',
        body: JSON.stringify({
          uid: document.getElementById('dUid').value.trim(),
          type: document.getElementById('dType').value,
          name: document.getElementById('dName').value.trim(),
          location: document.getElementById('dLocation').value.trim(),
          ownerId
        })
      });
      ev.target.reset();
      showToast('Đã thêm thiết bị mới');
      await reloadAll();
    } catch (e) {
      showToast(e.message, 'error');
    }
  });
}

window.toggleBan = async (id, isCurrentlyActive) => {
  try {
    await apiFetch(`/api/admin/users/${id}/ban`, {
      method: 'PUT',
      body: JSON.stringify({ banned: isCurrentlyActive })
    });
    showToast(isCurrentlyActive ? 'Đã khóa tài khoản' : 'Đã mở khóa tài khoản');
    await reloadAll();
  } catch (e) {
    showToast(e.message, 'error');
  }
};

window.resetPass = async (id, email) => {
  const pw = window.prompt(`Nhập mật khẩu mới cho ${email} (tối thiểu 6 ký tự):`);
  if (!pw) return;
  try {
    await apiFetch(`/api/admin/users/${id}/reset-password`, {
      method: 'PUT',
      body: JSON.stringify({ password: pw })
    });
    showToast('Đã đặt lại mật khẩu thành công');
  } catch (e) {
    showToast(e.message, 'error');
  }
};

window.removeUser = async (id, email) => {
  if (!window.confirm(`Xóa vĩnh viễn tài khoản ${email}?`)) return;
  try {
    await apiFetch(`/api/admin/users/${id}`, { method: 'DELETE' });
    showToast('Đã xóa tài khoản');
    await reloadAll();
  } catch (e) {
    showToast(e.message, 'error');
  }
};

window.assignDevice = async (uid, ownerId) => {
  try {
    await apiFetch(`/api/devices/${uid}/assign`, {
      method: 'PUT',
      body: JSON.stringify({ ownerId: ownerId || null })
    });
    showToast(`Đã cập nhật chủ sở hữu cho ${uid}`);
    await reloadAll();
  } catch (e) {
    showToast(e.message, 'error');
  }
};

window.removeDevice = async (uid) => {
  if (!window.confirm(`Xóa thiết bị ${uid} và toàn bộ dữ liệu liên quan?`)) return;
  try {
    await apiFetch(`/api/devices/${uid}`, { method: 'DELETE' });
    showToast('Đã xóa thiết bị');
    await reloadAll();
  } catch (e) {
    showToast(e.message, 'error');
  }
};
