(() => {
  'use strict';

  const TOKEN_KEY = 'bns_admin_token';
  const NAME_KEY = 'bns_admin_name';

  const $ = (sel, root = document) => root.querySelector(sel);
  const $$ = (sel, root = document) => Array.from(root.querySelectorAll(sel));
  const view = $('#view');

  // every piece of user data goes through esc() before it is put into HTML
  const esc = (v) => String(v ?? '').replace(/[&<>"']/g, (c) => (
    { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const num = (n) => Number(n || 0).toLocaleString('en-US');
  const fmt = (s) => (s ? String(s).replace('T', ' ').slice(0, 16) : '-');
  const pretty = (k) => String(k || '').toLowerCase().replace(/_/g, ' ').replace(/^./, (c) => c.toUpperCase());

  const KIND = {
    OPEN: 'green', FULL: 'amber', IN_PROGRESS: 'blue', COMPLETED: 'gray',
    CANCELLED: 'red', EXPIRED: 'gray', ACTIVE: 'green', SUSPENDED: 'red',
    PENDING: 'amber', CONFIRMED: 'green', REJECTED: 'red',
    NEEDS_REVIEW: 'amber', SUPERSEDED: 'gray', APPROVED: 'green', RESOLVED: 'green', DISMISSED: 'gray',
  };
  const chip = (text, kind) => `<span class="chip ${kind || 'gray'}">${esc(text)}</span>`;
  const statusChip = (s) => chip(pretty(s), KIND[s]);
  const roleChip = (r) => chip(pretty(r), r === 'DRIVER' ? 'blue' : r === 'ADMIN' ? 'amber' : 'gray');

  // ---------------- api ----------------

  class ApiError extends Error {
    constructor(message, status) {
      super(message);
      this.status = status;
    }
  }

  async function api(path, { method = 'GET', body } = {}) {
    const token = sessionStorage.getItem(TOKEN_KEY);
    const headers = { 'Content-Type': 'application/json' };
    if (token) headers.Authorization = 'Bearer ' + token;

    let res;
    try {
      res = await fetch('/api' + path, {
        method,
        headers,
        body: body ? JSON.stringify(body) : undefined,
      });
    } catch (e) {
      throw new ApiError('Cannot reach the server', 0);
    }

    let data = null;
    try { data = await res.json(); } catch (e) { /* empty body */ }

    if (!res.ok) {
      const isAuthCall = path.startsWith('/auth/');
      const noMessage = !(data && data.error);
      if (!isAuthCall && (res.status === 401 || (res.status === 403 && noMessage))) {
        signOut('Your session has ended. Please sign in again.');
      }
      throw new ApiError((data && data.error) || 'Request failed (' + res.status + ')', res.status);
    }
    return data;
  }

  // ---------------- ui helpers ----------------

  let toastTimer;
  function toast(message, isError = false) {
    const el = $('#toast');
    el.textContent = message;
    el.className = 'toast' + (isError ? ' error' : '');
    el.hidden = false;
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => { el.hidden = true; }, 3500);
  }

  function modal({ title, html, confirmText, danger, onSubmit }) {
    const root = document.createElement('div');
    root.className = 'overlay';
    root.innerHTML = `
      <div class="modal" role="dialog" aria-modal="true">
        <h3>${esc(title)}</h3>
        <div>${html}</div>
        <div class="modal-error" hidden></div>
        <div class="modal-actions">
          <button class="btn ghost" type="button" data-act="cancel">Cancel</button>
          <button class="btn ${danger ? 'danger' : 'primary'}" type="button" data-act="ok">${esc(confirmText || 'Confirm')}</button>
        </div>
      </div>`;
    document.body.appendChild(root);

    const err = $('.modal-error', root);
    const close = () => { root.remove(); document.removeEventListener('keydown', onKey); };
    const onKey = (e) => { if (e.key === 'Escape') close(); };
    document.addEventListener('keydown', onKey);

    root.addEventListener('click', async (e) => {
      if (e.target === root || e.target.dataset.act === 'cancel') return close();
      if (e.target.dataset.act === 'ok') {
        const btn = e.target;
        btn.disabled = true;
        err.hidden = true;
        try {
          await onSubmit(root);
          close();
        } catch (ex) {
          err.textContent = ex.message;
          err.hidden = false;
          btn.disabled = false;
        }
      }
    });

    const first = $('input, textarea, select', root);
    if (first) first.focus();
  }

  // a confirmation that needs a written reason, sent to the server and written to the audit log
  function reasonModal({ title, text, confirmText, danger = true, path, optional = false, done }) {
    modal({
      title,
      confirmText,
      danger,
      html: `<p>${esc(text)}</p>
             <label for="m-reason">${optional ? 'Note (optional)' : 'Reason (required)'}</label>
             <textarea id="m-reason" rows="3" maxlength="300"></textarea>`,
      onSubmit: async (root) => {
        const reason = $('#m-reason', root).value.trim();
        if (!optional && reason.length < 5) {
          throw new Error('Please write a reason (at least 5 characters)');
        }
        const res = await api(path, { method: 'POST', body: { reason } });
        done(res);
      },
    });
  }

  const table = (heads, rows) => `
    <div class="card table-wrap"><table>
      <thead><tr>${heads.map((h) => `<th>${esc(h)}</th>`).join('')}</tr></thead>
      <tbody>${rows}</tbody>
    </table></div>`;

  const ratingText = (u) => {
    if (u.ratingAverage != null) return u.ratingAverage.toFixed(1) + ' (' + u.ratingCount + ')';
    return u.ratingCount ? u.ratingCount + ' rating' + (u.ratingCount === 1 ? '' : 's') : 'No ratings';
  };

  // ---------------- sign in / out ----------------

  function showLogin(message) {
    $('#app-shell').hidden = true;
    $('#login-screen').hidden = false;
    const err = $('#login-error');
    if (message) {
      err.textContent = message;
      err.hidden = false;
    } else {
      err.hidden = true;
    }
  }

  function showApp() {
    $('#login-screen').hidden = true;
    $('#app-shell').hidden = false;
    $('#admin-name').textContent = sessionStorage.getItem(NAME_KEY) || 'Admin';
    render();
  }

  function signOut(message) {
    sessionStorage.removeItem(TOKEN_KEY);
    sessionStorage.removeItem(NAME_KEY);
    showLogin(message);
  }

  $('#login-form').addEventListener('submit', async (e) => {
    e.preventDefault();
    const err = $('#login-error');
    const btn = $('#login-btn');
    err.hidden = true;
    btn.disabled = true;
    try {
      const data = await api('/auth/login', {
        method: 'POST',
        body: {
          universityEmail: $('#login-email').value.trim(),
          password: $('#login-password').value,
        },
      });
      if (data.role !== 'ADMIN') {
        throw new ApiError('This account is not an administrator', 403);
      }
      sessionStorage.setItem(TOKEN_KEY, data.token);
      sessionStorage.setItem(NAME_KEY, data.fullName || 'Admin');
      $('#login-password').value = '';
      showApp();
    } catch (ex) {
      err.textContent = ex.message;
      err.hidden = false;
    } finally {
      btn.disabled = false;
    }
  });

  $('#logout-btn').addEventListener('click', () => signOut());

  // ---------------- router ----------------

  async function render() {
    if (!sessionStorage.getItem(TOKEN_KEY)) return;
    const hash = location.hash.replace(/^#\/?/, '') || 'dashboard';
    const [page, arg] = hash.split('/');

    $$('.nav a').forEach((a) => a.classList.toggle('active', a.dataset.route === page));
    view.innerHTML = '<div class="loading">Loading...</div>';
    refreshBadges();

    try {
      if (page === 'dashboard') await dashboardView();
      else if (page === 'users' && arg) await userDetailView(arg);
      else if (page === 'users') await usersView();
      else if (page === 'trips') await tripsView();
      else if (page === 'universities') await universitiesView();
      else if (page === 'audit') await auditView();
      else if (page === 'documents') await documentsView(arg);
      else if (page === 'incidents') await incidentsView();
      else if (page === 'reports') await reportsView();
      else location.hash = '#/dashboard';
    } catch (e) {
      view.innerHTML = `<div class="banner error">${esc(e.message)}</div>`;
    }
  }
  window.addEventListener('hashchange', render);

  const guard = (fn) => () => fn().catch((e) => toast(e.message, true));

  // ---------------- side menu counters ----------------

  async function refreshBadges() {
    try {
      const b = await api('/admin/badges');
      const set = (sel, n) => { const el = $(sel); el.textContent = n; el.hidden = !n; };
      set('#badge-documents', b.documentsWaiting);
      set('#badge-incidents', b.incidentsOpen);
      return b;
    } catch (e) {
      return null;
    }
  }

  const pctText = (v) => (v == null ? '-' : v + '%');
  const stars = (n) => '\u2605'.repeat(n) + '\u2606'.repeat(5 - n);

  // ---------------- dashboard ----------------

  function bars(map) {
    const entries = Object.entries(map || {});
    if (!entries.length) return '<p class="muted">No data yet</p>';
    const max = Math.max(...entries.map(([, v]) => v), 1);
    return entries.map(([k, v]) => `
      <div class="bar-row">
        <span>${esc(pretty(k))}</span>
        <div class="bar"><i style="width:${Math.round((v * 100) / max)}%"></i></div>
        <span class="bar-val">${num(v)}</span>
      </div>`).join('');
  }

  async function dashboardView() {
    const s = await api('/admin/stats');
    const b = (await refreshBadges()) || { documentsWaiting: 0, documentsExpiring: 0, incidentsOpen: 0 };
    const card = (label, value, hint) => `
      <div class="card">
        <div class="stat-label">${esc(label)}</div>
        <div class="stat-value">${esc(value)}</div>
        ${hint ? `<div class="stat-hint">${esc(hint)}</div>` : ''}
      </div>`;

    view.innerHTML = `
      <div class="page-head"><h1>Dashboard</h1><p>Live overview of BNS Ride</p></div>
      <div class="attention">
        <a class="card ${b.documentsWaiting ? 'warn' : ''}" href="#/documents">
          <div class="stat-label">Licenses waiting for review</div>
          <div class="stat-value">${num(b.documentsWaiting)}</div>
          <div class="stat-hint">Drivers cannot offer trips until you decide</div></a>
        <a class="card ${b.incidentsOpen ? 'alert' : ''}" href="#/incidents">
          <div class="stat-label">Open incident reports</div>
          <div class="stat-value">${num(b.incidentsOpen)}</div>
          <div class="stat-hint">Complaints from riders and drivers</div></a>
        <a class="card ${b.documentsExpiring ? 'warn' : ''}" href="#/documents/expiring">
          <div class="stat-label">Documents expiring in 30 days</div>
          <div class="stat-value">${num(b.documentsExpiring)}</div>
          <div class="stat-hint">Drivers are reminded automatically</div></a>
      </div>
      <div class="grid">
        ${card('Users', num(s.users), num(s.newUsersWeek) + ' joined in the last 7 days')}
        ${card('Drivers', num(s.drivers))}
        ${card('Passengers', num(s.passengers))}
        ${card('Suspended', num(s.suspended), 'Accounts blocked from signing in')}
        ${card('Trips', num(s.trips))}
        ${card('Bookings', num(s.bookings))}
        ${card('Average rating', s.ratingAverage != null ? s.ratingAverage.toFixed(1) + ' / 5' : '-', num(s.ratings) + ' ratings given')}
        ${card('No-shows', num(s.noShows), 'Marked by drivers')}
        ${card('Universities', num(s.activeUniversities) + ' / ' + num(s.universities), 'Active / total')}
      </div>
      <div class="grid two">
        <div class="card"><h2>Trips by status</h2>${bars(s.tripsByStatus)}</div>
        <div class="card"><h2>Bookings by status</h2>${bars(s.bookingsByStatus)}</div>
      </div>`;
  }

  // ---------------- users ----------------

  function usersTable(data) {
    if (!data.items.length) return '<div class="card empty">No users match your filters</div>';
    const rows = data.items.map((u) => `
      <tr class="click" data-id="${esc(u.id)}">
        <td><div class="cell-main">${esc(u.fullName)}</div><div class="cell-sub">${esc(u.email)}</div></td>
        <td>${roleChip(u.role)}</td>
        <td>${esc(u.universityName || '-')}</td>
        <td>${statusChip(u.status)}</td>
        <td>${esc(ratingText(u))}</td>
        <td>${num(u.noShows)}</td>
        <td>${esc(fmt(u.createdAt).slice(0, 10))}</td>
      </tr>`).join('');
    const note = data.total > data.items.length
      ? `<p class="muted">Showing the latest ${data.items.length} of ${num(data.total)}. Narrow the search to see more.</p>`
      : '';
    return table(['User', 'Role', 'University', 'Status', 'Rating', 'No-shows', 'Joined'], rows) + note;
  }

  async function usersView() {
    const universities = await api('/admin/universities');
    view.innerHTML = `
      <div class="page-head"><h1>Users</h1><p>Search, review and manage accounts</p></div>
      <div class="toolbar">
        <input id="f-q" type="search" placeholder="Search by name, email or phone">
        <select id="f-role">
          <option value="">All roles</option>
          <option value="DRIVER">Drivers</option>
          <option value="PASSENGER">Passengers</option>
          <option value="ADMIN">Admins</option>
        </select>
        <select id="f-status">
          <option value="">Any status</option>
          <option value="ACTIVE">Active</option>
          <option value="SUSPENDED">Suspended</option>
        </select>
        <select id="f-uni">
          <option value="">All universities</option>
          ${universities.map((u) => `<option value="${esc(u.id)}">${esc(u.name)}</option>`).join('')}
        </select>
        <select id="f-sort">
          <option value="">Newest first</option>
          <option value="rating_low">Lowest rated first</option>
          <option value="no_shows">Most no-shows first</option>
        </select>
      </div>
      <div id="list"></div>`;

    const load = async () => {
      const p = new URLSearchParams();
      const q = $('#f-q').value.trim();
      if (q) p.set('q', q);
      if ($('#f-role').value) p.set('role', $('#f-role').value);
      if ($('#f-status').value) p.set('status', $('#f-status').value);
      if ($('#f-uni').value) p.set('universityId', $('#f-uni').value);
      if ($('#f-sort').value) p.set('sort', $('#f-sort').value);
      const data = await api('/admin/users' + (p.toString() ? '?' + p : ''));
      $('#list').innerHTML = usersTable(data);
    };

    let timer;
    $('#f-q').addEventListener('input', () => {
      clearTimeout(timer);
      timer = setTimeout(guard(load), 300);
    });
    ['#f-role', '#f-status', '#f-uni', '#f-sort'].forEach((sel) => $(sel).addEventListener('change', guard(load)));
    $('#list').addEventListener('click', (e) => {
      const tr = e.target.closest('tr[data-id]');
      if (tr) location.hash = '#/users/' + tr.dataset.id;
    });

    await load();
  }

  async function userDetailView(id) {
    const d = await api('/admin/users/' + encodeURIComponent(id));
    const u = d.user;
    const suspended = u.status === 'SUSPENDED';
    const isAdmin = u.role === 'ADMIN';

    const history = d.history.length
      ? table(['When', 'Admin', 'Action', 'Details'], d.history.map((h) => `
          <tr><td>${esc(fmt(h.createdAt))}</td><td>${esc(h.admin)}</td>
          <td>${chip(pretty(h.action), 'blue')}</td><td>${esc(h.details || '-')}</td></tr>`).join(''))
      : '<div class="card empty">No admin actions on this account</div>';

    const docsHtml = d.documents.length
      ? `<ul class="mini-list">${d.documents.map((x) => `
          <li><span><a href="#/documents">${esc(DOC_LABEL[x.type] || x.type)}</a> <span class="muted">${esc(x.number || '')}</span></span>
              <span>${statusChip(x.status)} <span class="muted">expires ${esc(x.expiryDate)}</span></span></li>`).join('')}</ul>`
      : '<p class="muted">No documents sent</p>';
    const incHtml = d.incidents.length
      ? `<ul class="mini-list">${d.incidents.map((x) => `
          <li><span>${esc(CATEGORY[x.category] || pretty(x.category))} <span class="muted">by ${esc(x.reporter)}</span></span>
              <span>${incStatusChip(x.status)} <span class="muted">${esc(fmt(x.createdAt).slice(0, 10))}</span></span></li>`).join('')}</ul>`
      : '<p class="muted">No reports about this user</p>';
    const ratingsHtml = d.recentRatings.length
      ? `<ul class="mini-list">${d.recentRatings.map((x) => `
          <li><span>${esc(stars(x.score))} <span class="muted">from ${esc(x.rater)}</span>${x.comment ? `<div class="quote">${esc(x.comment)}</div>` : ''}</span>
              <span class="muted">${esc(fmt(x.createdAt).slice(0, 10))}</span></li>`).join('')}</ul>`
      : '<p class="muted">No ratings yet</p>';

    view.innerHTML = `
      <a class="back" href="#/users">&larr; Users</a>
      <div class="head-line"><h1>${esc(u.fullName)}</h1>${roleChip(u.role)}${statusChip(u.status)}</div>
      <p class="muted">${esc(u.email)}</p>
      ${suspended ? `<div class="banner error">Suspended on ${esc(fmt(d.suspendedAt))}. Reason: ${esc(d.suspendedReason || '-')}</div>` : ''}

      <div class="card" style="margin-top:16px">
        <dl class="info">
          <div><dt>University</dt><dd>${esc(u.universityName || '-')}</dd></div>
          <div><dt>Phone</dt><dd>${esc(u.phone || 'Not added')}</dd></div>
          <div><dt>Email verified</dt><dd>${u.verified ? 'Yes' : 'No'}</dd></div>
          <div><dt>Joined</dt><dd>${esc(fmt(u.createdAt))}</dd></div>
          <div><dt>Rating</dt><dd>${esc(ratingText(u))}</dd></div>
          <div><dt>No-shows</dt><dd>${num(u.noShows)}</dd></div>
          <div><dt>Trips posted</dt><dd>${num(d.tripsPosted)} (${num(d.tripsCompleted)} completed)</dd></div>
          <div><dt>Bookings</dt><dd>${num(d.bookings)} (${num(d.bookingsConfirmed)} accepted)</dd></div>
        </dl>
        ${isAdmin ? '' : `<div class="btn-row">
          ${suspended
            ? '<button id="act-activate" class="btn success" type="button">Reactivate account</button>'
            : '<button id="act-suspend" class="btn danger" type="button">Suspend account</button>'}
        </div>`}
      </div>

      <div class="two-col" style="margin-top:18px">
        <div class="card"><h2>Documents</h2>${docsHtml}</div>
        <div class="card"><h2>Reports about this user ${d.incidentsAgainst ? chip(num(d.incidentsAgainst), 'red') : ''}</h2>${incHtml}
          <p class="muted" style="margin-top:10px">Reports this user filed: ${num(d.incidentsFiled)}</p></div>
      </div>
      <div class="card" style="margin-top:18px"><h2>Latest ratings received</h2>${ratingsHtml}</div>

      <h2 style="margin-top:26px">Admin history</h2>
      ${history}`;

    const suspend = $('#act-suspend');
    if (suspend) {
      suspend.addEventListener('click', () => reasonModal({
        title: 'Suspend this account?',
        text: 'The user is signed out immediately and cannot sign in again. Their upcoming trips and bookings are cancelled and the people involved are notified. The reason is shown to the user when they try to sign in.',
        confirmText: 'Suspend account',
        path: '/admin/users/' + encodeURIComponent(id) + '/suspend',
        done: (res) => {
          toast('Account suspended. ' + res.tripsCancelled + ' trip(s) and ' + res.bookingsCancelled + ' booking(s) cancelled');
          render();
        },
      }));
    }
    const activate = $('#act-activate');
    if (activate) {
      activate.addEventListener('click', () => reasonModal({
        title: 'Reactivate this account?',
        text: 'The user will be able to sign in again. Trips and bookings that were cancelled stay cancelled.',
        confirmText: 'Reactivate',
        danger: false,
        optional: true,
        path: '/admin/users/' + encodeURIComponent(id) + '/activate',
        done: () => { toast('Account reactivated'); render(); },
      }));
    }
  }

  // ---------------- trips ----------------

  async function tripsView() {
    view.innerHTML = `
      <div class="page-head"><h1>Trips</h1><p>Every trip on the platform</p></div>
      <div class="toolbar">
        <input id="f-q" type="search" placeholder="Search by place or driver name">
        <select id="f-status">
          <option value="">Any status</option>
          <option value="OPEN">Open</option>
          <option value="FULL">Full</option>
          <option value="IN_PROGRESS">In progress</option>
          <option value="COMPLETED">Completed</option>
          <option value="CANCELLED">Cancelled</option>
          <option value="EXPIRED">Expired</option>
        </select>
      </div>
      <div id="list"></div>`;

    const load = async () => {
      const p = new URLSearchParams();
      const q = $('#f-q').value.trim();
      if (q) p.set('q', q);
      if ($('#f-status').value) p.set('status', $('#f-status').value);
      const data = await api('/admin/trips' + (p.toString() ? '?' + p : ''));

      if (!data.items.length) {
        $('#list').innerHTML = '<div class="card empty">No trips match your filters</div>';
        return;
      }
      const rows = data.items.map((t) => {
        const cancellable = t.status === 'OPEN' || t.status === 'FULL';
        return `
          <tr>
            <td><div class="cell-main">${esc(t.fromLocation)} &rarr; ${esc(t.toLocation)}</div>
                <div class="cell-sub">${esc(t.universityName || '-')} &middot; ${t.direction === 'TO_UNIVERSITY' ? 'To university' : 'From university'}${t.femaleOnly ? ' &middot; Female only' : ''}</div></td>
            <td>${esc(fmt(t.departureTime))}</td>
            <td>${statusChip(t.status)}</td>
            <td>${t.availableSeats} / ${t.totalSeats}</td>
            <td><a href="#/users/${esc(t.driverId)}">${esc(t.driverName)}</a></td>
            <td>${num(t.activeBookings)}</td>
            <td class="actions">${cancellable
              ? `<button class="btn ghost small" type="button" data-cancel="${esc(t.id)}">Cancel trip</button>` : ''}</td>
          </tr>`;
      }).join('');
      const note = data.total > data.items.length
        ? `<p class="muted">Showing ${data.items.length} of ${num(data.total)}. Narrow the search to see more.</p>` : '';
      $('#list').innerHTML = table(['Trip', 'Departure', 'Status', 'Seats', 'Driver', 'Requests', ''], rows) + note;
    };

    let timer;
    $('#f-q').addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(guard(load), 300); });
    $('#f-status').addEventListener('change', guard(load));
    $('#list').addEventListener('click', (e) => {
      const btn = e.target.closest('[data-cancel]');
      if (!btn) return;
      reasonModal({
        title: 'Cancel this trip?',
        text: 'Pending and accepted requests are cancelled and the passengers are notified. The driver receives your reason.',
        confirmText: 'Cancel trip',
        path: '/admin/trips/' + encodeURIComponent(btn.dataset.cancel) + '/cancel',
        done: () => { toast('Trip cancelled'); guard(load)(); },
      });
    });

    await load();
  }

  // ---------------- universities ----------------

  function universityForm(u, after) {
    modal({
      title: u ? 'Edit university' : 'Add university',
      confirmText: u ? 'Save changes' : 'Add university',
      html: `
        <label for="u-name">Name</label>
        <input id="u-name" maxlength="100" value="${esc(u ? u.name : '')}">
        <label for="u-city">City</label>
        <input id="u-city" maxlength="60" value="${esc(u ? u.city : '')}">
        <label for="u-domain">Student email domains</label>
        <input id="u-domain" placeholder="student.example.edu" value="${esc(u && u.emailDomain ? u.emailDomain.split(',').join(', ') : '')}">
        <p class="hint">Separate several domains with commas. Leave it empty to keep registration closed ("coming soon" in the app). Public providers such as gmail.com are not accepted. A domain change only affects new registrations.</p>
        <label class="check"><input id="u-active" type="checkbox" ${!u || u.active ? 'checked' : ''}> Active (shown in the app)</label>`,
      onSubmit: async (root) => {
        const body = {
          name: $('#u-name', root).value.trim(),
          city: $('#u-city', root).value.trim(),
          emailDomain: $('#u-domain', root).value.trim(),
          active: $('#u-active', root).checked,
        };
        await api(u ? '/admin/universities/' + u.id : '/admin/universities', {
          method: u ? 'PUT' : 'POST',
          body,
        });
        toast(u ? 'University updated' : 'University added');
        after();
      },
    });
  }

  async function universitiesView() {
    const list = await api('/admin/universities');
    const byId = new Map(list.map((u) => [String(u.id), u]));

    const rows = list.map((u) => `
      <tr>
        <td><div class="cell-main">${esc(u.name)}</div><div class="cell-sub">${esc(u.city)}</div></td>
        <td>${u.emailDomain
          ? esc(u.emailDomain.split(',').join(', '))
          : chip('Registration closed', 'amber')}</td>
        <td>${u.active ? chip('Active', 'green') : chip('Inactive', 'gray')}</td>
        <td>${num(u.users)}</td>
        <td class="actions"><button class="btn ghost small" type="button" data-edit="${esc(u.id)}">Edit</button></td>
      </tr>`).join('');

    view.innerHTML = `
      <div class="page-head row">
        <div><h1>Universities</h1><p>Who can register, and with which email domains</p></div>
        <button id="add-uni" class="btn primary" type="button">Add university</button>
      </div>
      ${list.length ? table(['University', 'Email domains', 'Status', 'Users', ''], rows)
                    : '<div class="card empty">No universities yet</div>'}`;

    $('#add-uni').addEventListener('click', () => universityForm(null, render));
    view.addEventListener('click', function handler(e) {
      const btn = e.target.closest('[data-edit]');
      if (!btn) return;
      universityForm(byId.get(btn.dataset.edit), render);
    }, { once: false });
  }

    // ---------------- license checks ----------------

  const DOC_LABEL = { VEHICLE_LICENSE: 'Vehicle license', DRIVING_LICENSE: 'Driving license' };
  const FLAG_TEXT = { PLATE_SHARED_WITH_OTHER_ACCOUNT: 'This plate is already registered to another account',
                      PHOTO_DOES_NOT_MATCH_DATA: 'The date or number typed by the driver was not found in the photo (several failed attempts)',
                      NOT_A_DRIVING_LICENSE: 'The photo does not look like a driving license',
                      NO_VEHICLE_ID_FOUND: 'No vehicle identification number was found in the photo',
                      NAME_MISMATCH: 'The name on the license does not match the account name',
                      NAME_PARTIAL_MATCH: 'Only part of the name on the license matches the account name',
                      ANALYZER_UNAVAILABLE: 'Not read automatically (the reading service was down)',
                      CARD_NAME_NOT_ACCOUNT_NAME: 'The name on the license does not belong to the account name',
                      ACCOUNT_NAME_UNCLEAR: 'Could not tell if the license name belongs to the account name (check it yourself)',
                      NAME_ORDER_SWAPPED: 'Family name and given name were entered the wrong way round',
                      LAYOUT_NOT_RECOGNISED: 'The photo does not carry the printed layout of a Palestinian driving license',
                      NUMBER_NEAR_MATCH: 'The number is almost, but not exactly, what is printed in the photo',
                      REGISTRY_YEAR_DIFFERS: 'The Israeli vehicle registry lists a different year for this plate',
                      REGISTRY_EXPIRY_DIFFERS: 'The Israeli vehicle registry lists a different expiry date for this plate',
  };

  // the photo needs the admin token, so it is fetched and shown from a temporary local URL
  async function documentPhoto(id) {
    const token = sessionStorage.getItem(TOKEN_KEY);
    const res = await fetch('/api/admin/documents/' + encodeURIComponent(id) + '/image', {
      headers: { Authorization: 'Bearer ' + token },
    });
    if (!res.ok) {
      let msg = 'Could not load the photo';
      try { msg = (await res.json()).error || msg; } catch (e) { /* not json */ }
      throw new Error(msg);
    }
    return URL.createObjectURL(await res.blob());
  }

  function showDocument(d, after) {
    const canApprove = d.status === 'NEEDS_REVIEW';
    const canReject = d.status === 'NEEDS_REVIEW' || d.status === 'APPROVED';
    const flags = (d.flags ? d.flags.split(',') : [])
      .map((f) => `<li>${esc(FLAG_TEXT[f] || pretty(f))}</li>`).join('');

    const root = document.createElement('div');
    root.className = 'overlay';
    root.innerHTML = `
      <div class="modal wide" role="dialog" aria-modal="true">
        <h3>${esc(DOC_LABEL[d.type] || d.type)} &middot; ${esc(d.driverName)}</h3>
        <div class="doc-grid">
          <div class="doc-photo"><span class="muted">Loading photo...</span></div>
          <dl class="info single">
            <div><dt>Driver</dt><dd><a href="#/users/${esc(d.userId)}">${esc(d.driverName)}</a><br><span class="muted">${esc(d.email)}</span></dd></div>
            <div><dt>Status</dt><dd>${statusChip(d.status)}</dd></div>
            <div><dt>Expiry date</dt><dd>${esc(d.expiryDate)}</dd></div>
            ${d.documentNumber ? `<div><dt>License number</dt><dd>${esc(d.documentNumber)}</dd></div>` : ''}
            ${d.nameOnLicense ? `<div><dt>Name typed from the license (family / given)</dt><dd>${esc(d.nameOnLicense)}</dd></div>` : ''}
            ${d.plateNumber ? `<div><dt>Plate</dt><dd>${esc(d.plateNumber)}</dd></div>` : ''}
            ${d.vehicle ? `<div><dt>Vehicle</dt><dd>${esc(d.vehicle)}${d.vehicleSeats ? ' &middot; ' + esc(d.vehicleSeats) + ' seats' : ''}</dd></div>` : ''}
            <div><dt>Submitted</dt><dd>${esc(fmt(d.createdAt))}</dd></div>
            ${flags ? `<div><dt>Why it needs a look</dt><dd><ul class="flags">${flags}</ul></dd></div>` : ''}
            ${d.note ? `<div><dt>Decision note</dt><dd>${esc(d.note)}</dd></div>` : ''}
          </dl>
        </div>
        ${canReject ? `<label for="d-note">Reason (required to reject)</label>
          <textarea id="d-note" rows="2" maxlength="300"></textarea>` : ''}
        <div class="modal-error" hidden></div>
        <div class="modal-actions">
          <button class="btn ghost" type="button" data-act="close">Close</button>
          ${canReject ? '<button class="btn danger" type="button" data-act="reject">Reject</button>' : ''}
          ${canApprove ? '<button class="btn success" type="button" data-act="approve">Approve</button>' : ''}
        </div>
      </div>`;
    document.body.appendChild(root);

    let objectUrl = null;
    const box = $('.doc-photo', root);
    documentPhoto(d.id)
      .then((url) => {
        objectUrl = url;
        box.innerHTML = '<img alt="Document photo">';
        $('img', box).src = url;
      })
      .catch((e) => { box.innerHTML = `<span class="muted">${esc(e.message)}</span>`; });

    const onKey = (e) => { if (e.key === 'Escape') close(); };
    const close = () => {
      if (objectUrl) URL.revokeObjectURL(objectUrl);
      root.remove();
      document.removeEventListener('keydown', onKey);
    };
    document.addEventListener('keydown', onKey);

    root.addEventListener('click', async (e) => {
      const act = e.target.dataset.act;
      if (e.target === root || act === 'close') return close();
      if (act !== 'approve' && act !== 'reject') return;

      const note = canReject ? $('#d-note', root).value.trim() : '';
      const err = $('.modal-error', root);
      err.hidden = true;
      if (act === 'reject' && note.length < 5) {
        err.textContent = 'Please write a reason (at least 5 characters)';
        err.hidden = false;
        return;
      }
      e.target.disabled = true;
      try {
        await api('/admin/documents/' + encodeURIComponent(d.id) + '/' + act, {
          method: 'POST',
          body: { reason: note },
        });
        toast(act === 'approve' ? 'Document approved' : 'Document rejected');
        close();
        after();
      } catch (ex) {
        err.textContent = ex.message;
        err.hidden = false;
        e.target.disabled = false;
      }
    });
  }

  async function documentsView(arg) {
    view.innerHTML = `
      <div class="page-head"><h1>License checks</h1>
        <p>Every driver's first driving license and first vehicle license is reviewed here. Renewals of a document you already approved are accepted automatically when every check is clean</p></div>
      <div class="toolbar">
        <input id="f-q" type="search" placeholder="Search driver, email, license number, plate or car">
        <select id="f-status">
          <option value="NEEDS_REVIEW">Waiting for review</option>
          <option value="APPROVED">Approved</option>
          <option value="REJECTED">Rejected</option>
          <option value="EXPIRED">Expired</option>
          <option value="SUPERSEDED">Replaced by a newer one</option>
          <option value="ALL">All documents</option>
        </select>
        <select id="f-type">
          <option value="">All types</option>
          <option value="DRIVING_LICENSE">Driving licenses</option>
          <option value="VEHICLE_LICENSE">Vehicle licenses</option>
        </select>
        <select id="f-exp">
          <option value="">Any expiry date</option>
          <option value="7">Expiring in 7 days</option>
          <option value="14">Expiring in 14 days</option>
          <option value="30">Expiring in 30 days</option>
          <option value="60">Expiring in 60 days</option>
        </select>
        <span id="exp-note" class="toolbar-note" hidden>Approved documents only, soonest first</span>
      </div>
      <div id="list"></div>`;

    if (arg === 'expiring') $('#f-exp').value = '30';

    let items = [];
    const syncExp = () => {
      const on = !!$('#f-exp').value;
      $('#f-status').disabled = on;
      $('#exp-note').hidden = !on;
    };
    const load = async () => {
      syncExp();
      const p = new URLSearchParams();
      p.set('status', $('#f-status').value);
      const q = $('#f-q').value.trim();
      if (q) p.set('q', q);
      if ($('#f-type').value) p.set('type', $('#f-type').value);
      if ($('#f-exp').value) p.set('expiringDays', $('#f-exp').value);
      items = await api('/admin/documents?' + p);
      refreshBadges();

      if (!items.length) {
        $('#list').innerHTML = '<div class="card empty">'
          + ($('#f-status').value === 'NEEDS_REVIEW' && !$('#f-exp').value && !q
            ? 'Nothing to review right now' : 'No documents match your filters') + '</div>';
        return;
      }
      const left = (d) => {
        if (d.status !== 'APPROVED') return '-';
        if (d.daysLeft < 0) return chip('Expired', 'red');
        return chip(d.daysLeft + ' days', d.daysLeft <= 7 ? 'red' : d.daysLeft <= 30 ? 'amber' : 'green');
      };
      const rows = items.map((d) => `
        <tr class="click" data-id="${esc(d.id)}">
          <td><div class="cell-main">${esc(DOC_LABEL[d.type] || d.type)}</div>
              <div class="cell-sub">${esc(d.level || '-')}</div></td>
          <td><div class="cell-main">${esc(d.driverName)}</div><div class="cell-sub">${esc(d.email)}</div></td>
          <td>${esc(d.plateNumber || d.documentNumber || '-')}<div class="cell-sub">${esc(d.vehicle || '')}</div></td>
          <td>${esc(d.expiryDate)}</td>
          <td>${left(d)}</td>
          <td>${statusChip(d.status)}${d.flags ? ' ' + chip('Flags', 'amber') : ''}</td>
          <td>${esc(fmt(d.createdAt))}</td>
        </tr>`).join('');
      $('#list').innerHTML = table(['Document', 'Driver', 'Details', 'Expiry', 'Days left', 'Status', 'Submitted'], rows)
        + (items.length >= 300 ? '<p class="muted">Showing the first 300. Narrow the search to see more.</p>' : '');
    };

    let timer;
    $('#f-q').addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(guard(load), 300); });
    ['#f-status', '#f-type', '#f-exp'].forEach((sel) => $(sel).addEventListener('change', guard(load)));
    $('#list').addEventListener('click', (e) => {
      const tr = e.target.closest('tr[data-id]');
      if (!tr) return;
      const d = items.find((x) => String(x.id) === tr.dataset.id);
      if (d) showDocument(d, guard(load));
    });

    await load();
  }

  // ---------------- incident reports ----------------

  const CATEGORY = {
    UNSAFE_DRIVING: 'Unsafe driving', HARASSMENT: 'Harassment or rude behaviour', NO_SHOW: 'No-show',
    WRONG_VEHICLE: 'Wrong vehicle or plate', FAKE_INFO: 'Fake or wrong information', OTHER: 'Other',
    LATE: 'Late to pickup', CAR_DAMAGE: 'Car damaged or dirtied',
    DISRUPTIVE: 'Disruptive or unsafe in the car', EXTRA_PASSENGER: 'Brought an extra person',
  };
  const incStatusChip = (st) => (st === 'OPEN' ? chip('Open', 'amber')
    : st === 'RESOLVED' ? chip('Resolved', 'green') : chip('Dismissed', 'gray'));

  function showIncident(r, after) {
    const open = r.status === 'OPEN';
    const root = document.createElement('div');
    root.className = 'overlay';
    root.innerHTML = `
      <div class="modal wide" role="dialog" aria-modal="true">
        <h3>${esc(CATEGORY[r.category] || pretty(r.category))} &middot; ${incStatusChip(r.status)}</h3>
        <dl class="info">
          <div><dt>Reported person</dt><dd><a href="#/users/${esc(r.reportedId)}" data-close>${esc(r.reportedName)}</a>
            ${r.reportedSuspended ? chip('Suspended', 'red') : ''}<br><span class="muted">${esc(r.reportedEmail)} &middot; ${esc(pretty(r.reportedRole))}</span></dd></div>
          <div><dt>Reported by</dt><dd><a href="#/users/${esc(r.reporterId)}" data-close>${esc(r.reporterName)}</a><br><span class="muted">${esc(r.reporterEmail)}</span></dd></div>
          <div><dt>Trip</dt><dd>${esc(r.trip || '-')}<br><span class="muted">${esc(fmt(r.tripTime))}</span></dd></div>
          <div><dt>Reports about this person</dt><dd>${r.reportsAgainst > 1 ? chip(num(r.reportsAgainst) + ' reports', 'red') : num(r.reportsAgainst)}</dd></div>
          <div><dt>Submitted</dt><dd>${esc(fmt(r.createdAt))}</dd></div>
          ${r.resolvedAt ? `<div><dt>Closed</dt><dd>${esc(fmt(r.resolvedAt))} by ${esc(r.resolvedBy || '-')}</dd></div>` : ''}
        </dl>
        <label style="margin-top:16px">What the reporter wrote</label>
        <p class="pre">${esc(r.details || 'No description')}</p>
        ${r.note ? `<label style="margin-top:14px">Your note</label><p class="pre">${esc(r.note)}</p>` : ''}
        ${open ? `<label for="i-note" style="margin-top:14px">Your note (required, private)</label>
          <textarea id="i-note" rows="2" maxlength="300"></textarea>
          <p class="hint">The reporter is told that the report was reviewed. If action against the account is needed, open the person's page and suspend it there.</p>` : ''}
        <div class="modal-error" hidden></div>
        <div class="modal-actions">
          <button class="btn ghost" type="button" data-act="close">Close</button>
          ${open ? `<button class="btn ghost" type="button" data-act="dismiss">No violation</button>
                    <button class="btn success" type="button" data-act="resolve">Resolved</button>` : ''}
        </div>
      </div>`;
    document.body.appendChild(root);

    const onKey = (e) => { if (e.key === 'Escape') close(); };
    const close = () => { root.remove(); document.removeEventListener('keydown', onKey); };
    document.addEventListener('keydown', onKey);

    root.addEventListener('click', async (e) => {
      if (e.target.closest('[data-close]')) return close();
      const act = e.target.dataset.act;
      if (e.target === root || act === 'close') return close();
      if (act !== 'resolve' && act !== 'dismiss') return;

      const err = $('.modal-error', root);
      const note = $('#i-note', root).value.trim();
      err.hidden = true;
      if (note.length < 5) {
        err.textContent = 'Please write a note (at least 5 characters)';
        err.hidden = false;
        return;
      }
      e.target.disabled = true;
      try {
        await api('/admin/incidents/' + encodeURIComponent(r.id) + '/' + act, { method: 'POST', body: { reason: note } });
        toast(act === 'resolve' ? 'Report marked as resolved' : 'Report dismissed');
        close();
        after();
      } catch (ex) {
        err.textContent = ex.message;
        err.hidden = false;
        e.target.disabled = false;
      }
    });
  }

  async function incidentsView() {
    view.innerHTML = `
      <div class="page-head"><h1>Incident reports</h1>
        <p>Complaints that riders and drivers sent about each other. Repeat reports about the same person are marked</p></div>
      <div class="toolbar">
        <input id="f-q" type="search" placeholder="Search by name, email or text">
        <select id="f-status">
          <option value="OPEN">Open</option>
          <option value="RESOLVED">Resolved</option>
          <option value="DISMISSED">Dismissed</option>
          <option value="ALL">All reports</option>
        </select>
        <select id="f-cat">
          <option value="">All categories</option>
          ${Object.entries(CATEGORY).map(([k, v]) => `<option value="${esc(k)}">${esc(v)}</option>`).join('')}
        </select>
      </div>
      <div id="list"></div>`;

    let items = [];
    const load = async () => {
      const p = new URLSearchParams();
      p.set('status', $('#f-status').value);
      const q = $('#f-q').value.trim();
      if (q) p.set('q', q);
      if ($('#f-cat').value) p.set('category', $('#f-cat').value);
      items = await api('/admin/incidents?' + p);
      refreshBadges();

      if (!items.length) {
        $('#list').innerHTML = '<div class="card empty">'
          + ($('#f-status').value === 'OPEN' && !q && !$('#f-cat').value
            ? 'No open reports. Nice and quiet' : 'No reports match your filters') + '</div>';
        return;
      }
      const rows = items.map((r) => `
        <tr class="click" data-id="${esc(r.id)}">
          <td><div class="cell-main">${esc(r.reportedName)}</div>
              <div class="cell-sub">${esc(pretty(r.reportedRole))}${r.reportsAgainst > 1 ? ' ' + chip(r.reportsAgainst + ' reports', 'red') : ''}${r.reportedSuspended ? ' ' + chip('Suspended', 'red') : ''}</div></td>
          <td>${esc(r.reporterName)}</td>
          <td>${chip(CATEGORY[r.category] || pretty(r.category), 'blue')}
              <div class="cell-sub quote">${esc((r.details || '').slice(0, 90))}${(r.details || '').length > 90 ? '...' : ''}</div></td>
          <td>${esc(r.trip || '-')}</td>
          <td>${esc(fmt(r.createdAt))}</td>
          <td>${incStatusChip(r.status)}</td>
        </tr>`).join('');
      $('#list').innerHTML = table(['Reported person', 'Reported by', 'What happened', 'Trip', 'Submitted', 'Status'], rows);
    };

    let timer;
    $('#f-q').addEventListener('input', () => { clearTimeout(timer); timer = setTimeout(guard(load), 300); });
    ['#f-status', '#f-cat'].forEach((sel) => $(sel).addEventListener('change', guard(load)));
    $('#list').addEventListener('click', (e) => {
      const tr = e.target.closest('tr[data-id]');
      if (!tr) return;
      const r = items.find((x) => String(x.id) === tr.dataset.id);
      if (r) showIncident(r, guard(load));
    });

    await load();
  }

  // ---------------- reports (statistics) ----------------

  function chart(map) {
    const entries = Object.entries(map || {});
    if (!entries.length) return '<p class="muted">No data yet</p>';
    const max = Math.max(...entries.map(([, v]) => v), 1);
    const cols = entries.map(([k, v]) => `<div class="col${v ? '' : ' zero'}" style="height:${v ? Math.max(6, Math.round((v * 100) / max)) : 3}%" data-tip="${esc(k)}: ${num(v)}"></div>`).join('');
    return `<div class="chart">${cols}</div>
      <div class="chart-axis"><span>${esc(entries[0][0])}</span><span>${esc(entries[entries.length - 1][0])}</span></div>`;
  }

  const personLink = (id, name) => `<a href="#/users/${esc(id)}">${esc(name)}</a>`;

  async function reportsView() {
    const saved = Number(sessionStorage.getItem('bns_report_days')) || 30;
    view.innerHTML = `
      <div class="page-head row">
        <div><h1>Reports</h1><p>How the platform is doing, and who needs a look</p></div>
        <div class="toolbar" style="margin:0">
          <select id="f-days">
            <option value="7">Last 7 days</option>
            <option value="30">Last 30 days</option>
            <option value="90">Last 90 days</option>
            <option value="365">Last 12 months</option>
          </select>
          <button id="print-btn" class="btn ghost" type="button">Print / save as PDF</button>
        </div>
      </div>
      <div id="report"></div>`;
    $('#f-days').value = String(saved);

    const load = async () => {
      const days = $('#f-days').value;
      sessionStorage.setItem('bns_report_days', days);
      const r = await api('/admin/reports/insights?days=' + encodeURIComponent(days));
      const k = r.kpis;
      const card = (label, value, hint) => `
        <div class="card"><div class="stat-label">${esc(label)}</div>
          <div class="stat-value">${esc(value)}</div>${hint ? `<div class="stat-hint">${esc(hint)}</div>` : ''}</div>`;

      const personTable = (list, extra) => (list.length
        ? table(['User', 'Role', ...extra.heads], list.map((u) => `
            <tr><td><div class="cell-main">${personLink(u.id, u.name)}</div><div class="cell-sub">${esc(u.email)}</div></td>
            <td>${roleChip(u.role)}${u.suspended ? ' ' + chip('Suspended', 'red') : ''}</td>${extra.cells(u)}</tr>`).join(''))
        : '<div class="card empty">Nothing to show</div>');

      const ratingBars = (() => {
        const entries = Object.entries(r.ratingDistribution);
        const max = Math.max(...entries.map(([, v]) => v), 1);
        return entries.reverse().map(([score, v]) => `
          <div class="bar-row"><span>${esc(stars(Number(score)))}</span>
            <div class="bar ${Number(score) <= 2 ? 'red' : Number(score) === 3 ? 'amber' : ''}"><i style="width:${Math.round((v * 100) / max)}%"></i></div>
            <span class="bar-val">${num(v)}</span></div>`).join('');
      })();

      const catBars = (() => {
        const e = Object.entries(r.incidents.byCategory);
        if (!e.length) return '<p class="muted">No reports in this period</p>';
        const max = Math.max(...e.map(([, v]) => v), 1);
        return e.map(([c, v]) => `
          <div class="bar-row"><span>${esc(CATEGORY[c] || pretty(c))}</span>
            <div class="bar red"><i style="width:${Math.round((v * 100) / max)}%"></i></div><span class="bar-val">${num(v)}</span></div>`).join('');
      })();

      $('#report').innerHTML = `
        <p class="muted">${esc(r.from)} to today</p>
        <div class="grid">
          ${card('New users', num(k.newUsers))}
          ${card('Trips finished', num(k.tripsFinished), num(k.tripsCompleted) + ' completed, ' + num(k.tripsCancelled) + ' cancelled')}
          ${card('Completion rate', pctText(k.completionRate), 'Of trips that were not still open')}
          ${card('Cancellation rate', pctText(k.cancellationRate), 'Includes trips cancelled by support')}
          ${card('Active drivers', num(k.activeDrivers), 'Drivers with at least one trip')}
          ${card('Booking requests', num(k.bookings))}
          ${card('No-shows', num(k.noShows), pctText(k.noShowRate) + ' of accepted bookings')}
          ${card('Average rating', k.ratingAverage != null ? k.ratingAverage.toFixed(1) + ' / 5' : '-', num(k.ratings) + ' ratings in this period')}
          ${card('Open incident reports', num(r.incidents.open), num(r.incidents.inPeriod) + ' sent in this period')}
        </div>

        <div class="grid two">
          <div class="card"><h2>Trips per day</h2>${chart(r.tripsPerDay)}</div>
          <div class="card"><h2>New users per day</h2>${chart(r.signupsPerDay)}</div>
        </div>

        <div class="section-title"><h2>Ratings</h2><span class="muted">All ratings ever given</span></div>
        <div class="grid two">
          <div class="card"><h2>How riders and drivers rate each other</h2>${ratingBars}</div>
          <div class="card"><h2>Reports by category</h2>${catBars}</div>
        </div>
        <h3 style="margin:18px 0 10px">Lowest rated users <span class="muted" style="font-weight:500">(3 or more ratings, below 3.5)</span></h3>
        ${personTable(r.lowRated, {
          heads: ['Rating', 'No-shows', 'Reports'],
          cells: (u) => `<td>${u.ratingAverage != null ? u.ratingAverage.toFixed(1) : '-'} <span class="muted">(${u.ratingCount})</span></td><td>${num(u.noShows)}</td><td>${num(u.reports)}</td>`,
        })}
        <h3 style="margin:18px 0 10px">Recent low ratings <span class="muted" style="font-weight:500">(1 or 2 stars)</span></h3>
        ${r.recentLowRatings.length ? table(['When', 'From', 'About', 'Score', 'Comment', 'Trip'], r.recentLowRatings.map((x) => `
          <tr><td>${esc(fmt(x.createdAt).slice(0, 10))}</td><td>${personLink(x.raterId, x.rater)}</td><td>${personLink(x.rateeId, x.ratee)}</td>
          <td>${esc(stars(x.score))}</td><td><div class="quote">${esc(x.comment || '-')}</div></td><td>${esc(x.route || '-')}</td></tr>`).join(''))
          : '<div class="card empty">No low ratings</div>'}

        <div class="section-title"><h2>No-shows</h2><span class="muted">Marked by drivers when the rider did not come</span></div>
        <div class="two-col">
          <div>${personTable(r.noShowUsers, {
            heads: ['No-shows', 'Reports'],
            cells: (u) => `<td>${num(u.noShows)}</td><td>${num(u.reports)}</td>`,
          })}</div>
          <div>${r.recentNoShows.length ? table(['Passenger', 'Driver', 'Trip', 'Departure'], r.recentNoShows.map((x) => `
            <tr><td>${personLink(x.passengerId, x.passenger)}</td><td>${personLink(x.driverId, x.driver)}</td>
            <td>${esc(x.route)}</td><td>${esc(fmt(x.departureTime))}</td></tr>`).join(''))
            : '<div class="card empty">No no-shows yet</div>'}</div>
        </div>

        <div class="section-title"><h2>Cancellations</h2><span class="muted">Drivers with the most cancelled trips in this period</span></div>
        ${r.cancellers.length ? table(['Driver', 'Cancelled', 'Trips', 'Cancel rate'], r.cancellers.map((c) => `
          <tr><td>${personLink(c.driverId, c.name)}</td><td>${num(c.cancelled)}</td><td>${num(c.total)}</td>
          <td>${c.rate != null && c.rate >= 50 ? chip(pctText(c.rate), 'red') : esc(pctText(c.rate))}</td></tr>`).join(''))
          : '<div class="card empty">No cancelled trips</div>'}

        <div class="section-title"><h2>Documents expiring soon</h2><span class="muted">Within 30 days. <a href="#/documents/expiring">Open the list</a></span></div>
        ${r.expiringDocuments.length ? table(['Driver', 'Document', 'Number', 'Expires', 'Days left'], r.expiringDocuments.map((d) => `
          <tr><td>${personLink(d.driverId, d.driver)}</td><td>${esc(DOC_LABEL[d.type] || d.type)}</td><td>${esc(d.number || '-')}</td>
          <td>${esc(d.expiryDate)}</td><td>${chip(d.daysLeft + ' days', d.daysLeft <= 7 ? 'red' : 'amber')}</td></tr>`).join(''))
          : '<div class="card empty">No approved document expires in the next 30 days</div>'}

        <div class="section-title"><h2>Most reported people</h2><span class="muted">Two or more incident reports</span></div>
        ${personTable(r.incidents.mostReported, {
          heads: ['Reports', 'Rating', 'No-shows'],
          cells: (u) => `<td>${chip(num(u.reports), 'red')}</td><td>${u.ratingAverage != null ? u.ratingAverage.toFixed(1) : '-'}</td><td>${num(u.noShows)}</td>`,
        })}`;
    };

    $('#f-days').addEventListener('change', guard(load));
    $('#print-btn').addEventListener('click', () => window.print());
    await load();
  }

  // ---------------- audit log ----------------

  async function auditView() {
    const list = await api('/admin/audit');
    view.innerHTML = `
      <div class="page-head"><h1>Audit log</h1><p>Every administrative action, newest first</p></div>
      ${list.length ? table(['When', 'Admin', 'Action', 'Target', 'Details'], list.map((a) => `
        <tr>
          <td>${esc(fmt(a.createdAt))}</td>
          <td>${esc(a.admin)}</td>
          <td>${chip(pretty(a.action), 'blue')}</td>
          <td>${a.targetType === 'USER'
            ? `<a href="#/users/${esc(a.targetId)}">User #${esc(a.targetId)}</a>`
            : esc(pretty(a.targetType) + ' #' + a.targetId)}</td>
          <td>${esc(a.details || '-')}</td>
        </tr>`).join(''))
        : '<div class="card empty">No actions recorded yet</div>'}`;
  }

  // ---------------- start ----------------

  if (sessionStorage.getItem(TOKEN_KEY)) showApp();
  else showLogin();
})();