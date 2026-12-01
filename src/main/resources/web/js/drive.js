// Screen 7: the multithreaded placement drive, the race-condition demo and the thread-lifecycle demo.
// The threads run inside the Java server; this page shows what they produced.

let driveTab = 'drive';

async function showDrive(screen) {
  const tabs = [
    { id: 'drive', label: 'Placement drive' },
    { id: 'race', label: 'Race condition' },
    { id: 'lifecycle', label: 'Thread lifecycle' },
  ];
  let buttons = '';
  for (const tab of tabs) {
    buttons += `<button class="btn" data-tab="${tab.id}" aria-pressed="${driveTab === tab.id}">${tab.label}</button>`;
  }
  screen.innerHTML = pageHead('Placement drive', {
    kicker: '07 · Drive',
    lede: 'Configure a placement run, review selections, and explore the concurrency demos.',
    controls: `<div class="segmented" role="group" aria-label="Drive demo">${buttons}</div>`,
  }) + '<div id="drive-body"></div>';
  for (const button of screen.querySelectorAll('[data-tab]')) {
    button.onclick = function () {
      driveTab = button.dataset.tab;
      run(function () {
        return showDrive(screen);
      });
    };
  }
  if (driveTab === 'drive') {
    showDriveForm();
  } else if (driveTab === 'race') {
    showRaceForm();
  } else {
    showLifecycle();
  }
}

// ---------- The placement drive ----------

function showDriveForm() {
  document.getElementById('drive-body').innerHTML = `
    <form id="drive-form" class="panel form-panel form-grid">
      <h2>Run configuration</h2>
      <p class="form-note wide">A generated drive is a rehearsal: nothing is saved. A drive on stored data writes its applications and selections into the register and the reports.</p>
      <fieldset class="choices-wide">
        <legend>Which data?</legend>
        <label class="choice"><input type="radio" name="source" value="generated" checked>
          <span>Generated students and companies<span class="choice-note">Nothing is saved. Good for a quick rehearsal.</span></span></label>
        <label class="choice"><input type="radio" name="source" value="stored">
          <span>The stored register<span class="choice-note">Selections are saved and appear in the reports.</span></span></label>
      </fieldset>
      <p class="form-section">Run size</p>
      <label class="field">Students<input name="students" inputmode="numeric" value="200"></label>
      <label class="field">Companies<input name="companies" inputmode="numeric" value="5"></label>
      <label class="field">Seats per company<input name="seats" inputmode="numeric" value="8"></label>
      <label class="field">Recruiter threads<input name="recruiters" inputmode="numeric" value="4"></label>
      <label class="field">Random seed<input name="seed" inputmode="numeric" value="42"></label>
      <div class="form-actions"><button class="btn primary" type="submit">Run the drive</button></div>
    </form>
    <div id="drive-result" role="region" aria-label="Placement drive result"></div>`;

  const form = document.getElementById('drive-form');
  const sizeInputs = form.querySelectorAll('[name="students"], [name="companies"], [name="seats"]');
  // with stored data the sizes come from the data itself, so those boxes are switched off
  for (const radio of form.querySelectorAll('[name="source"]')) {
    radio.onchange = function () {
      for (const input of sizeInputs) {
        input.disabled = form.source.value === 'stored';
      }
    };
  }
  form.onsubmit = function (event) {
    event.preventDefault();
    runWithButton(form.querySelector('[type="submit"]'), async function () {
      const path = form.source.value === 'stored' ? '/api/drive/stored' : '/api/drive/generated';
      const result = await api('POST', path, new FormData(form));
      document.getElementById('drive-result').innerHTML = driveResult(result);
    });
  };
}

