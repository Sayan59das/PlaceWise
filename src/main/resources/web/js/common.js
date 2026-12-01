// Shared helpers used by every screen: talking to the Java server, building HTML safely,
// showing messages, and drawing the pieces of the placement file (case headers, stamps, lists).
// Every screen file only uses what is defined here.

// The last chosen student and company, so moving between screens keeps the same selection.
const remembered = { rollNo: '', companyId: '' };

// ---------- Talking to the Java server ----------

let busyRequests = 0;

// Shows the thin loading rule while any request is on its way.
function setBusy(change) {
  busyRequests += change;
  if (busyRequests < 0) {
    busyRequests = 0;
  }
  document.body.classList.toggle('is-busy', busyRequests > 0);
}

// Calls the server and returns its JSON answer. GET sends the values in the address, POST in the body.
// The X-PlaceWise header proves a POST came from this page (WebServer refuses POSTs without it).
async function api(method, path, values = {}, guardScreen = true) {
  const params = new URLSearchParams(values);
  const owner = document.getElementById('screen');
  setBusy(1);
  try {
    let response;
    try {
      if (method === 'GET') {
        response = await fetch(path + '?' + params);
      } else {
        response = await fetch(path, { method: 'POST', headers: { 'X-PlaceWise': '1' }, body: params });
      }
    } catch (error) {
      throw new Error('Cannot reach the PlaceWise server. Is it still running in the terminal?');
    }
    const answer = await response.json();
    if (guardScreen && owner && !owner.isConnected) {
      throw new DOMException('Screen changed', 'AbortError');
    }
    if (!response.ok) {
      const error = new Error(answer.error);
      error.problems = answer.problems || [];   // the validators list every broken rule
      throw error;
    }
    return answer;
  } finally {
    setBusy(-1);
  }
}

// Runs an action; if anything goes wrong, the error is shown instead of being lost.
async function run(action) {
  try {
    await action();
  } catch (error) {
    if (error.name !== 'AbortError') showError(error);
  }
}

async function loadStudents() {
  return (await api('GET', '/api/students')).students;
}

async function loadCompanies() {
  return (await api('GET', '/api/companies')).companies;
}

// Imports the two sample files, exactly like choosing them in the terminal's Import menu.
async function loadSampleData() {
  const students = await api('POST', '/api/import/sample', { sample: 'students' });
  const companies = await api('POST', '/api/import/sample', { sample: 'companies' });
  showMessage('Students: ' + students.message + '. Companies: ' + companies.message + '.');
}

// ---------- Building HTML safely ----------

// Makes text safe to put inside HTML: a name such as "<b>Ann</b>" is shown as text, never run as code.
function esc(value) {
  if (value === null || value === undefined) {
    return '';
  }
  let text = String(value);
  text = text.replaceAll('&', '&amp;');
  text = text.replaceAll('<', '&lt;');
  text = text.replaceAll('>', '&gt;');
  text = text.replaceAll('"', '&quot;');
  text = text.replaceAll("'", '&#39;');
  return text;
}

// "1 company", "5 companies".
function plural(count, one, many) {
  return count + ' ' + (count === 1 ? one : many);
}

// CGPA and money always with two decimals (the server sends 8.00, which JavaScript reads as 8).
function twoDecimals(number) {
  return Number(number).toFixed(2);
}

// A small delay for search boxes, so a name is not requested once per typed letter.
function debounce(action, wait) {
  let timer;
  return function () {
    clearTimeout(timer);
    timer = setTimeout(action, wait);
  };
}

// ---------- The page heading ----------

// kicker: the small line above the title. controls: the fields and buttons on the right.
function pageHead(title, options = {}) {
  const kicker = options.kicker ? `<p class="page-kicker">${options.kicker}</p>` : '';
  const lede = options.lede ? `<p class="page-lede">${options.lede}</p>` : '';
  const meta = options.meta ? `<p class="page-meta">${options.meta}</p>` : '';
  const controls = options.controls ? `<div class="head-actions">${options.controls}</div>` : '';
  return `<header class="page-head">
    <div class="page-head-text">
      ${kicker}
      <h1 class="page-title">${title}</h1>
      ${lede}
      ${meta}
    </div>
    ${controls}
  </header>`;
}

