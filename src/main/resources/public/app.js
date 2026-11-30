// Campus Library website: talks to the REST API under /api.
const $ = (sel) => document.querySelector(sel);
const esc = (s) => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));

let toastTimer;
function toast(message, isError = false) {
  const t = $('#toast');
  t.textContent = message;
  t.className = 'show' + (isError ? ' error' : '');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => { t.className = ''; }, 3500);
}

async function api(method, path, body, raw = false) {
  const options = { method, headers: {} };
  if (body !== undefined) {
    options.body = raw ? body : JSON.stringify(body);
    options.headers['Content-Type'] = raw ? 'text/plain' : 'application/json';
  }
  const res = await fetch(path, options);
  if (res.status === 204) return null;
  const type = res.headers.get('Content-Type') || '';
  const data = type.includes('application/json') ? await res.json() : await res.text();
  if (!res.ok) throw new Error((data && data.error) || res.statusText);
  return data;
}

async function run(action, success) {
  try {
    const result = await action();
    if (success) toast(typeof success === 'function' ? success(result) : success);
    await refreshAll();
    return result;
  } catch (e) {
    toast(e.message, true);
  }
}

const formData = (form) => Object.fromEntries(new FormData(form).entries());
const empty = (cols, text) => `<tr><td colspan="${cols}" class="empty">${text}</td></tr>`;

// ---------------------------------------------------------------- tabs
document.querySelectorAll('.tabs button').forEach(btn => btn.addEventListener('click', () => {
  document.querySelectorAll('.tabs button').forEach(b => b.classList.toggle('active', b === btn));
  document.querySelectorAll('.panel').forEach(p => p.classList.toggle('active', p.id === 'tab-' + btn.dataset.tab));
}));

// ---------------------------------------------------------------- clock
async function loadClock() {
  const h = await api('GET', '/api/health');
  $('#today').textContent = h.today;
  $('#store').textContent = h.store + ' store';
  if (!$('#schedule-date').value) $('#schedule-date').value = h.today;
}
document.querySelectorAll('[data-advance]').forEach(b => b.addEventListener('click', () =>
  run(() => api('POST', '/api/clock/advance', { days: Number(b.dataset.advance) }), r => 'Today is now ' + r.today)));

// ---------------------------------------------------------------- books
let books = [];
async function loadBooks() {
  const q = $('#book-search').value.trim();
  const shown = await api('GET', '/api/books' + (q ? '?q=' + encodeURIComponent(q) : ''));
  books = q ? await api('GET', '/api/books') : shown;
  $('#book-rows').innerHTML = shown.length ? shown.map(b => `
    <tr>
      <td>${esc(b.id)}</td><td><b>${esc(b.title)}</b></td><td>${esc(b.author)}</td><td>${b.year}</td>
      <td>${esc(b.section)}</td>
      <td>${b.available ? '<span class="pill ok">Available</span>' : '<span class="pill warn">On loan</span>'}</td>
      <td class="actions">
        <button class="small ghost" data-edit-book="${esc(b.id)}">Edit</button>
        <button class="small danger" data-delete-book="${esc(b.id)}">Delete</button>
      </td>
    </tr>`).join('') : empty(7, 'No books found.');
  $('#loan-book').innerHTML = books.filter(b => b.available)
    .map(b => `<option value="${esc(b.id)}">${esc(b.id)} — ${esc(b.title)}</option>`).join('')
    || '<option value="">No available books</option>';
}
$('#book-search').addEventListener('input', () => loadBooks().catch(e => toast(e.message, true)));

function resetBookForm() {
  const f = $('#book-form');
  f.reset();
  f.elements.id.value = '';
  f.elements.section.disabled = false;
  $('#book-form-title').textContent = 'Add a book';
  $('#book-submit').textContent = 'Add book';
  $('#book-cancel').classList.add('hidden');
}
$('#book-cancel').addEventListener('click', resetBookForm);
$('#book-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const body = { section: d.section, title: d.title, author: d.author, year: Number(d.year) };
  const id = e.target.elements.id.value;
  const ok = await run(() => id ? api('PUT', '/api/books/' + id, body) : api('POST', '/api/books', body),
    b => (id ? 'Updated ' : 'Added ') + b.title);
  if (ok) resetBookForm();
});
$('#book-rows').addEventListener('click', (e) => {
  const editId = e.target.dataset.editBook, deleteId = e.target.dataset.deleteBook;
  if (editId) {
    const b = books.find(x => x.id === editId);
    const f = $('#book-form');
    f.elements.id.value = b.id; f.elements.section.value = b.section; f.elements.section.disabled = true;
    f.elements.title.value = b.title; f.elements.author.value = b.author; f.elements.year.value = b.year;
    $('#book-form-title').textContent = 'Edit ' + b.id;
    $('#book-submit').textContent = 'Save changes';
    $('#book-cancel').classList.remove('hidden');
    f.elements.title.focus();
  }
  if (deleteId && confirm('Delete book ' + deleteId + '?')) {
    run(() => api('DELETE', '/api/books/' + deleteId), 'Deleted ' + deleteId);
  }
});
$('#import-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const r = await run(() => api('POST', '/api/books/import?format=' + d.format, d.body, true),
    r => `Imported ${r.imported} book(s)` + (r.errors.length ? `, skipped ${r.errors.length}: ${r.errors.join('; ')}` : ''));
  if (r) e.target.reset();
});

