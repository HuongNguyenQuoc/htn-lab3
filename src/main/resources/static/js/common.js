// Shared helpers: Supabase login, API calls, STOMP realtime, toast, header.
const App = (() => {
  let sb = null;
  let config = null;
  let me = null;

  async function init() {
    if (sb) return sb;
    const res = await fetch('/api/public-config');
    config = await res.json();
    sb = supabase.createClient(config.supabaseUrl, config.supabasePublishableKey, {
      auth: { persistSession: true, autoRefreshToken: true }
    });
    return sb;
  }

  async function token() {
    await init();
    const { data } = await sb.auth.getSession();
    return data.session ? data.session.access_token : null;
  }

  async function api(path, options = {}) {
    const t = await token();
    const headers = Object.assign({ 'Content-Type': 'application/json' }, options.headers || {});
    if (t) headers.Authorization = 'Bearer ' + t;
    const res = await fetch(path, Object.assign({}, options, {
      headers,
      body: options.body && typeof options.body !== 'string' ? JSON.stringify(options.body) : options.body
    }));
    if (res.status === 401) {
      await logout();
      throw new Error('Phiên đăng nhập đã hết hạn');
    }
    if (res.status === 204) return null;
    const text = await res.text();
    const data = text ? JSON.parse(text) : null;
    if (!res.ok) throw new Error((data && data.message) || ('Lỗi HTTP ' + res.status));
    return data;
  }

  async function login(email, password) {
    await init();
    const { error } = await sb.auth.signInWithPassword({ email, password });
    if (error) throw error;
    me = null;
    return loadMe();
  }

  async function logout() {
    await init();
    await sb.auth.signOut();
    location.href = '/index.html';
  }

  async function loadMe() {
    if (!me) me = await api('/api/me');
    return me;
  }

  // Call at top of each protected page. Redirects to login if needed.
  async function requireLogin(adminOnly = false) {
    const t = await token();
    if (!t) { location.href = '/index.html'; throw new Error('not logged in'); }
    const user = await loadMe();
    if (adminOnly && user.role !== 'ADMIN') { location.href = homeFor(user); throw new Error('forbidden'); }
    renderHeader(user);
    return user;
  }

  function homeFor(user) {
    if (user.role === 'ADMIN') return '/admin.html';
    if (user.farmCount > 0) return '/farm.html';
    return '/led.html';
  }

  function renderHeader(user) {
    const page = location.pathname.replace('/', '') || 'index.html';
    const links = [];
    if (user.role === 'ADMIN' || user.farmCount > 0) links.push(['farm.html', 'Nông trại']);
    if (user.role === 'ADMIN' || user.ledCount > 0) links.push(['led.html', 'Bảng LED']);
    if (user.role === 'ADMIN') links.push(['admin.html', 'Quản trị']);
    const header = document.createElement('header');
    header.className = 'topbar';
    header.innerHTML = `
      <span class="brand">HTN Lab3 IoT</span>
      <nav>${links.map(([href, text]) =>
        `<a href="/${href}" class="${page === href ? 'active' : ''}">${text}</a>`).join('')}</nav>
      <span class="user">
        <span>${esc(user.fullName || user.email)} <span class="badge ${user.role}">${user.role}</span></span>
        <button class="small" id="logoutBtn">Đăng xuất</button>
      </span>`;
    document.body.prepend(header);
    document.getElementById('logoutBtn').onclick = logout;
  }

  // STOMP realtime: returns { subscribe(uid, cb) -> unsubscribe fn }
  function realtime() {
    const client = new StompJs.Client({
      brokerURL: (location.protocol === 'https:' ? 'wss://' : 'ws://') + location.host + '/ws',
      reconnectDelay: 3000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000
    });
    const subs = new Map(); // uid -> {cb, sub}
    client.beforeConnect = async () => {
      client.connectHeaders = { Authorization: 'Bearer ' + (await token()) };
    };
    client.onConnect = () => {
      for (const [uid, entry] of subs) {
        entry.sub = client.subscribe('/topic/device/' + uid, m => entry.cb(JSON.parse(m.body)));
      }
    };
    client.onStompError = f => console.warn('STOMP error', f.headers.message);
    client.activate();
    return {
      subscribe(uid, cb) {
        const entry = { cb, sub: null };
        subs.set(uid, entry);
        if (client.connected) {
          entry.sub = client.subscribe('/topic/device/' + uid, m => cb(JSON.parse(m.body)));
        }
        return () => {
          if (entry.sub) entry.sub.unsubscribe();
          subs.delete(uid);
        };
      }
    };
  }

  function toast(message, isError = false) {
    let box = document.getElementById('toast');
    if (!box) { box = document.createElement('div'); box.id = 'toast'; document.body.appendChild(box); }
    const el = document.createElement('div');
    el.className = 'msg' + (isError ? ' err' : '');
    el.textContent = message;
    box.appendChild(el);
    setTimeout(() => el.remove(), 3500);
  }

  function esc(s) {
    return String(s ?? '').replace(/[&<>"']/g, c =>
      ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  }

  function fmtTime(iso) {
    if (!iso) return '—';
    return new Date(iso).toLocaleString('vi-VN');
  }

  // Wrap an async handler: show error as toast.
  function safe(fn) {
    return async (...args) => {
      try { await fn(...args); } catch (e) { toast(e.message, true); }
    };
  }

  return { init, api, login, logout, loadMe, requireLogin, homeFor, realtime, toast, esc, fmtTime, safe };
})();