function driveResult(d) {
  const stampKind = d.violations.length === 0 ? 'ok' : 'bad';
  const stampText = d.violations.length === 0 ? 'Invariants hold' : 'Violations found';
  let verdict = `<p class="result-line">No company went over its seats, nobody was selected twice, every application has one final status,
    and only eligible students were selected.</p>`;
  if (d.violations.length > 0) {
    let items = '';
    for (const violation of d.violations) {
      items += `<li>${esc(violation)}</li>`;
    }
    verdict = `<p class="result-line">The run broke an invariant:</p><ul class="violation-list">${items}</ul>`;
  }
  const summary = `<section class="panel">
      <div class="panel-body">
        <div class="result-summary">${stamp(stampText, stampKind)}<p class="result-line">A run of ${plural(d.applications, 'application', 'applications')}
          through ${plural(d.recruiters, 'recruiter thread', 'recruiter threads')} in ${d.elapsedMs} ms.</p></div>
        <ul class="result-facts">
          <li><b>${d.selected}</b> selected</li>
          <li><b>${d.waitlisted}</b> waitlisted</li>
          <li><b>${d.rejected}</b> rejected</li>
          <li><b>${d.withdrawn}</b> withdrawn</li>
          <li><b>${d.placedStudents}</b> students placed</li>
        </ul>
        ${verdict}
        <p class="panel-note">${esc(d.persistence)}</p>
      </div>
    </section>`;

  let boards = '';
  for (const board of d.boards) {
    boards += seatPanel(board);
  }
  let progress = '';
  if (d.progress.length > 0) {
    progress = `<details class="log-details">
      <summary>Progress-monitor log · ${plural(d.progress.length, 'line', 'lines')}</summary>
      <pre class="log">${esc(d.progress.join('\n'))}</pre>
    </details>`;
  }
  return summary
    + `<div class="section-head"><h2 class="section-title">Seat roster</h2>
         <span class="section-note">${plural(d.boards.length, 'company', 'companies')} · selected first, then the waitlist</span></div>
       <div class="roster-grid">${boards}</div>`
    + progress;
}

// One company: exactly as many ruled seats as the company has, then the waitlist pencilled in below.
const WAITLIST_SHOWN = 3;

function seatPanel(board) {
  const seatRows = [];
  for (let seat = 0; seat < board.seats; seat++) {
    const s = board.selected[seat];
    if (s) {
      seatRows.push({ title: esc(s.name), detail: `${esc(s.rollNo)} · ${esc(s.branch)}`, figure: twoDecimals(s.cgpa), open: false });
    } else {
      seatRows.push({ title: 'Open seat', detail: 'unfilled', figure: '', open: true });
    }
  }
  const waitRows = [];   // only the first few waiting students are shown
  for (let i = 0; i < board.waitlisted.length && i < WAITLIST_SHOWN; i++) {
    const s = board.waitlisted[i];
    waitRows.push({ title: esc(s.name), detail: `${esc(s.rollNo)} · ${esc(s.branch)}`, figure: twoDecimals(s.cgpa), open: false });
  }
  const hidden = board.waitlisted.length - waitRows.length;

  let seats = '';
  for (let i = 0; i < seatRows.length; i++) {
    const row = seatRows[i];
    seats += `<li class="seat-row${row.open ? ' open' : ''}">
      <span class="seat-no">${String(i + 1).padStart(2, '0')}</span>
      <div><div class="seat-name">${row.title}</div><div class="seat-detail">${row.detail}</div></div>
      <span class="seat-figure">${row.figure}</span>
    </li>`;
  }
  let waitlist = '';
  if (waitRows.length > 0) {
    let rows = '';
    for (const row of waitRows) {
      rows += `<li class="seat-row wait">
        <span class="seat-no">—</span>
        <div><div class="seat-name">${row.title}</div><div class="seat-detail">${row.detail}</div></div>
        <span class="seat-figure">${row.figure}</span>
      </li>`;
    }
    waitlist = `<p class="seat-end">end of seats · waitlist</p><ol class="seat-list wait-list">${rows}</ol>`;
  }
  let more = '';
  if (hidden > 0) {
    more = `<p class="seat-more">and ${hidden} more on the waitlist</p>`;
  }
  return `<section class="panel roster">
    <header class="panel-head">
      <h2 class="panel-title">${esc(board.company)}</h2>
      <span class="panel-meta">${board.selected.length} of ${board.seats} seats</span>
    </header>
    <ol class="seat-list">${seats}</ol>
    ${waitlist}
    ${more}
  </section>`;
}

// ---------- The race-condition demo ----------