// A labelled field that sits in a heading or a toolbar.
function control(label, fieldHtml, wide = false) {
  const extra = wide ? ' control-wide' : '';
  return `<label class="control${extra}"><span class="control-label">${label}</span>${fieldHtml}</label>`;
}

// A drop-down of students; the remembered one is selected (or the first one).
function studentPicker(students) {
  let stillThere = false;
  for (const s of students) {
    if (s.rollNo === remembered.rollNo) {
      stillThere = true;
    }
  }
  if (!stillThere) {
    remembered.rollNo = '';
    if (students.length > 0) {
      remembered.rollNo = students[0].rollNo;
    }
  }
  let options = '';
  for (const s of students) {
    let selected = '';
    if (s.rollNo === remembered.rollNo) {
      selected = 'selected';
    }
    options += `<option value="${esc(s.rollNo)}" ${selected}>${esc(s.rollNo)} · ${esc(s.name)}</option>`;
  }
  return control('Candidate', `<select id="pick-student">${options}</select>`, true);
}

// A drop-down of companies; the remembered one is selected (or the first one).
function companyPicker(companies) {
  let stillThere = false;
  for (const c of companies) {
    if (String(c.id) === remembered.companyId) {
      stillThere = true;
    }
  }
  if (!stillThere) {
    remembered.companyId = '';
    if (companies.length > 0) {
      remembered.companyId = String(companies[0].id);
    }
  }
  let options = '';
  for (const c of companies) {
    let selected = '';
    if (String(c.id) === remembered.companyId) {
      selected = 'selected';
    }
    options += `<option value="${c.id}" ${selected}>${esc(c.name)}</option>`;
  }
  return control('Company', `<select id="pick-company">${options}</select>`, true);
}

// Connects the pickers on a screen: remember the choice, then run the screen's update.
function onPick(screen, update) {
  const student = screen.querySelector('#pick-student');
  const company = screen.querySelector('#pick-company');
  if (student) {
    student.onchange = function () {
      remembered.rollNo = student.value;
      run(update);
    };
  }
  if (company) {
    company.onchange = function () {
      remembered.companyId = company.value;
      run(update);
    };
  }
}

// ---------- Small pieces of language ----------

// Joins short facts with a dot between them. A line may break BETWEEN facts but never inside one,
// and the dot stays at the end of a line instead of starting the next one.
function joinFacts(parts) {
  let html = '';
  for (let i = 0; i < parts.length; i++) {
    let dot = '';
    if (i < parts.length - 1) {
      dot = ' ·';
    }
    if (i > 0) {
      html += ' ';
    }
    html += `<span class="part">${parts[i]}${dot}</span>`;
  }
  return html;
}

// Text that is struck through in red when a criterion is not met (and says so to screen readers).
function mark(text, failed) {
  return failed ? `<s class="fail">${text}<span class="sr"> (not met)</span></s>` : text;
}

function stamp(text, kind = 'neutral', extra = '') {
  return `<span class="stamp ${kind} ${extra}">${text}</span>`;
}

// ---------- The case file: the chosen student or company ----------

// The fixed figures of a student, always in the same order on every screen.
function studentFile(s, stampHtml = '', extraFacts = []) {
  const facts = [
    { label: 'CGPA', value: twoDecimals(s.cgpa) },
    { label: 'Active backlogs', value: s.activeBacklogs, fail: s.activeBacklogs > 0 },
    { label: 'Semester', value: s.semester },
  ];
  for (const fact of extraFacts) {
    facts.push(fact);
  }
  let factHtml = '';
  for (const fact of facts) {
    let fail = '';
    if (fact.fail) {
      fail = ' fail';
    }
    factHtml += `<div class="case-fact">
      <span class="cf-label">${fact.label}</span>
      <span class="cf-value${fail}">${fact.value}</span>
    </div>`;
  }
  return `<section class="case-file">
    <span class="case-tab">Candidate file</span>
    <div class="case-head">
      <div>
        <h2 class="case-title">${esc(s.name)} <span class="case-id">${esc(s.rollNo)}</span></h2>
        <p class="case-sub">${esc(s.branch)}${s.email ? ' · ' + esc(s.email) : ''}</p>
      </div>
      ${stampHtml ? `<div class="case-stamp">${stampHtml}</div>` : ''}
    </div>
    <div class="case-facts">${factHtml}</div>
  </section>`;
}

