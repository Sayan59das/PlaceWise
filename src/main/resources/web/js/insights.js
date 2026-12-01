// Screens 5 and 6: "why is this student not eligible?" and the what-if simulator.
// Every sentence and number here comes from the Java side (WhyNotEligibleExplainer, WhatIfSimulator).

// ---------- Screen 5: why not eligible ----------

async function showWhyNot(screen) {
  const students = await loadStudents();
  const companies = await loadCompanies();
  if (students.length === 0 || companies.length === 0) {
    needData(screen, 'Why not eligible', 'The rejection note can only be written once candidates and companies are on file.');
    return;
  }
  screen.innerHTML = pageHead('Eligibility gaps', {
    kicker: '05 · Decisions',
    lede: 'Understand which requirements a student needs to meet for each company.',
    controls: studentPicker(students),
  }) + '<div id="why-result" role="region" aria-label="Rejection note"></div>';
  onPick(screen, explainStudent);
  await explainStudent();
}

async function explainStudent() {
  const answer = await api('GET', '/api/explain', { rollNo: remembered.rollNo });
  const rejections = answer.rejections;
  const eligibleCount = answer.companies - rejections.length;

  let stampText = 'Blocked everywhere';
  let stampKind = 'bad';
  if (rejections.length === 0) {
    stampText = 'No rejections';
    stampKind = 'ok';
  } else if (eligibleCount > 0) {
    stampText = eligibleCount + ' of ' + answer.companies + ' open';
    stampKind = 'neutral';
  }

  let body;
  let summary;
  if (rejections.length === 0) {
    summary = `Every requirement is met at all ${plural(answer.companies, 'company', 'companies')}.`;
    body = panel('Rejection note', 'None', emptyState(
      `No company rejects ${esc(firstName(answer.student.name))}`,
      `All ${plural(answer.companies, 'company', 'companies')} on file are open to this candidate. The ranked lists show where the candidate sits in each queue.`,
      '<a class="btn primary" href="#ranked">Open the ranked lists</a><a class="btn" href="#what-if">Test an improvement</a>'
    ));
  } else {
    const rejectLine = rejections.length === 1
      ? 'One company rejects this file.'
      : `${rejections.length} companies reject this file.`;
    summary = `Eligible for <b>${eligibleCount}</b> of ${plural(answer.companies, 'company', 'companies')}. ${rejectLine} Each shortfall is written below.`;
    body = rejectionPanel(rejections);
  }

  document.getElementById('why-result').innerHTML = studentFile(answer.student, stamp(stampText, stampKind))
    + `<p class="verdict-summary">${summary}</p>`
    + body;
}

function firstName(name) {
  return String(name).split(' ')[0];
}

function rejectionPanel(rejections) {
  let items = '';
  for (const r of rejections) {
    const c = r.company;
    const criteria = joinFacts([
      mark('min CGPA ' + twoDecimals(c.minCgpa), Number(r.cgpaShortfall) > 0),
      mark('max ' + plural(c.maxBacklogs, 'backlog', 'backlogs'), r.backlogExcess > 0),
      mark(c.branches.length ? esc(c.branchesLabel) : 'all branches', r.branchBlocked),
    ]);
    let needs = '';
    for (const need of r.needs) {
      needs += `<span class="need-chip">${esc(need)}</span>`;
    }
    if (r.branchBlocked) {
      needs += `<span class="need-chip">branch: one of ${esc(r.company.branchesLabel)}</span>`;
    }
    if (needs === '') {
      needs = '<span class="need-chip muted">No change would clear this rule</span>';
    }
    items += `<article class="gap-item">
      <div class="gap-head">
        <h3 class="gap-company">${esc(c.name)}</h3>
        <span class="gap-sentence">${esc(r.summary)}</span>
      </div>
      <p class="gap-criteria">${criteria}</p>
      <div class="gap-needs">
        <span class="needs-label">Still needs</span>
        ${needs}
      </div>
    </article>`;
  }
  return `<section class="panel">
    <header class="panel-head">
      <h2 class="panel-title">Where the file falls short</h2>
      <span class="panel-meta">${plural(rejections.length, 'company', 'companies')}</span>
    </header>
    <div class="gap-list">${items}</div>
    <div class="panel-foot">
      <span class="panel-foot-note">The same rules drive the simulator, so a change here is judged exactly as it would be in a real check.</span>
      <a class="btn" href="#what-if">Open the what-if simulator</a>
    </div>
  </section>`;
}

// ---------- Screen 6: what-if simulator ----------

const whatIf = { increase: 0, cleared: 0 };
let whatIfRequest = 0;   // counts requests, so an old answer can never overwrite a newer one

