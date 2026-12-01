// Screen 8: show the four placement reports (the same tables the text and CSV exports contain)
// and write files into the data folder.

let reportRequest = 0;
const report = { name: 'overall' };

const REPORTS = [
  { value: 'overall', label: 'Overall summary', note: 'The whole register at a glance.' },
  { value: 'branch', label: 'By branch', note: 'Headcount and CGPA, branch by branch.' },
  { value: 'eligible', label: 'Eligible list', note: 'Everyone who clears one company.' },
  { value: 'ranked', label: 'Ranked list', note: 'The same shortlist, in placement order.' },
];

async function showReports(screen) {
  const companies = await loadCompanies();
  const needsCompany = report.name === 'eligible' || report.name === 'ranked';

  let reportButtons = '';
  for (const choice of REPORTS) {
    reportButtons += `<button class="report-option" data-report="${choice.value}"
      aria-pressed="${report.name === choice.value}">${choice.label}</button>`;
  }

  screen.innerHTML = pageHead('Reports & exports', {
    kicker: '08 · Output',
    lede: 'Review placement summaries and shortlists. Export files are saved to the project’s data folder.',
    controls: needsCompany && companies.length ? companyPicker(companies) : '',
  }) + `<div class="toolbar">
      <div>
        <p class="control-label" style="margin-bottom:.4rem">Report</p>
        <div class="report-switch" role="group" aria-label="Report">${reportButtons}</div>
      </div>
    </div>
    <div class="columns report-layout">
      <div class="stack"><div id="report-table" role="region" aria-label="Report table"></div></div>
      <div class="stack">${exportPanel()}</div>
    </div>`;

  for (const button of screen.querySelectorAll('[data-report]')) {
    button.onclick = function () {
      report.name = button.dataset.report;
      run(function () {
        return showReports(screen);   // the company picker appears or disappears
      });
    };
  }
  onPick(screen, loadReport);
  for (const button of screen.querySelectorAll('[data-export]')) {
    button.onclick = function () {
      runWithButton(button, async function () {
        const answer = await api('POST', '/api/export', { what: button.dataset.export });
        let files = '';
        for (const file of answer.files) {
          files += `<li class="receipt-path">${esc(file)}</li>`;
        }
        document.getElementById('export-result').innerHTML = `<div class="receipt">
          <p class="receipt-title">${esc(answer.message)}</p>
          <p class="field-hint" style="margin-bottom:.4rem">Inside the data folder:</p>
          <ul class="receipt-paths">${files}</ul>
        </div>`;
      });
    };
  }
  if (needsCompany && companies.length === 0) {
    document.getElementById('report-table').innerHTML = panel('Report', 'No company',
      emptyState('There are no companies yet', 'This report is built for one company, so add a company before opening it.',
        '<a class="btn" href="#companies">Open the company register</a>'));
    return;
  }
  await loadReport();
}

function exportPanel() {
  const exports = [
    { what: 'reports', title: 'Every report', note: 'All four reports, as text and CSV, into data/reports.', button: 'Write the reports' },
    { what: 'students', title: 'Student register', note: 'All students as students-export.csv.', button: 'Export students' },
    { what: 'companies', title: 'Company register', note: 'All companies as companies-export.csv.', button: 'Export companies' },
    { what: 'audit', title: 'Audit log', note: 'A backup of the placement desk’s audit trail.', button: 'Back up audit log' },
  ];
  let items = '';
  for (const item of exports) {
    items += `<div class="export-item">
      <div>
        <h3 class="export-title">${item.title}</h3>
        <p class="export-note">${item.note}</p>
      </div>
      <button class="btn" data-export="${item.what}">${item.button}</button>
    </div>`;
  }
  return `<section class="panel">
    <header class="panel-head">
      <h2 class="panel-title">Export files</h2>
      <span class="panel-meta">written into the data folder</span>
    </header>
    <div class="export-list">${items}</div>
    <div class="panel-body" id="export-result"></div>
  </section>`;
}

async function loadReport() {
  const box = document.getElementById('report-table');
  if (!box) return;
  const request = ++reportRequest;
  const table = await api('GET', '/api/report', { name: report.name, companyId: remembered.companyId });
  let headings = '';
  for (const header of table.headers) {
    headings += `<th>${esc(header)}</th>`;
  }
  let rows = '';
  for (const row of table.rows) {
    rows += '<tr>';
    for (const cell of row) {
      rows += `<td>${esc(cell)}</td>`;
    }
    rows += '</tr>';
  }

  let body;
  if (table.rows.length === 0) {
    body = panel(esc(table.title), 'No rows',
      emptyState('This report has no rows yet', 'Import students and companies, or run a placement drive on the stored register, then return here.'));
  } else {
    const pairs = table.headers.length === 2 ? ' report-pairs' : '';
    body = panel(esc(table.title), plural(table.rows.length, 'row', 'rows'),
      `<div class="table-scroll${pairs}"><table class="ledger">
         <thead><tr>${headings}</tr></thead><tbody>${rows}</tbody>
       </table></div>`, { flush: true });
  }
  if (request !== reportRequest || !box.isConnected) return;
  box.innerHTML = body;
}
