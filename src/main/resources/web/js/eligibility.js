// Screen 3: one student against every company, or every student against one company.
// The result is a decision sheet: what cleared, what did not, and the exact gap in red.

let eligibilityMode = 'student';
let eligibilityRequest = 0;

async function showEligibility(screen) {
  const students = await loadStudents();
  const companies = await loadCompanies();
  if (students.length === 0 || companies.length === 0) {
    needData(screen, 'Eligibility check', 'The checker needs both a candidate register and a company file to reach a verdict.');
    return;
  }
  const picker = eligibilityMode === 'student' ? studentPicker(students) : companyPicker(companies);
  screen.innerHTML = pageHead('Eligibility check', {
    kicker: '03 · Decisions',
    lede: 'Check students against company requirements and see exactly what qualifies or falls short.',
    controls: `<div class="segmented" role="group" aria-label="Check against">
        <button class="btn" data-mode="student" aria-pressed="${eligibilityMode === 'student'}">One candidate</button>
        <button class="btn" data-mode="company" aria-pressed="${eligibilityMode === 'company'}">One company</button>
      </div>
      ${picker}`,
  }) + '<div id="eligibility-result" role="region" aria-label="Eligibility result"></div>';
  for (const button of screen.querySelectorAll('[data-mode]')) {
    button.onclick = function () {
      eligibilityMode = button.dataset.mode;
      run(function () {
        return showEligibility(screen);
      });
    };
  }
  onPick(screen, checkEligibility);
  await checkEligibility();
}

async function checkEligibility() {
  const box = document.getElementById('eligibility-result');
  const request = ++eligibilityRequest;
  if (eligibilityMode === 'student') {
    const answer = await api('GET', '/api/eligibility/student', { rollNo: remembered.rollNo });
    if (request !== eligibilityRequest || !box.isConnected) return;
    box.innerHTML = studentDecision(answer);
  } else {
    const answer = await api('GET', '/api/eligibility/company', { companyId: remembered.companyId });
    if (request !== eligibilityRequest || !box.isConnected) return;
    box.innerHTML = companyDecision(answer);
  }
}

// ---------- One candidate against the company file ----------

function studentDecision(answer) {
  const rows = answer.rows;
  const cleared = [];
  const blocked = [];
  for (const row of rows) {
    if (row.eligible) {
      cleared.push(companyRow(row));
    } else {
      blocked.push(companyRow(row));
    }
  }
  let stampText = 'No eligible companies';
  let stampKind = 'bad';
  if (cleared.length === rows.length && rows.length > 0) {
    stampText = 'Eligible for every company';
    stampKind = 'ok';
  } else if (cleared.length > 0) {
    stampText = cleared.length + ' of ' + rows.length + ' cleared';
    stampKind = 'neutral';
  }
  const rejectionLink = blocked.length > 0
    ? '<a class="btn" href="#why-not">Explain the rejections</a>'
    : '';
  return studentFile(answer.student, stamp(stampText, stampKind))
    + `<p class="verdict-summary">Eligible for <b>${cleared.length}</b> of ${plural(rows.length, 'company', 'companies')}.
       ${blocked.length > 0
        ? `The other ${plural(blocked.length, 'company', 'companies')} name their gap below.`
        : 'Every stored requirement is met.'}</p>
      ${twoSides(cleared, blocked, 'company', 'companies')}
      <div class="actions-row">${rejectionLink}<a class="btn" href="#what-if">Try a change in the simulator</a></div>`;
}

// A company row: its criteria (a failed one struck through in red) and, on the right,
// the package if eligible or the exact gap if not.
function companyRow(row) {
  const c = row.company;
  return {
    title: esc(c.name),
    detail: joinFacts([
      mark('min CGPA ' + twoDecimals(c.minCgpa), row.cgpaFails),
      mark('max ' + plural(c.maxBacklogs, 'backlog', 'backlogs'), row.backlogsFail),
      mark(c.branches.length ? esc(c.branchesLabel) : 'all branches', row.branchFails),
    ]),
    figure: row.eligible ? twoDecimals(c.packageLpa) + ' LPA' : '',
    gap: row.eligible ? '' : esc(row.remark),
    pencil: !row.eligible,
  };
}

// ---------- One company against the candidate register ----------

function companyDecision(answer) {
  const rows = answer.rows;
  const cleared = [];
  const blocked = [];
  for (const row of rows) {
    if (row.eligible) {
      cleared.push(studentRow(row));
    } else {
      blocked.push(studentRow(row));
    }
  }
  let stampText = 'No candidates cleared';
  let stampKind = 'bad';
  if (cleared.length === rows.length && rows.length > 0) {
    stampText = 'Every candidate cleared';
    stampKind = 'ok';
  } else if (cleared.length > 0) {
    stampText = cleared.length + ' of ' + rows.length + ' cleared';
    stampKind = 'neutral';
  }
  return companyFile(answer.company, stamp(stampText, stampKind), [
    { label: 'Eligible candidates', value: cleared.length + ' of ' + rows.length },
  ])
    + `<p class="verdict-summary"><b>${cleared.length}</b> of ${plural(rows.length, 'candidate', 'candidates')}
       meet every criterion. ${blocked.length > 0 ? 'The shortfall for each blocked candidate is written below.' : ''}</p>
      ${twoSides(cleared, blocked, 'candidate', 'candidates')}
      <div class="actions-row"><a class="btn primary" href="#ranked">Open the ranked list</a></div>`;
}

// A student row: their figures (a failing one struck through in red) and, on the right,
// the CGPA if eligible or the exact gap if not.
function studentRow(row) {
  const s = row.student;
  return {
    title: esc(s.name),
    detail: joinFacts([
      esc(s.rollNo),
      mark(esc(s.branch), row.branchFails),
      mark('CGPA ' + twoDecimals(s.cgpa), row.cgpaFails),
      mark(plural(s.activeBacklogs, 'backlog', 'backlogs'), row.backlogsFail),
    ]),
    figure: row.eligible ? twoDecimals(s.cgpa) : '',
    gap: row.eligible ? '' : esc(row.remark),
    pencil: !row.eligible,
  };
}

function twoSides(cleared, blocked, one, many) {
  return `<div class="verdict-grid">
      ${verdictPanel('clear', 'Eligible', plural(cleared.length, one, many), cleared,
        `No ${one} cleared every requirement.`)}
      ${verdictPanel('blocked', 'Not eligible', plural(blocked.length, one, many), blocked,
        `No ${one} was blocked.`)}
    </div>`;
}