async function showWhatIf(screen) {
  const students = await loadStudents();
  const companies = await loadCompanies();
  if (students.length === 0 || companies.length === 0) {
    needData(screen, 'What-if simulator', 'The simulator needs candidates and companies to compare a before and an after.');
    return;
  }
  screen.innerHTML = pageHead('What-if simulator', {
    kicker: '06 · Decisions',
    lede: 'Explore how a higher CGPA or fewer backlogs changes eligibility. Student records stay unchanged.',
    controls: studentPicker(students),
  }) + `
    <section class="panel">
      <header class="panel-head">
        <h2 class="panel-title">Scenario</h2>
        <span class="panel-meta">the record stays unchanged</span>
      </header>
      <div class="panel-body">
        <div class="range-block">
          <div class="range-row">
            <div class="range-head">
              <label class="control-label" for="increase">CGPA increase</label>
              <output class="range-value" id="increase-out" for="increase"></output>
            </div>
            <input id="increase" type="range" min="0" max="2" step="0.05" value="${whatIf.increase}">
            <div class="range-scale"><span>no change</span><span>+2.00</span></div>
          </div>
          <div class="range-row">
            <div class="range-head">
              <label class="control-label" for="cleared">Backlogs cleared</label>
              <output class="range-value" id="cleared-out" for="cleared"></output>
            </div>
            <input id="cleared" type="range" min="0" max="5" step="1" value="${whatIf.cleared}">
            <div class="range-scale"><span>none</span><span>5 cleared</span></div>
          </div>
        </div>
        <div class="actions-row">
          <button class="btn" id="what-if-reset">Reset scenario</button>
          <span class="field-hint">Every company is judged again as a slider moves.</span>
        </div>
      </div>
    </section>
    <div id="whatif-result" role="region" aria-label="What-if result"></div>`;

  const increase = screen.querySelector('#increase');
  const cleared = screen.querySelector('#cleared');
  function showValues() {
    screen.querySelector('#increase-out').textContent = '+' + twoDecimals(whatIf.increase);
    screen.querySelector('#cleared-out').textContent = whatIf.cleared;
  }
  // while a slider moves the rows change in place, without the row animation
  const updateScenario = debounce(function () { run(function () { return simulate(false); }); }, 90);
  increase.oninput = function () {
    whatIf.increase = Number(increase.value);
    showValues();
    whatIfRequest++;
    updateScenario();
  };
  cleared.oninput = function () {
    whatIf.cleared = Number(cleared.value);
    showValues();
    whatIfRequest++;
    updateScenario();
  };
  screen.querySelector('#what-if-reset').onclick = function () {
    whatIf.increase = 0;
    whatIf.cleared = 0;
    increase.value = 0;
    cleared.value = 0;
    showValues();
    run(function () {
      return simulate(true);
    });
  };
  showValues();
  onPick(screen, simulate);
  await simulate();
}

async function simulate(animate = true) {
  const box = document.getElementById('whatif-result');
  if (!box) return;
  const request = ++whatIfRequest;
  const answer = await api('GET', '/api/what-if', {
    rollNo: remembered.rollNo, cgpaIncrease: twoDecimals(whatIf.increase), backlogsCleared: whatIf.cleared,
  });
  if (request !== whatIfRequest || !box.isConnected) {
    return;   // the slider moved again while this answer was on its way
  }
  const before = answer.student;
  const after = answer.scenario;
  const available = [];   // newly unlocked companies first, then the ones that were eligible already
  for (const name of answer.newlyUnlocked) {
    available.push({ title: esc(name), tag: '<span class="tag new">Unlocked</span>', figure: '' });
  }
  for (const name of answer.alreadyEligible) {
    available.push({ title: esc(name), tag: '<span class="tag muted">Already clear</span>', figure: '' });
  }
  const blocked = [];
  for (const name of answer.stillBlocked) {
    blocked.push({ title: esc(name), figure: 'Still blocked', pencil: true });
  }
  const cohort = [];   // how many students would newly qualify, per company
  for (const company in answer.cohortUnlocks) {
    const count = answer.cohortUnlocks[company];
    cohort.push({
      title: esc(company),
      figure: plural(count, 'more candidate', 'more candidates'),
      pencil: count === 0,
    });
  }
  box.classList.toggle('no-motion', !animate);
  const unlockText = answer.newlyUnlocked.length === 0
    ? 'No company unlocks.'
    : `${plural(answer.newlyUnlocked.length, 'company unlocks', 'companies unlock')}.`;
  box.innerHTML = studentFile(before, stamp(
    answer.newlyUnlocked.length > 0 ? answer.newlyUnlocked.length + ' new' : 'No change',
    answer.newlyUnlocked.length > 0 ? 'ok' : 'neutral'
  ))
    + `<p class="verdict-summary">If CGPA becomes <b>${twoDecimals(after.cgpa)}</b> and backlogs become
         <b>${after.activeBacklogs}</b>: ${unlockText}</p>
       <div class="verdict-grid">
         ${verdictPanel('clear', 'Available after the change', plural(available.length, 'company', 'companies'), available,
           'Still no company on this scenario.')}
         ${verdictPanel('blocked', 'Still blocked', plural(blocked.length, 'company', 'companies'), blocked,
           'None: the candidate is clear everywhere.')}
       </div>`
    + panel('If every candidate improved the same way', 'newly eligible, by company',
      rowList(cohort, 'No company on file.'),
      { flush: true, note: 'This does not change any stored record. It is the same hypothetical applied to the whole register.' });
}
