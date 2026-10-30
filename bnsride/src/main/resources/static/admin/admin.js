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
    NEEDS_REVIEW: 'amber', SUPERSEDED: 'gray',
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

    try {
      if (page === 'dashboard') await dashboardView();
      else if (page === 'users' && arg) await userDetailView(arg);
      else if (page === 'users') await usersView();
      else if (page === 'trips') await tripsView();
      else if (page === 'universities') await universitiesView();
      else if (page === 'audit') await auditView();
      else if (page === 'documents') await documentsView();
      else location.hash = '#/dashboard';
    } catch (e) {
      view.innerHTML = `<div class="banner error">${esc(e.message)}</div>`;
    }
  }
  window.addEventListener('hashchange', render);

  const guard = (fn) => () => fn().catch((e) => toast(e.message, true));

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
    const card = (label, value, hint) => `
      <div class="card">
        <div class="stat-label">${esc(label)}</div>
        <div class="stat-value">${esc(value)}</div>
        ${hint ? `<div class="stat-hint">${esc(hint)}</div>` : ''}
      </div>`;

    view.innerHTML = `
      <div class="page-head"><h1>Dashboard</h1><p>Live overview of BNS Ride</p></div>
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
      </div>
      <div id="list"></div>`;

    const load = async () => {
      const p = new URLSearchParams();
      const q = $('#f-q').value.trim();
      if (q) p.set('q', q);
      if ($('#f-role').value) p.set('role', $('#f-role').value);
      if ($('#f-status').value) p.set('status', $('#f-status').value);
      const data = await api('/admin/users' + (p.toString() ? '?' + p : ''));
      $('#list').innerHTML = usersTable(data);
    };

    let timer;
    $('#f-q').addEventListener('input', () => {
      clearTimeout(timer);
      timer = setTimeout(guard(load), 300);
    });
    $('#f-role').addEventListener('change', guard(load));
    $('#f-status').addEventListener('change', guard(load));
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

  async function documentsView() {
    view.innerHTML = `
      <div class="page-head"><h1>License checks</h1>
        <p>Documents are checked automatically. Only the ones that need a human look appear here</p></div>
      <div class="toolbar">
        <select id="f-status">
          <option value="NEEDS_REVIEW">Waiting for review</option>
          <option value="ALL">All documents</option>
        </select>
      </div>
      <div id="list"></div>`;

    let items = [];
    const load = async () => {
      items = await api('/admin/documents?status=' + encodeURIComponent($('#f-status').value));
      if (!items.length) {
        $('#list').innerHTML = '<div class="card empty">Nothing to review right now</div>';
        return;
      }
      const rows = items.map((d) => `
        <tr class="click" data-id="${esc(d.id)}">
          <td><div class="cell-main">${esc(DOC_LABEL[d.type] || d.type)}</div>
              <div class="cell-sub">${esc(d.level || '-')}</div></td>
          <td><div class="cell-main">${esc(d.driverName)}</div><div class="cell-sub">${esc(d.email)}</div></td>
          <td>${esc(d.plateNumber || d.documentNumber || '-')}<div class="cell-sub">${esc(d.vehicle || '')}</div></td>
          <td>${esc(d.expiryDate)}</td>
          <td>${statusChip(d.status)}</td>
          <td>${esc(fmt(d.createdAt))}</td>
        </tr>`).join('');
      $('#list').innerHTML = table(['Document', 'Driver', 'Details', 'Expiry', 'Status', 'Submitted'], rows);
    };

    $('#f-status').addEventListener('change', guard(load));
    $('#list').addEventListener('click', (e) => {
      const tr = e.target.closest('tr[data-id]');
      if (!tr) return;
      const d = items.find((x) => String(x.id) === tr.dataset.id);
      if (d) showDocument(d, guard(load));
    });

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