// ---------------------------------------------------------------- members
let members = [];
async function loadMembers() {
  members = await api('GET', '/api/members');
  $('#member-rows').innerHTML = members.length ? members.map(m => `
    <tr>
      <td>${esc(m.id)}</td><td><b>${esc(m.name)}</b></td><td>${esc(m.email)}</td>
      <td><span class="pill mute">${m.type === 'STAFF' ? 'Staff' : 'Student'}</span></td>
      <td>${m.activeLoans}</td>
      <td>${Number(m.fineBalance) > 0 ? `<span class="pill bad">${m.fineBalance} owed</span>` : '<span class="pill ok">None</span>'}</td>
      <td class="actions">
        ${Number(m.fineBalance) > 0 ? `<button class="small secondary" data-pay="${esc(m.id)}">Pay</button>` : ''}
        <button class="small ghost" data-edit-member="${esc(m.id)}">Edit</button>
        <button class="small danger" data-delete-member="${esc(m.id)}">Delete</button>
      </td>
    </tr>`).join('') : empty(7, 'No members yet.');
  const options = members.map(m => `<option value="${esc(m.id)}">${esc(m.id)} — ${esc(m.name)} (${m.type.toLowerCase()})</option>`).join('');
  for (const sel of ['#loan-member', '#room-member']) {
    const keep = $(sel).value;
    $(sel).innerHTML = options;
    if (keep) $(sel).value = keep;
  }
}
function resetMemberForm() {
  const f = $('#member-form');
  f.reset(); f.elements.id.value = ''; f.elements.type.disabled = false;
  $('#member-form-title').textContent = 'Register a member';
  $('#member-submit').textContent = 'Register';
  $('#member-cancel').classList.add('hidden');
}
$('#member-cancel').addEventListener('click', resetMemberForm);
$('#member-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const id = e.target.elements.id.value;
  const ok = await run(() => id
      ? api('PUT', '/api/members/' + id, { name: d.name, email: d.email })
      : api('POST', '/api/members', { name: d.name, email: d.email, type: d.type }),
    m => (id ? 'Updated ' : 'Registered ') + m.name + ' (' + m.id + ')');
  if (ok) resetMemberForm();
});
$('#member-rows').addEventListener('click', (e) => {
  const { editMember, deleteMember, pay } = e.target.dataset;
  if (editMember) {
    const m = members.find(x => x.id === editMember);
    const f = $('#member-form');
    f.elements.id.value = m.id; f.elements.name.value = m.name; f.elements.email.value = m.email; f.elements.type.value = m.type; f.elements.type.disabled = true;
    $('#member-form-title').textContent = 'Edit ' + m.id;
    $('#member-submit').textContent = 'Save changes';
    $('#member-cancel').classList.remove('hidden');
    f.elements.name.focus();
  }
  if (deleteMember && confirm('Delete member ' + deleteMember + '?')) {
    run(() => api('DELETE', '/api/members/' + deleteMember), 'Deleted ' + deleteMember);
  }
  if (pay) {
    const m = members.find(x => x.id === pay);
    const amount = prompt('Amount to pay for ' + m.name, m.fineBalance);
    if (amount) run(() => api('POST', `/api/members/${pay}/payments`, { amount }), r => 'Paid ' + r.paid);
  }
});

