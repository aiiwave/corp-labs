(() => {
  'use strict';

  // The token lives only in this variable: never in the URL, never in browser storage, never on the page.
  // A page reload signs you out. That is on purpose (README, "Security").
  let accessToken = null;
  let me = null;

  const BASE = '/api/v1';
  const $ = (id) => document.getElementById(id);

  // ---------- helpers ----------

  /** Builds a DOM node. Text is always added as a text node, so user data can never become HTML. */
  function el(tag, attrs, ...children) {
    const node = document.createElement(tag);
    Object.entries(attrs || {}).forEach(([key, value]) => {
      if (value === null || value === undefined || value === false) return;
      if (key === 'class') node.className = value;
      else if (key.startsWith('on') && typeof value === 'function') node.addEventListener(key.slice(2), value);
      else node.setAttribute(key, value === true ? '' : value);
    });
    children.flat().forEach((child) => {
      if (child === null || child === undefined || child === false) return;
      node.append(child.nodeType ? child : document.createTextNode(String(child)));
    });
    return node;
  }

  function correlationId() {
    if (window.crypto && crypto.randomUUID) return crypto.randomUUID();
    return 'web-' + Date.now() + '-' + Math.random().toString(16).slice(2);
  }

  function when(iso) {
    return iso ? new Date(iso).toLocaleString() : '-';
  }

  function badge(kind, value) {
    return el('span', { class: 'badge ' + kind + '-' + value }, value);
  }

  let toastTimer = null;
  function toast(message, isError) {
    const box = $('toast');
    box.textContent = message;
    box.className = 'show' + (isError ? ' err' : '');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { box.className = ''; }, 4200);
  }

  async function api(method, path, body) {
    const headers = { 'X-Correlation-Id': correlationId() };
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (accessToken) headers['Authorization'] = 'Bearer ' + accessToken;
    let response;
    try {
      response = await fetch(path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
    } catch (e) {
      toast('Cannot reach the server', true);
      return { status: 0, json: null };
    }
    const text = await response.text();
    let json = null;
    try { json = text ? JSON.parse(text) : null; } catch (e) { json = null; }
    logCall(method, path, response.status, json, response.headers.get('X-Correlation-Id'));
    if (response.status === 401 && accessToken) {
      signOut();
      toast('Your session ended. Please sign in again.', true);
    }
    return { status: response.status, json };
  }

  // The 400, 401, 403, 404, 409 bodies all carry code, message and correlationId. Show them as they are.
  function logCall(method, path, status, json, headerId) {
    const ok = status >= 200 && status < 300;
    $('console-status').textContent = '· ' + status + ' ' + method + ' ' + path;
    $('console-status').className = ok ? 'ok' : 'err';
    const lines = [method + ' ' + path + '  ->  ' + status, 'X-Correlation-Id: ' + (headerId || '-')];
    if (json && json.code) {
      lines.push('code: ' + json.code, 'message: ' + json.message, 'correlationId: ' + json.correlationId);
    } else if (json && !Array.isArray(json) && !json.accessToken) {
      lines.push(JSON.stringify(json, null, 2));
    } else if (Array.isArray(json)) {
      lines.push('(' + json.length + ' items)');
    } else if (json && json.accessToken) {
      lines.push('accessToken: (hidden), expiresIn: ' + json.expiresIn);
    }
    $('result').textContent = lines.join('\n');
  }

  function problem(r) {
    const e = r.json || {};
    return e.message ? e.message : 'Something went wrong (' + r.status + ')';
  }

  // ---------- auth screen ----------

  function showTab(name) {
    document.querySelectorAll('.tab').forEach((t) => t.classList.toggle('active', t.dataset.tab === name));
    $('login-form').hidden = name !== 'login';
    $('register-form').hidden = name !== 'register';
  }

  function formError(id, message) {
    const box = $(id);
    box.textContent = message || '';
    box.hidden = !message;
  }

  async function doLogin(username, password) {
    const r = await api('POST', BASE + '/auth/login', { username, password });
    if (r.status !== 200) return problem(r);
    accessToken = r.json.accessToken;
    const profile = await api('GET', BASE + '/users/me');
    if (profile.status !== 200) {
      signOut();
      return problem(profile);
    }
    me = profile.json;
    enterApp();
    return null;
  }

  async function onLogin(event) {
    event.preventDefault();
    formError('login-error', '');
    const button = event.submitter;
    if (button) button.disabled = true;
    const error = await doLogin($('login-username').value.trim(), $('login-password').value);
    if (button) button.disabled = false;
    if (error) formError('login-error', error);
    else $('login-password').value = '';
  }

  async function onRegister(event) {
    event.preventDefault();
    formError('register-error', '');
    if ($('reg-password').value !== $('reg-password2').value) {
      formError('register-error', 'The two passwords are not the same');
      return;
    }
    const username = $('reg-username').value.trim();
    const password = $('reg-password').value;
    const button = event.submitter;
    if (button) button.disabled = true;
    const r = await api('POST', BASE + '/auth/register', {
      username,
      email: $('reg-email').value.trim(),
      password,
      fullName: $('reg-fullname').value.trim(),
      phone: $('reg-phone').value.trim() || null
    });
    if (r.status !== 201) {
      if (button) button.disabled = false;
      formError('register-error', problem(r));
      return;
    }
    const error = await doLogin(username, password);
    if (button) button.disabled = false;
    if (error) {
      showTab('login');
      $('login-username').value = username;
      toast('Account created. Please sign in.');
    } else {
      toast('Welcome, ' + me.fullName + '!');
    }
    $('register-form').reset();
  }

  function signOut() {
    accessToken = null;
    me = null;
    $('app-view').hidden = true;
    $('auth-view').hidden = false;
    $('content').replaceChildren();
    showTab('login');
  }

  // ---------- app shell ----------

  const TABS = {
    USER: [['new', 'New request'], ['mine', 'My requests'], ['profile', 'Profile']],
    MANAGER: [['all', 'Requests'], ['users', 'Users & access'], ['new', 'New request'], ['profile', 'Profile']],
    ADMIN: [['overview', 'Overview'], ['all', 'Requests'], ['users', 'Users'], ['profile', 'Profile']]
  };

  function enterApp() {
    $('auth-view').hidden = true;
    $('app-view').hidden = false;
    $('me-name').textContent = me.fullName;
    const roleBadge = $('me-role');
    roleBadge.textContent = me.role;
    roleBadge.className = 'badge r-' + me.role;
    const tabs = TABS[me.role] || TABS.USER;
    $('nav').replaceChildren(...tabs.map(([key, label]) =>
      el('button', { type: 'button', 'data-view': key, onclick: () => open(key) }, label)));
    open(tabs[0][0]);
  }

  function open(view) {
    document.querySelectorAll('#nav button').forEach((b) => b.classList.toggle('active', b.dataset.view === view));
    const screen = {
      new: viewCreate,
      mine: () => viewRequests(false),
      all: () => viewRequests(true),
      users: viewUsers,
      overview: viewOverview,
      profile: viewProfile
    }[view];
    $('content').replaceChildren();
    screen();
  }

  function mount(...nodes) {
    $('content').replaceChildren(...nodes);
  }

  // ---------- views ----------

  function viewCreate() {
    const staff = me.role !== 'USER';
    const title = el('input', { type: 'text', maxlength: 120, list: 'cars', required: true,
      placeholder: 'e.g. Toyota Camry, 3 days' });
    const key = el('input', { type: 'text', maxlength: 40, placeholder: 'leave empty: the server assigns RR-…' });
    const cars = el('datalist', { id: 'cars' },
      ['Toyota Camry, 3 days', 'Kia Rio, weekend', 'Hyundai Solaris, 1 week', 'Skoda Octavia, 5 days', 'Chevrolet Cobalt, 2 days']
        .map((v) => el('option', { value: v })));
    const done = el('div', { hidden: true });
    const submit = el('button', { type: 'submit', class: 'primary' }, 'Send request');
    const error = el('p', { class: 'form-error', hidden: true });

    const form = el('form', { onsubmit: async (event) => {
      event.preventDefault();
      error.hidden = true;
      done.hidden = true;
      submit.disabled = true;
      const body = { title: title.value.trim() };
      if (staff && key.value.trim()) body.businessKey = key.value.trim();
      const r = await api('POST', BASE + '/rental-requests', body);
      submit.disabled = false;
      if (r.status === 201) {
        done.replaceChildren(el('div', { class: 'success' },
          'Request ', el('b', {}, r.json.businessKey), ' sent. Status: ', badge('s', r.json.status), '.'));
        done.hidden = false;
        title.value = '';
        key.value = '';
      } else {
        error.textContent = problem(r);
        error.hidden = false;
      }
    } },
      el('label', {}, 'Car and period', title),
      staff ? el('label', {}, 'Business key (optional)', key) : null,
      error, done, el('div', {}, submit), cars);

    mount(el('section', { class: 'card' },
      el('div', { class: 'card-head' }, el('h2', {}, 'New rental request')),
      el('p', { class: 'hint' }, 'A manager will look at it. Its status starts as REQUESTED.'),
      form));
  }

  async function viewRequests(all) {
    const canApprove = me.role === 'MANAGER';
    const showCustomer = all;
    const search = el('input', { type: 'search', placeholder: 'Search key, car, customer' });
    const filter = el('select', {}, el('option', { value: '' }, 'All statuses'),
      ['REQUESTED', 'APPROVED', 'RENTED'].map((s) => el('option', { value: s }, s)));
    const body = el('div', { class: 'table-wrap' });
    let rows = [];

    function draw() {
      const q = search.value.trim().toLowerCase();
      const shown = rows.filter((r) =>
        (!filter.value || r.status === filter.value)
        && (!q || [r.businessKey, r.title, r.customer].some((v) => (v || '').toLowerCase().includes(q))));
      if (!shown.length) {
        body.replaceChildren(el('div', { class: 'empty' },
          rows.length ? 'Nothing matches the filter.' : 'No rental requests yet.'));
        return;
      }
      body.replaceChildren(el('table', {},
        el('thead', {}, el('tr', {},
          el('th', {}, 'Key'), el('th', {}, 'Car and period'),
          showCustomer ? el('th', {}, 'Customer') : null,
          el('th', {}, 'Status'), el('th', {}, 'Created'), canApprove ? el('th', {}) : null)),
        el('tbody', {}, shown.map((r) => el('tr', {},
          el('td', {}, el('b', {}, r.businessKey)),
          el('td', {}, r.title),
          showCustomer ? el('td', {}, r.customer || '-') : null,
          el('td', {}, badge('s', r.status)),
          el('td', {}, when(r.createdAt)),
          canApprove ? el('td', {}, el('div', { class: 'actions' },
            r.status === 'REQUESTED'
              ? el('button', { type: 'button', class: 'small ok', onclick: () => approve(r) }, 'Approve')
              : null)) : null)))));
    }

    async function load() {
      body.replaceChildren(el('div', { class: 'empty' }, 'Loading…'));
      const r = await api('GET', BASE + '/rental-requests');
      if (r.status !== 200) {
        body.replaceChildren(el('div', { class: 'empty' }, problem(r)));
        return;
      }
      rows = r.json;
      draw();
    }

    async function approve(row) {
      const r = await api('POST', BASE + '/rental-requests/' + row.id + '/approve');
      if (r.status === 200) toast(row.businessKey + ' approved');
      else toast(problem(r), true);
      load();
    }

    search.addEventListener('input', draw);
    filter.addEventListener('change', draw);
    mount(el('section', { class: 'card' },
      el('div', { class: 'card-head' },
        el('h2', {}, all ? 'Rental requests' : 'My rental requests'),
        el('div', { class: 'tools' }, search, filter,
          el('button', { type: 'button', class: 'ghost small', onclick: load }, 'Refresh'))),
      body));
    load();
  }

  async function viewUsers() {
    const editable = me.role === 'MANAGER';
    const body = el('div', { class: 'table-wrap' });
    const ROLES = ['USER', 'MANAGER'];

    async function changeRole(user, role, select) {
      const r = await api('PATCH', BASE + '/users/' + user.id + '/role', { role });
      if (r.status === 200) toast(user.username + ' is now ' + role + '. It applies at their next login.');
      else { toast(problem(r), true); select.value = user.role; }
    }

    async function changeStatus(user) {
      const next = user.status === 'ACTIVE' ? 'BLOCKED' : 'ACTIVE';
      const r = await api('PATCH', BASE + '/users/' + user.id + '/status', { status: next });
      if (r.status === 200) toast(user.username + ' is ' + next);
      else toast(problem(r), true);
      load();
    }

    async function load() {
      const r = await api('GET', BASE + '/users');
      if (r.status !== 200) {
        body.replaceChildren(el('div', { class: 'empty' }, problem(r)));
        return;
      }
      body.replaceChildren(el('table', {},
        el('thead', {}, el('tr', {},
          el('th', {}, 'Person'), el('th', {}, 'Email'), el('th', {}, 'Role'), el('th', {}, 'Account'),
          el('th', {}, 'Joined'), editable ? el('th', {}) : null)),
        el('tbody', {}, r.json.map((u) => {
          const locked = u.id === me.id || u.role === 'ADMIN';
          let roleCell = badge('r', u.role);
          if (editable && !locked) {
            const select = el('select', { 'aria-label': 'Role of ' + u.username },
              ROLES.map((role) => el('option', { value: role, selected: role === u.role }, role)));
            select.addEventListener('change', () => changeRole(u, select.value, select));
            roleCell = select;
          }
          return el('tr', {},
            el('td', {}, el('b', {}, u.fullName), el('small', {}, '@' + u.username)),
            el('td', {}, u.email),
            el('td', {}, roleCell),
            el('td', {}, badge('s', u.status)),
            el('td', {}, when(u.createdAt)),
            editable ? el('td', {}, el('div', { class: 'actions' }, locked ? null :
              el('button', { type: 'button', class: 'small ' + (u.status === 'ACTIVE' ? 'warn' : 'ok'),
                onclick: () => changeStatus(u) }, u.status === 'ACTIVE' ? 'Block' : 'Unblock'))) : null);
        }))));
    }

    mount(el('section', { class: 'card' },
      el('div', { class: 'card-head' },
        el('h2', {}, editable ? 'Users & access' : 'Users'),
        el('button', { type: 'button', class: 'ghost small', onclick: load }, 'Refresh')),
      editable ? el('p', { class: 'hint' },
        'New accounts start as USER. Make a person a MANAGER here. A role change is in the token at the next login. '
        + 'Your own account and ADMIN accounts are locked.') : null,
      body));
    load();
  }

  async function viewOverview() {
    const holder = el('div', { class: 'stats' });
    const bars = el('div', { class: 'bars' });
    mount(holder, el('section', { class: 'card' }, el('h2', {}, 'Requests by status'), bars));
    const [requests, users] = await Promise.all([api('GET', BASE + '/rental-requests'), api('GET', BASE + '/users')]);
    if (requests.status !== 200 || users.status !== 200) {
      holder.replaceChildren(el('div', { class: 'empty' }, 'Could not load the overview'));
      return;
    }
    const count = (list, key, value) => list.filter((x) => x[key] === value).length;
    const total = requests.json.length;
    const stat = (value, label) => el('div', { class: 'stat' }, el('b', {}, value), el('span', {}, label));
    holder.replaceChildren(
      stat(users.json.length, 'people registered'),
      stat(count(users.json, 'role', 'USER'), 'customers'),
      stat(users.json.length - count(users.json, 'role', 'USER'), 'staff and admins'),
      stat(count(users.json, 'status', 'BLOCKED'), 'blocked accounts'),
      stat(total, 'rental requests'));
    bars.replaceChildren(...['REQUESTED', 'APPROVED', 'RENTED'].map((s) => {
      const n = count(requests.json, 'status', s);
      const width = total ? Math.round((n / total) * 100) : 0;
      return el('div', { class: 'bar' }, badge('s', s),
        el('div', { class: 'track' }, el('i', { style: 'width:' + width + '%' })), el('b', {}, n));
    }));
  }

  function viewProfile() {
    const explain = {
      USER: 'You can file requests and follow your own. Ask a manager if you need staff access.',
      MANAGER: 'You approve requests and give or take away access.',
      ADMIN: 'You watch all requests and users. Read only.'
    };
    mount(el('section', { class: 'card' },
      el('div', { class: 'card-head' }, el('h2', {}, 'Your profile')),
      el('dl', { class: 'kv' },
        el('dt', {}, 'Name'), el('dd', {}, me.fullName),
        el('dt', {}, 'Username'), el('dd', {}, '@' + me.username),
        el('dt', {}, 'Email'), el('dd', {}, me.email),
        el('dt', {}, 'Phone'), el('dd', {}, me.phone || '-'),
        el('dt', {}, 'Role'), el('dd', {}, badge('r', me.role), ' ', explain[me.role] || ''),
        el('dt', {}, 'Account'), el('dd', {}, badge('s', me.status)),
        el('dt', {}, 'Member since'), el('dd', {}, when(me.createdAt)),
        el('dt', {}, 'Session'), el('dd', {}, 'The token lasts 15 minutes. After that you sign in again.'))));
  }

  // ---------- start ----------

  document.querySelectorAll('.tab').forEach((t) => t.addEventListener('click', () => showTab(t.dataset.tab)));
  document.querySelectorAll('[data-fill]').forEach((b) => b.addEventListener('click', () => {
    const [user, pass] = b.dataset.fill.split(':');
    showTab('login');
    $('login-username').value = user;
    $('login-password').value = pass;
  }));
  $('login-form').addEventListener('submit', onLogin);
  $('register-form').addEventListener('submit', onRegister);
  $('logout').addEventListener('click', () => { signOut(); toast('Signed out'); });
})();