// The criteria of a company, always in the same order on every screen.
function companyFile(c, stampHtml = '', extraFacts = []) {
  const facts = [
    { label: 'Minimum CGPA', value: twoDecimals(c.minCgpa) },
    { label: 'Max active backlogs', value: c.maxBacklogs },
    { label: 'Package', value: twoDecimals(c.packageLpa) + ' LPA' },
    { label: 'Seats', value: c.seats },
  ];
  for (const fact of extraFacts) {
    facts.push(fact);
  }
  let factHtml = '';
  for (const fact of facts) {
    factHtml += `<div class="case-fact">
      <span class="cf-label">${fact.label}</span>
      <span class="cf-value">${fact.value}</span>
    </div>`;
  }
  return `<section class="case-file">
    <span class="case-tab">Company file</span>
    <div class="case-head">
      <div>
        <h2 class="case-title">${esc(c.name)}</h2>
        <p class="case-sub">Recruiting criteria for this placement season.</p>
      </div>
      ${stampHtml ? `<div class="case-stamp">${stampHtml}</div>` : ''}
    </div>
    <div class="case-facts">${factHtml}</div>
    <div class="case-chips">
      <span class="cf-label" style="align-self:center;margin-right:.2rem">Branches</span>
      ${c.branches.length
        ? c.branches.map(function (b) { return `<span class="chip">${esc(b)}</span>`; }).join('')
        : '<span class="chip">All branches</span>'}
    </div>
  </section>`;
}

// ---------- Panels, stats, lists and empty states ----------

function panel(title, meta, body, options = {}) {
  const flush = options.flush ? ' flush' : '';
  const note = options.note ? `<p class="panel-note">${options.note}</p>` : '';
  return `<section class="panel">
    <header class="panel-head">
      <h2 class="panel-title">${title}</h2>
      ${meta ? `<span class="panel-meta">${meta}</span>` : ''}
    </header>
    <div class="panel-body${flush}">${body}${note}</div>
  </section>`;
}

function statLedger(stats, label = 'Summary') {
  return `<section class="stat-ledger" style="--stat-count:${stats.length}" aria-label="${esc(label)}">${stats.map(function (stat) {
    const content = `<span class="stat-top"><span class="stat-label">${esc(stat.label)}</span>${stat.icon ? icon(stat.icon) : ''}</span><strong class="stat-value">${esc(stat.value)}</strong><span class="stat-note">${esc(stat.note || '')}</span>`;
    return stat.href ? `<a class="stat${stat.attention ? ' attention' : ''}" href="${stat.href}">${content}</a>` : `<div class="stat">${content}</div>`;
  }).join('')}</section>`;
}

function emptyState(title, note, actions = '') {
  return `<div class="empty-state"><span class="empty-icon">${icon('records')}</span><h3 class="empty-title">${title}</h3><p class="empty-note">${note}</p>${actions ? '<div class="actions-row">' + actions + '</div>' : ''}</div>`;
}

function verdictPanel(panelKind, title, countText, rows, emptyText) {
  const content = rows.length === 0 ? `<div class="empty-state compact"><p class="empty-note">${emptyText}</p></div>` : `<ol class="verdict-list">${rows.map(function (row, i) {
    const number = row.no === undefined || row.no === null ? i + 1 : row.no;
    return `<li class="verdict-row${row.pencil ? ' pencil' : ''}" style="--i:${i}"><span class="verdict-no">${String(number).padStart(2, '0')}</span><div class="verdict-main"><div class="verdict-title-line">${row.title}${row.tag ? ' ' + row.tag : ''}</div>${row.detail ? '<div class="verdict-detail">' + row.detail + '</div>' : ''}</div>${row.gap ? '<div class="verdict-gap">' + row.gap + '</div>' : '<div class="verdict-right"><span class="verdict-figure">' + (row.figure ?? '') + '</span></div>'}</li>`;
  }).join('')}</ol>`;
  return `<section class="verdict-panel ${panelKind}"><header class="verdict-head"><h2 class="verdict-title">${icon(panelKind === 'clear' ? 'check' : 'explain')}${title}</h2><span class="verdict-count">${countText}</span></header>${content}</section>`;
}