// ---------------------------------------------------------------- loans
const stateClass = { RESERVED: 'mute', BORROWED: 'ok', OVERDUE: 'bad', RETURNED: 'mute', CANCELLED: 'mute' };
async function loadLoans() {
  const state = $('#loan-filter').value;
  const loans = await api('GET', '/api/loans' + (state ? '?state=' + state : ''));
  $('#loan-rows').innerHTML = loans.length ? loans.map(l => {
    const buttons = [];
    if (l.state === 'RESERVED') buttons.push(['pickup', 'Pick up'], ['cancel', 'Cancel']);
    if (l.state === 'BORROWED') buttons.push(['renew', 'Renew'], ['return', 'Return']);
    if (l.state === 'OVERDUE') buttons.push(['return', 'Return']);
    const due = l.dueDate ? esc(l.dueDate) + (l.daysLate > 0 ? ` <span class="pill bad">${l.daysLate} d late</span>` : '') : '—';
    return `<tr>
      <td>${esc(l.id)}</td>
      <td>${esc(l.bookTitle)} <span class="hint">${esc(l.bookId)}</span></td>
      <td>${esc(l.memberName)}</td>
      <td><span class="pill ${stateClass[l.state]}">${l.state}</span>${l.renewals ? ' <span class="hint">renewed</span>' : ''}</td>
      <td>${due}</td>
      <td>${Number(l.fine) > 0 ? esc(l.fine) : '—'}</td>
      <td class="actions">${buttons.map(([a, t]) => `<button class="small ${a === 'cancel' ? 'danger' : 'ghost'}" data-loan="${esc(l.id)}" data-action="${a}">${t}</button>`).join('')}</td>
    </tr>`;
  }).join('') : empty(7, 'No loans.');
}
$('#loan-filter').addEventListener('change', () => loadLoans().catch(e => toast(e.message, true)));
$('#loan-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  await run(() => api('POST', '/api/loans', { memberId: d.memberId, bookId: d.bookId, reserveOnly: !!d.reserveOnly }),
    l => `${l.id}: ${l.bookTitle} is ${l.state.toLowerCase()}` + (l.dueDate ? ', due ' + l.dueDate : ''));
});
$('#loan-rows').addEventListener('click', (e) => {
  const { loan, action } = e.target.dataset;
  if (loan) run(() => api('POST', `/api/loans/${loan}/${action}`), l => {
    if (action === 'return') return Number(l.fine) > 0 ? `Returned with a fine of ${l.fine}` : 'Returned on time';
    if (action === 'renew') return 'Renewed, now due ' + l.dueDate;
    return `${l.id} is now ${l.state.toLowerCase()}`;
  });
});
$('#overdue-scan').addEventListener('click', () =>
  run(() => api('POST', '/api/loans/overdue-scan'), list => list.length ? `${list.length} loan(s) flagged overdue, notices sent` : 'No new overdue loans'));

// ---------------------------------------------------------------- rooms
async function loadRooms() {
  const rooms = await api('GET', '/api/rooms');
  const keep = $('#room-room').value;
  $('#room-room').innerHTML = rooms.map(r =>
    `<option value="${esc(r.id)}">${esc(r.name)} (${r.capacity} seats${r.staffOnly ? ', staff only' : ''})</option>`).join('');
  if (keep) $('#room-room').value = keep;
  const day = $('#schedule-date').value;
  const list = await api('GET', '/api/reservations' + (day ? '?date=' + day : ''));
  $('#reservation-rows').innerHTML = list.length ? list.map(r => `
    <tr>
      <td>${esc(r.id)}</td><td>${esc(r.roomName)}</td><td>${esc(r.memberId)}</td>
      <td>${String(r.startHour).padStart(2, '0')}:00–${String(r.endHour).padStart(2, '0')}:00</td>
      <td>${esc(r.purpose)}</td>
      <td class="actions"><button class="small danger" data-cancel-room="${esc(r.id)}">Cancel</button></td>
    </tr>`).join('') : empty(6, 'No bookings on this day.');
}
$('#schedule-date').addEventListener('change', () => loadRooms().catch(e => toast(e.message, true)));
$('#room-form').addEventListener('submit', async (e) => {
  e.preventDefault();
  const d = formData(e.target);
  const body = { memberId: d.memberId, roomId: d.roomId, date: d.date || $('#schedule-date').value,
    from: Number(d.from), to: Number(d.to), purpose: d.purpose || 'study' };
  const r = await run(() => api('POST', '/api/reservations', body), r => `Booked ${r.roomName} ${r.date} ${r.startHour}:00–${r.endHour}:00`);
  if (r) { $('#schedule-date').value = r.date; await loadRooms(); }
});
$('#reservation-rows').addEventListener('click', (e) => {
  const id = e.target.dataset.cancelRoom;
  if (id) run(() => api('DELETE', '/api/reservations/' + id), 'Cancelled ' + id + ' (you can undo it)');
});
$('#undo').addEventListener('click', () =>
  run(() => api('POST', '/api/undo'), r => r.undone ? 'Undone: ' + r.undone : 'Nothing to undo'));

// ---------------------------------------------------------------- activity
async function loadActivity() {
  const lines = await api('GET', '/api/activity');
  $('#activity').innerHTML = lines.length ? lines.slice().reverse().map(l => `<li>${esc(l)}</li>`).join('') : '<li class="hint">No activity yet.</li>';
  $('#tree').textContent = await api('GET', '/api/catalogue/tree');
}

// ---------------------------------------------------------------- start
async function refreshAll() {
  await loadClock();
  await Promise.all([loadBooks(), loadMembers(), loadLoans(), loadRooms(), loadActivity()]);
}
refreshAll().catch(e => toast('Cannot reach the server: ' + e.message, true));
