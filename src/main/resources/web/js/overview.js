// A snapshot of real records. Eligibility counts come from the Java checker.
async function showOverview(screen) {
  const [overview, companies] = await Promise.all([api('GET', '/api/overview'), loadCompanies()]);
  if (!screen.isConnected) return;
  const s = overview.summary;
  const companyStats = await loadCompanyStats(companies);
  if (!screen.isConnected) return;
  const stats = [
    { label: 'Total students', value: s.totalStudents, note: 'Across ' + plural(overview.branches.length, 'branch', 'branches'), icon: 'students', href: '#students' },
    { label: 'Recruiting companies', value: s.totalCompanies, note: plural(s.totalSeats, 'seat', 'seats') + ' available', icon: 'companies', href: '#companies' },
    { label: 'Eligible students', value: s.eligibleForAny, note: 'Match at least one company', icon: 'check', href: '#eligibility' },
    { label: 'Students placed', value: s.placedStudents, note: Number(s.placementPercent).toFixed(1) + '% of all students', icon: 'drive', href: '#reports' },
  ];
  const companyRows = companies.map(function (c, i) {
    return `<tr>
      <td><div class="company-cell"><span class="company-avatar tone-${i % 4}">${esc(initials(c.name))}</span><span><strong>${esc(c.name)}</strong><small>${esc(c.branches.length ? c.branchesLabel : 'All branches')}</small></span></div></td>
      <td class="num">${twoDecimals(c.minCgpa)}<span class="cell-caption">minimum</span></td>
      <td class="num"><span class="eligible-count">${companyStats[c.id].eligible}</span></td>
      <td class="num">${twoDecimals(c.packageLpa)}<span class="cell-caption">LPA</span></td>
      <td class="num">${c.seats}</td>
      <td class="actions"><button class="row-link" data-rank="${c.id}">View shortlist</button></td>
    </tr>`;
  }).join('');
  const companyTable = companies.length
    ? `<div class="table-scroll"><table class="ledger overview-table"><thead><tr><th>Company</th><th class="num">CGPA</th><th class="num">Eligible</th><th class="num">Package</th><th class="num">Seats</th><th><span class="sr">Actions</span></th></tr></thead><tbody>${companyRows}</tbody></table></div>`
    : emptyState('Your next recruiting partner goes here', 'Add a company and its requirements to start matching students.', '<a class="btn" href="#companies">Add a company</a>');
  const branchRows = overview.branches.map(function (b) {
    const percentage = Math.max(0, Math.min(100, Number(b.averageCgpa) * 10));
    return `<li class="branch-row"><div class="branch-heading"><span class="branch-name">${esc(b.branch)}</span><span class="branch-detail">${plural(b.count, 'student', 'students')}</span></div><div class="branch-figure">${twoDecimals(b.averageCgpa)}<span>avg. CGPA</span></div><div class="meter" aria-label="${esc(b.branch)} average CGPA: ${twoDecimals(b.averageCgpa)} out of 10"><span class="meter-fill" style="width:${percentage}%"></span></div></li>`;
  }).join('');
  const branches = branchRows ? '<ul class="branch-list">' + branchRows + '</ul>' : emptyState('No students yet', 'Branch averages will appear when you add students.');
  const setup = !s.totalStudents || !s.totalCompanies
    ? `<section class="setup-banner"><span class="setup-icon">${icon('upload')}</span><div><h2>A good place to start</h2><p>Load 50 students and 5 companies, or import your own CSV files.</p></div><div class="actions-row"><button class="btn primary" id="overview-samples">Load sample data</button><a class="btn" href="#import">Import CSV</a></div></section>` : '';
  const drive = s.applications > 0
    ? `<div class="drive-snapshot"><div><span class="snapshot-value">${s.applications}</span><span>Applications</span></div><div><span class="snapshot-value">${s.selected}</span><span>Selected</span></div><div><span class="snapshot-value">${s.waitlisted}</span><span>Waitlisted</span></div></div>`
    : `<div class="drive-empty">${icon('drive')}<div><h3>Ready when you are</h3><p>Run a placement drive to see applications and selections here.</p></div><a class="btn small" href="#drive">Configure drive</a></div>`;
  screen.innerHTML = pageHead('Your placement overview', {
    lede: 'Students, opportunities, and the next steps. All in one place.',
    controls: `<a class="btn" href="#students" data-add-student>${icon('plus')} Add student</a><a class="btn primary" href="#eligibility">${icon('check')} Check eligibility</a>`,
  }) + setup + statLedger(stats, 'Placement overview')
    + `<div class="overview-layout"><div class="overview-main">${panel('Recruiting companies', '<a class="text-link" href="#companies">View all companies</a>', companyTable, { flush: true })}
        ${panel('Placement activity', '<a class="text-link" href="#drive">Open placement drive</a>', drive, { flush: true })}</div>
      <aside class="overview-side">${panel('Students by branch', 'Average CGPA', branches, { flush: true })}
        <section class="next-step"><span class="eyebrow">Next step</span><h2>Find the right fit.</h2><p>See which companies a student qualifies for, with every requirement explained.</p><a class="btn" href="#eligibility">Check a student</a></section></aside></div>
    <div class="quick-links"><a href="#what-if">${icon('sliders')}<span><strong>Explore a what-if</strong><small>See what an improved CGPA could unlock</small></span></a><a href="#reports">${icon('reports')}<span><strong>Review your reports</strong><small>Summaries, shortlists, and CSV exports</small></span></a><a href="#import">${icon('upload')}<span><strong>Keep your records current</strong><small>Import students and companies from CSV</small></span></a></div>`;
  screen.querySelectorAll('[data-rank]').forEach(function (button) {
    button.onclick = function () { remembered.companyId = button.dataset.rank; location.hash = 'ranked'; };
  });
  screen.querySelector('[data-add-student]').onclick = function () { remembered.addStudent = true; };
  const sampleButton = screen.querySelector('#overview-samples');
  if (sampleButton) sampleButton.onclick = function () {
    runWithButton(sampleButton, async function () { await loadSampleData(); route(); });
  };
}
async function loadCompanyStats(companies) {
  const stats = {};
  await Promise.all(companies.map(async function (c) {
    const answer = await api('GET', '/api/ranked', { companyId: c.id, page: 1, pageSize: 1 });
    stats[c.id] = { eligible: answer.total };
  }));
  return stats;
}