function showRaceForm() {
  document.getElementById('drive-body').innerHTML = `
    <form id="race-form" class="panel form-panel form-grid">
      <h2>Race configuration</h2>
      <p class="form-note wide">The same threads try to take the same seats twice: once with no lock, once with one lock per company. The only difference is the lock.</p>
      <label class="field">Competing threads<input name="threads" inputmode="numeric" value="8"></label>
      <label class="field">Seats per company<input name="seats" inputmode="numeric" value="2"></label>
      <label class="field">Pause between check and update (ms)<input name="window" inputmode="numeric" value="5"></label>
      <div class="form-actions"><button class="btn primary" type="submit">Run both</button></div>
    </form>
    <div id="race-result" role="region" aria-label="Race condition result"></div>`;
  const form = document.getElementById('race-form');
  form.onsubmit = function (event) {
    event.preventDefault();
    runWithButton(form.querySelector('[type="submit"]'), async function () {
      const r = await api('POST', '/api/drive/race', new FormData(form));
      const scale = Math.max(r.unsafeGranted, r.safeGranted, r.totalSeats);
      const raceShown = r.unsafeOversold > 0 && r.safeOversold === 0;
      document.getElementById('race-result').innerHTML = `
        <p class="result-line" style="margin-bottom:1rem">${r.attempts} attempts by ${r.threads} threads for ${r.totalSeats} real seats.
          ${r.runs > 1 ? `The unsafe run was lucky ${r.runs - 1} time(s), so it ran again.` : ''}</p>
        <p class="field-hint" style="margin-bottom:1.1rem">The dark line marks the real seats. Red hatching is a seat that was sold twice.</p>
        <div class="columns-even">
          ${raceSide('Without a lock', r.unsafeGranted, r.unsafeOversold, r.totalSeats, scale)}
          ${raceSide('With a lock per company', r.safeGranted, r.safeOversold, r.totalSeats, scale)}
        </div>
        <p class="result-summary" style="margin-top:1.2rem">${raceShown
          ? stamp('Race condition shown', 'bad') + '<span class="result-line">Same workload, different result: the lock cures the oversell.</span>'
          : stamp('No oversell this run', 'neutral') + '<span class="result-line">Raise the pause or the thread count and run again to force the collision.</span>'}</p>`;
    });
  };
}

// Seats as a bar. The dark line is the real number of seats: anything past it was sold twice.
function raceSide(title, granted, oversold, seats, scale) {
  const fit = Math.min(granted, seats);
  return `<section class="panel">
      <header class="panel-head"><h2 class="panel-title">${title}</h2><span class="panel-meta">${granted} granted</span></header>
      <div class="panel-body">
        <div class="capacity" role="img" aria-label="${granted} seats granted, ${seats} real seats">
          <span class="fill" style="width: ${fit / scale * 100}%"></span>
          <span class="over" style="width: ${oversold / scale * 100}%"></span>
          <span class="limit" style="left: ${seats / scale * 100}%"></span>
          <span class="limit-label ${seats / scale > 0.5 ? 'before' : 'after'}" style="left: ${seats / scale * 100}%">real seats: ${seats}</span>
        </div>
        <p class="result-line" style="margin-top:1.5rem">${oversold > 0
          ? `<span class="fail">Oversold ${plural(oversold, 'seat', 'seats')}</span>`
          : 'Oversold 0 seats'}</p>
      </div>
    </section>`;
}

// ---------- The thread-lifecycle demo ----------

function showLifecycle() {
  document.getElementById('drive-body').innerHTML = `
    <section class="panel">
      <div class="panel-body">
        <p class="result-line">One worker thread is walked through every state while the main thread watches it.</p>
        <div class="actions-row"><button class="btn primary" id="lifecycle-run">Run the demo</button></div>
      </div>
    </section>
    <div id="lifecycle-result" role="region" aria-label="Thread lifecycle result"></div>`;
  const button = document.getElementById('lifecycle-run');
  button.onclick = function () {
    runWithButton(button, async function () {
      const answer = await api('POST', '/api/drive/lifecycle');
      let items = '';
      for (let i = 0; i < answer.states.length; i++) {
        const state = answer.states[i];
        items += `<li class="timeline-item">
          <span class="timeline-no">${String(i + 1).padStart(2, '0')}</span>
          <div>
            <div class="timeline-state">${esc(state.state)}</div>
            <div class="timeline-meaning">${esc(state.meaning)}</div>
          </div>
        </li>`;
      }
      document.getElementById('lifecycle-result').innerHTML = panel(
        'States seen, in order',
        plural(answer.states.length, 'state', 'states'),
        `<ol class="timeline">${items}</ol>`,
        { flush: true, note: 'A thread does not jump between states by itself; each move is caused by a call the demo makes.' }
      );
    });
  };
}