// A simple ruled row list, used where a verdict split is not the right shape.
// rows: [{ title, detail, figure, label, tag, pencil, no }]
function rowList(rows, emptyText, numbered = false) {
  if (rows.length === 0) {
    return `<p class="empty-note" style="padding:.9rem 1.15rem">${emptyText}</p>`;
  }
  let items = '';
  for (let i = 0; i < rows.length; i++) {
    const row = rows[i];
    let rowClass = 'branch-row';
    if (row.pencil) {
      rowClass += ' pencil';
    }
    const no = numbered ? `<span class="verdict-no">${String(row.no || i + 1).padStart(2, '0')}</span>` : '';
    const figure = row.tag ? `${row.figure ?? ''} ${row.tag}` : (row.figure ?? '');
    const label = row.label ? `<span>${row.label}</span>` : '';
    items += `<li class="${rowClass}">
      ${no}
      <div>
        <div class="branch-name">${row.title}</div>
        ${row.detail ? `<div class="branch-detail">${row.detail}</div>` : ''}
      </div>
      <div class="branch-figure">${figure}${label}</div>
    </li>`;
  }
  const cls = numbered ? 'branch-list' : 'branch-list';
  return `<ul class="${cls}">${items}</ul>`;
}

// What a screen shows when it needs students and companies but there are none yet.
function needData(screen, title, description) {
  screen.innerHTML = pageHead(title, {
    kicker: 'Placement cell · empty register',
    lede: description || 'This screen needs students and companies before it can make a decision.',
  }) + panel('The register is empty',
    'Nothing loaded',
    emptyState('Load the sample data to begin',
      'Fifty candidates and five companies, the same files used in the terminal demo. You can replace them later with your own records.',
      `<button class="btn primary" id="need-data">Load the sample data</button>
       <a class="btn" href="#import">Import a CSV file</a>`));
  screen.querySelector('#need-data').onclick = function () {
    runWithButton(screen.querySelector('#need-data'), async function () {
      await loadSampleData();
      route();   // draw the screen again, now with data
    });
  };
}

// ---------- Buttons ----------

// A delete button that asks again: the second click within 4 seconds really deletes.
function confirmThen(button, action) {
  if (button.classList.contains('confirm')) {
    runWithButton(button, action);
    return;
  }
  const label = button.textContent;
  button.classList.add('confirm');
  button.textContent = 'Click again';
  setTimeout(function () {
    button.classList.remove('confirm');
    button.textContent = label;
  }, 4000);
}

// Runs an action while its button is disabled (so a slow action cannot be started twice).
// If anything goes wrong, the error is shown.
async function runWithButton(button, action) {
  if (!button) {
    return run(action);
  }
  button.disabled = true;
  button.classList.add('is-pending');
  button.setAttribute('aria-busy', 'true');
  try {
    await action();
  } catch (error) {
    if (error.name !== 'AbortError') showError(error);
  } finally {
    button.disabled = false;
    button.classList.remove('is-pending');
    button.removeAttribute('aria-busy');
  }
}

// ---------- Messages ----------

let messageTimer;

function showMessage(text) {
  showBox(text, [], false);
}

function showError(error) {
  const problems = error.problems || [];
  showBox(problems.length ? 'Not saved. Please fix:' : error.message, problems, true);
}

function showBox(text, problems, isError) {
  const box = document.getElementById('message');
  box.className = isError ? 'message error' : 'message';
  box.setAttribute('role', isError ? 'alert' : 'status');
  let list = '';
  if (problems.length > 0) {
    list = '<ul>';
    for (const problem of problems) {
      list += `<li>${esc(problem)}</li>`;
    }
    list += '</ul>';
  }
  const hint = isError ? '<p class="hint">Dismiss this message when you’re ready.</p>' : '';
  box.innerHTML = `<p class="message-label">${isError ? 'Error' : 'Done'}</p>
    <p>${esc(text)}</p>${list}${hint}`;
  box.hidden = false;
  box.insertAdjacentHTML('beforeend', '<button class="message-close icon-button" type="button" aria-label="Dismiss message">×</button>');
  box.querySelector('.message-close').onclick = function () { box.hidden = true; };
  clearTimeout(messageTimer);
  if (!isError) {
    // a success message fades away by itself; an error stays until it is clicked, so it can be explained
    messageTimer = setTimeout(function () {
      box.hidden = true;
    }, 7000);
  }
}

