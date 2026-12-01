(() => {
  'use strict';

  // The token lives only in this variable: never in the URL, never in browser storage, never on the page.
  let accessToken = null;
  let lastId = null;

  const NIL_UUID = '00000000-0000-0000-0000-000000000000';
  const BASE = '/api/v1/rental-requests';
  const $ = (id) => document.getElementById(id);

  function correlationId() {
    if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
    return 'web-' + Date.now() + '-' + Math.random().toString(16).slice(2);
  }

  async function api(method, path, body) {
    const headers = { 'X-Correlation-Id': correlationId() };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (accessToken) headers['Authorization'] = 'Bearer ' + accessToken;
    const response = await fetch(path, {
      method,
      headers,
      body: body === undefined ? undefined : JSON.stringify(body)
    });
    const text = await response.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
    return { status: response.status, json };
  }

  function show(title, lines, ok) {
    const box = $('result');
    box.textContent = [title].concat(lines).join('\n');
    box.className = ok ? 'ok' : 'err';
  }

  // 400, 401 and 403 come with code, message and correlationId. No stack trace is ever shown.
  function errorLines(r) {
    const e = r.json || {};
    return [
      'code: ' + (e.code || '-'),
      'message: ' + (e.message || '-'),
      'correlationId: ' + (e.correlationId || '-')
    ];
  }

  function rentalLines(r) {
    const j = r.json || {};
    return [
      'status: ' + (j.status || '-'),
      'businessKey: ' + (j.businessKey || '-'),
      'id: ' + (j.id || '-')
    ];
  }

  function setSignedIn(name, role, expiresIn) {
    $('login-card').hidden = true;
    $('session-card').hidden = false;
    $('who-name').textContent = name;
    $('who-role').textContent = role;
    $('who-expires').textContent = Math.round(expiresIn / 60) + ' minutes';
  }

  function setSignedOut() {
    accessToken = null;
    $('session-card').hidden = true;
    $('login-card').hidden = false;
    $('password').value = '';
  }

  function newBusinessKey() {
    return 'RR-' + Math.floor(1000 + Math.random() * 9000);
  }

  $('business-key').value = newBusinessKey();

  $('login-form').addEventListener('submit', async (event) => {
    event.preventDefault();
    const username = $('username').value;
    const password = $('password').value;
    $('password').value = '';
    accessToken = null;

    const login = await api('POST', '/api/v1/auth/login', { username, password });
    if (login.status !== 200) {
      show('POST /api/v1/auth/login -> HTTP ' + login.status, errorLines(login), false);
      return;
    }
    accessToken = login.json.accessToken;
    const expiresIn = login.json.expiresIn;

    const me = await api('GET', '/api/me');
    if (me.status !== 200) {
      accessToken = null;
      show('GET /api/me -> HTTP ' + me.status, errorLines(me), false);
      return;
    }
    const role = (me.json.authorities || []).map((a) => a.replace(/^ROLE_/, '')).join(', ');
    setSignedIn(me.json.username, role, expiresIn);
    show('Signed in', ['GET /api/me -> HTTP 200', 'username: ' + me.json.username, 'role: ' + role], true);
  });

  $('logout').addEventListener('click', () => {
    setSignedOut();
    show('Logged out', ['The token is gone. The next API call will be 401.'], true);
  });

  $('create').addEventListener('click', async () => {
    const r = await api('POST', BASE, {
      businessKey: $('business-key').value,
      title: $('title').value
    });
    if (r.status === 201) {
      lastId = r.json.id;
      $('last-id').textContent = lastId;
      $('business-key').value = newBusinessKey();
      show('POST ' + BASE + ' -> HTTP 201', rentalLines(r), true);
    } else {
      show('POST ' + BASE + ' -> HTTP ' + r.status, errorLines(r), false);
    }
  });

  $('read').addEventListener('click', async () => {
    const path = BASE + '/' + (lastId || NIL_UUID);
    const r = await api('GET', path);
    if (r.status === 200) {
      show('GET ' + path + ' -> HTTP 200', rentalLines(r), true);
    } else {
      show('GET ' + path + ' -> HTTP ' + r.status, errorLines(r), false);
    }
  });

  $('approve').addEventListener('click', async () => {
    const path = BASE + '/' + (lastId || NIL_UUID) + '/approve';
    const r = await api('POST', path);
    if (r.status === 200) {
      show('POST ' + path + ' -> HTTP 200', rentalLines(r).concat(['approved: the row now has the new status']), true);
      return;
    }
    const lines = errorLines(r);
    if (r.status === 403 && lastId) {
      // prove the row did not change: read it again
      const check = await api('GET', BASE + '/' + lastId);
      if (check.status === 200) {
        lines.push('row did not change, status is still: ' + check.json.status);
      }
    }
    show('POST ' + path + ' -> HTTP ' + r.status, lines, false);
  });
})();
