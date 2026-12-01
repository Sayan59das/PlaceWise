// Screen 4: the eligible students of a company, ranked (higher CGPA, then fewer backlogs, then name),
// with branch and minimum-CGPA filters, and page by page (page 1 with size 5 is the "top 5").

let rankedRequest = 0;
const rankedFilter = { branch: '', minCgpa: '', pageSize: '10', page: 1 };

async function showRanked(screen) {
  const students = await loadStudents();
  const companies = await loadCompanies();
  if (students.length === 0 || companies.length === 0) {
    needData(screen, 'Ranked list', 'The ranked list needs candidates and at least one company with seats to rank them against.');
    return;
  }
  // every branch once, in alphabetical order
  const branches = [];
  for (const s of students) {
    if (!branches.includes(s.branch)) {
      branches.push(s.branch);
    }
  }
  branches.sort();
  let branchOptions = '<option value="">Any branch</option>';
  for (const b of branches) {
    let selected = '';
    if (b === rankedFilter.branch) {
      selected = 'selected';
    }
    branchOptions += `<option ${selected}>${esc(b)}</option>`;
  }
  let sizeOptions = '';
  for (const n of ['5', '10', '25', '50']) {
    let selected = '';
    if (n === rankedFilter.pageSize) {
      selected = 'selected';
    }
    sizeOptions += `<option ${selected}>${n}</option>`;
  }
  screen.innerHTML = pageHead('Ranked list', {
    kicker: '04 · Decisions',
    lede: 'Eligible students ranked by CGPA, then fewer backlogs, then name. Filter to refine the shortlist.',
    controls: `${companyPicker(companies)}
      ${control('Branch', `<select id="ranked-branch">${branchOptions}</select>`)}
      ${control('Minimum CGPA', `<input id="ranked-cgpa" type="number" min="0" max="10" step="0.01" inputmode="decimal" value="${esc(rankedFilter.minCgpa)}" placeholder="any" autocomplete="off">`)}
      ${control('Per page', `<select id="ranked-size">${sizeOptions}</select>`)}`,
  }) + '<div id="ranked-result" role="region" aria-label="Ranked candidates"></div>';

  // any change of company or filter starts again at page 1
  onPick(screen, function () {
    rankedFilter.page = 1;
    return loadRanked();
  });
  screen.querySelector('#ranked-branch').onchange = function (event) {
    rankedFilter.branch = event.target.value;
    rankedFilter.page = 1;
    run(loadRanked);
  };
  screen.querySelector('#ranked-cgpa').onchange = function (event) {
    rankedFilter.minCgpa = event.target.value;
    rankedFilter.page = 1;
    run(loadRanked);
  };
  screen.querySelector('#ranked-size').onchange = function (event) {
    rankedFilter.pageSize = event.target.value;
    rankedFilter.page = 1;
    run(loadRanked);
  };
  await loadRanked();
}

async function loadRanked() {
  const box = document.getElementById('ranked-result');
  if (!box) return;
  const request = ++rankedRequest;
  const answer = await api('GET', '/api/ranked', {
    companyId: remembered.companyId, branch: rankedFilter.branch, minCgpa: rankedFilter.minCgpa,
    page: rankedFilter.page, pageSize: rankedFilter.pageSize,
  });
  const pages = Math.max(1, Math.ceil(answer.total / answer.pageSize));
  const first = answer.total === 0 ? 0 : (answer.page - 1) * answer.pageSize + 1;
  const last = Math.min(answer.page * answer.pageSize, answer.total);
  if (request !== rankedRequest || !box.isConnected) return;

  if (answer.total === 0) {
    box.innerHTML = companyFile(answer.company)
      + panel('Ranked list', '0 eligible', emptyState(
        'No candidate clears this filter',
        'No eligible candidate matches the branch and minimum CGPA currently set. Widen the filter to see the company’s full shortlist.',
        '<button class="btn" id="ranked-clear">Clear branch and CGPA filters</button>'
      ));
    box.querySelector('#ranked-clear').onclick = function () {
      rankedFilter.branch = '';
      rankedFilter.minCgpa = '';
      rankedFilter.page = 1;
      run(function () {
        return showRanked(document.getElementById('screen'));
      });
    };
    return;
  }

  let rows = '';
  for (const s of answer.students) {
    let top = '';
    if (s.rank <= 3) {
      top = ' top';
    }
    rows += `<li class="rank-row${top}" style="--i:${s.rank - first}">
      <span class="rank-no">${String(s.rank).padStart(2, '0')}</span>
      <div>
        <div class="rank-name">${esc(s.name)}</div>
        <div class="rank-detail">${esc(s.rollNo)} · ${esc(s.branch)} · ${plural(s.activeBacklogs, 'backlog', 'backlogs')}</div>
      </div>
      <div class="rank-right">
        <div class="rank-cgpa">${twoDecimals(s.cgpa)}</div>
        <span class="rank-label">CGPA</span>
      </div>
    </li>`;
  }

  const filterParts = [];
  if (rankedFilter.branch) {
    filterParts.push('branch ' + esc(rankedFilter.branch));
  }
  if (rankedFilter.minCgpa) {
    filterParts.push('CGPA at least ' + esc(rankedFilter.minCgpa));
  }
  const filterText = filterParts.length > 0 ? ' · filtered by ' + filterParts.join(', ') : '';

  box.innerHTML = companyFile(answer.company, stamp(plural(answer.total, 'eligible', 'eligible'), 'ok'))
    + `<section class="panel">
        <header class="panel-head">
          <h2 class="panel-title">Shortlist, best first</h2>
          <span class="panel-meta">showing ${first}–${last} of ${answer.total}${filterText}</span>
        </header>
        <ol class="rank-list">${rows}</ol>
        <div class="actions-row" style="margin:0;padding:.8rem 1.15rem;border-top:1px solid var(--rule);justify-content:space-between">
          <span class="count" style="margin:0">Page ${answer.page} of ${pages}</span>
          <span class="toolbar-actions">
            <button class="btn" id="ranked-prev" ${answer.page <= 1 ? 'disabled' : ''}>Previous page</button>
            <button class="btn" id="ranked-next" ${answer.page >= pages ? 'disabled' : ''}>Next page</button>
          </span>
        </div>
      </section>`;
  box.querySelector('#ranked-prev').onclick = function () {
    rankedFilter.page--;
    run(loadRanked);
  };
  box.querySelector('#ranked-next').onclick = function () {
    rankedFilter.page++;
    run(loadRanked);
  };
}