// Small inline icons, kept local so the workspace works offline.
function icon(name) {
  const paths = {
    overview: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
    students: '<path d="M16 21v-2a4 4 0 00-4-4H6a4 4 0 00-4 4v2M22 21v-2a4 4 0 00-3-3.87M16 3.13a4 4 0 010 7.75"/><circle cx="9" cy="7" r="4"/>',
    companies: '<rect x="5" y="3" width="14" height="18" rx="2"/><path d="M9 7h1m4 0h1M9 11h1m4 0h1M10 21v-6h4v6"/>',
    check: '<circle cx="12" cy="12" r="9"/><path d="m8 12 3 3 5-6"/>',
    rank: '<path d="M8 20h12M8 12h9M8 4h5M3 4h.01M3 12h.01M3 20h.01"/>',
    explain: '<circle cx="12" cy="12" r="9"/><path d="M12 8v4m0 4h.01"/>',
    sliders: '<path d="M4 7h4m4 0h8M4 17h10m4 0h2"/><circle cx="10" cy="7" r="2"/><circle cx="16" cy="17" r="2"/>',
    drive: '<rect x="3" y="7" width="18" height="14" rx="2"/><path d="M8 7V5a2 2 0 012-2h4a2 2 0 012 2v2M3 12a20 20 0 0018 0M12 11v4"/>',
    reports: '<path d="M14 2H6a2 2 0 00-2 2v16a2 2 0 002 2h12a2 2 0 002-2V8zM14 2v6h6M8 16v2m4-6v6m4-3v3"/>',
    upload: '<path d="M12 16V3m-4 4 4-4 4 4M4 16v3a2 2 0 002 2h12a2 2 0 002-2v-3"/>',
    records: '<rect x="4" y="3" width="16" height="18" rx="2"/><path d="M8 8h8M8 12h8M8 16h5"/>',
    plus: '<path d="M12 5v14M5 12h14"/>',
    keyboard: '<rect x="2" y="5" width="20" height="14" rx="2"/><path d="M6 9h.01M10 9h.01M14 9h.01M18 9h.01M6 12h.01M10 12h.01M14 12h.01M18 12h.01M7 16h10"/>',
  };
  return '<svg class="icon" width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + (paths[name] || paths.records) + '</svg>';
}
function initials(name) {
  const words = String(name).trim().split(/\s+/);
  return (words.length > 1 ? words[0][0] + words[1][0] : words[0].slice(0, 2)).toUpperCase();
}

let formReturnFocus;
function showRecordForm(form) {
  formReturnFocus = document.activeElement;
  let dialog = document.getElementById('record-dialog');
  if (!dialog) {
    dialog = document.createElement('dialog');
    dialog.id = 'record-dialog';
    dialog.className = 'record-dialog';
    document.body.append(dialog);
  }
  dialog.replaceChildren(form);
  form.hidden = false;
  const title = form.querySelector('h2');
  title.id = 'record-form-title';
  dialog.setAttribute('aria-labelledby', title.id);
  const close = document.createElement('button');
  close.className = 'icon-button drawer-close';
  close.type = 'button';
  close.setAttribute('aria-label', 'Close form');
  close.textContent = '×';
  close.onclick = function () { closeRecordForm(); };
  dialog.append(close);
  dialog.oncancel = function (event) { event.preventDefault(); closeRecordForm(); };
  dialog.onclick = function (event) { if (event.target === dialog) closeRecordForm(); };
  if (!dialog.open) dialog.showModal();
}
function closeRecordForm(restoreFocus = true) {
  const dialog = document.getElementById('record-dialog');
  if (dialog) { dialog.close(); dialog.remove(); }
  if (restoreFocus && formReturnFocus && formReturnFocus.isConnected) formReturnFocus.focus();
}
