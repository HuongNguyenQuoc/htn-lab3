let supabaseClient = null;
let publicConfigCache = null;

async function getPublicConfig() {
  if (publicConfigCache) return publicConfigCache;
  const res = await fetch('/api/public-config');
  if (!res.ok) throw new Error('Không thể tải cấu hình hệ thống');
  publicConfigCache = await res.json();
  return publicConfigCache;
}

async function initSupabase() {
  if (supabaseClient) return supabaseClient;
  const cfg = await getPublicConfig();
  if (!cfg.supabaseUrl || !cfg.supabasePublishableKey) {
    throw new Error('Thiếu cấu hình Supabase trên server');
  }
  supabaseClient = window.supabase.createClient(cfg.supabaseUrl, cfg.supabasePublishableKey);
  return supabaseClient;
}

async function getAccessToken() {
  const sb = await initSupabase();
  const { data } = await sb.auth.getSession();
  return data?.session?.access_token || null;
}

async function apiFetch(url, options = {}) {
  const token = await getAccessToken();
  if (!token) {
    window.location.href = '/index.html';
    throw new Error('Phiên đăng nhập đã hết hạn');
  }
  const headers = Object.assign(
    { 'Authorization': 'Bearer ' + token },
    options.body ? { 'Content-Type': 'application/json' } : {},
    options.headers || {}
  );
  const res = await fetch(url, Object.assign({}, options, { headers }));
  if (res.status === 401) {
    window.location.href = '/index.html';
    throw new Error('Chưa đăng nhập hoặc token hết hạn');
  }
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    data = text;
  }
  if (!res.ok) {
    throw new Error(data?.message || ('Lỗi máy chủ (' + res.status + ')'));
  }
  return data;
}

async function requireAuth(activePage, adminOnly = false) {
  await initSupabase();
  const token = await getAccessToken();
  if (!token) {
    window.location.href = '/index.html';
    return null;
  }
  const me = await apiFetch('/api/me');
  if (adminOnly && me.role !== 'ADMIN') {
    showToast('Trang này chỉ dành cho Quản trị viên', 'error');
    window.location.href = me.farmCount > 0 ? '/farm.html' : '/led.html';
    return null;
  }
  renderNavbar(me, activePage);
  return me;
}

function renderNavbar(me, activePage) {
  const nav = document.getElementById('navbar');
  if (!nav) return;
  const isAdmin = me.role === 'ADMIN';
  nav.innerHTML = `
    <div class="brand">🌱 Lab3 IoT</div>
    <div class="nav-links">
      <a class="nav-link ${activePage === 'farm' ? 'active' : ''}" href="/farm.html">Nông trại</a>
      <a class="nav-link ${activePage === 'led' ? 'active' : ''}" href="/led.html">Bảng LED</a>
      ${isAdmin ? `<a class="nav-link ${activePage === 'admin' ? 'active' : ''}" href="/admin.html">Quản trị</a>` : ''}
    </div>
    <div class="nav-user">
      <span>${escapeHtml(me.email)} (${me.role})</span>
      <button class="btn btn-secondary btn-sm" id="btnLogout">Đăng xuất</button>
    </div>
  `;
  document.getElementById('btnLogout')?.addEventListener('click', async () => {
    const sb = await initSupabase();
    await sb.auth.signOut();
    window.location.href = '/index.html';
  });
}

async function connectDeviceStomp(uid, onMessage) {
  const token = await getAccessToken();
  if (!token || !window.StompJs) return null;
  const proto = window.location.protocol === 'https:' ? 'wss:' : 'ws:';
  const brokerURL = `${proto}//${window.location.host}/ws`;
  const client = new window.StompJs.Client({
    brokerURL,
    connectHeaders: { Authorization: 'Bearer ' + token },
    reconnectDelay: 4000,
    onConnect: () => {
      client.subscribe('/topic/device/' + uid, (msg) => {
        try {
          onMessage(JSON.parse(msg.body));
        } catch (e) {
          console.error('STOMP parse error', e);
        }
      });
    },
    onStompError: (frame) => {
      console.warn('STOMP error', frame.headers?.message);
    }
  });
  client.activate();
  return client;
}

function showToast(message, type = 'success') {
  const old = document.querySelector('.toast');
  if (old) old.remove();
  const el = document.createElement('div');
  el.className = 'toast ' + type;
  el.textContent = message;
  document.body.appendChild(el);
  setTimeout(() => el.remove(), 3500);
}

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function formatTime(iso) {
  if (!iso) return '—';
  const d = new Date(iso);
  return d.toLocaleString('vi-VN', { hour12: false });
}
