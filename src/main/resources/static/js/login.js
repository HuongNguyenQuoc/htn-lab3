async function redirectAfterLogin() {
  const me = await apiFetch('/api/me');
  if (me.role === 'ADMIN') {
    window.location.href = '/admin.html';
  } else if (me.farmCount > 0) {
    window.location.href = '/farm.html';
  } else {
    window.location.href = '/led.html';
  }
}

document.addEventListener('DOMContentLoaded', async () => {
  const mqttInfo = document.getElementById('mqttInfo');
  const errEl = document.getElementById('loginError');

  document.querySelectorAll('[data-fill]').forEach((btn) => {
    btn.addEventListener('click', () => {
      document.getElementById('email').value = btn.dataset.fill;
      document.getElementById('password').value = btn.dataset.pass;
    });
  });

  try {
    const cfg = await getPublicConfig();
    mqttInfo.innerHTML = `MQTT: <code>${escapeHtml(cfg.topicPrefix)}</code> — ${
      cfg.mqttConnected ? '<span style="color:#34d399">Đã kết nối</span>' : '<span style="color:#fbbf24">Đang kết nối lại</span>'
    }`;

    const sb = await initSupabase();
    const { data } = await sb.auth.getSession();
    if (data?.session?.access_token) {
      await redirectAfterLogin();
      return;
    }
  } catch (e) {
    mqttInfo.textContent = 'Không kết nối được cấu hình: ' + e.message;
  }

  document.getElementById('loginForm').addEventListener('submit', async (ev) => {
    ev.preventDefault();
    errEl.textContent = '';
    const btn = document.getElementById('btnLogin');
    btn.disabled = true;
    btn.textContent = 'Đang đăng nhập...';

    try {
      const sb = await initSupabase();
      const email = document.getElementById('email').value.trim();
      const password = document.getElementById('password').value;
      const { error } = await sb.auth.signInWithPassword({ email, password });
      if (error) {
        throw new Error('Sai email hoặc mật khẩu (hoặc tài khoản đã bị khóa)');
      }
      await redirectAfterLogin();
    } catch (e) {
      errEl.textContent = e.message;
    } finally {
      btn.disabled = false;
      btn.textContent = 'Đăng nhập';
    }
  });
});
