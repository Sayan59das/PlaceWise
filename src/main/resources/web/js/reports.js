// Screen 8: show the four placement reports (the same tables the text and CSV exports contain)
// and write files into the data folder.

const report = { name: 'overall' };

async function showReports(screen) {
  const companies = await loadCompanies();
  const choices = [
    { value: 'overall', label: 'Overall placement summary' },
    { value: 'branch', label: 'Branch-wise summary' },
    { value: 'eligible', label: 'Eligible list of a company' },
    { value: 'ranked', label: 'Ranked list of a company' },
  ];
  let options = '';
  for (const choice of choices) {
    let selected = '';
    if (choice.value === report.name) {
      selected = 'selected';
    }
    options += `<option value="${choice.value}" ${selected}>${choice.label}</option>`;
  }
  const needsCompany = report.name === 'eligible' || report.name === 'ranked';
  screen.innerHTML = titleRow('Reports', `
      <label class="field">Report<select id="report-name">${options}</select></label>
      ${needsCompany && companies.length ? companyPicker(companies) : ''}`) + `
    <div id="report-table"></div>
    <h2 class="section-title">Export to files</h2>
    <div class="form-actions">
      <button class="btn primary" data-export="reports">Every report, as text and CSV</button>
      <button class="btn" data-export="students">All students as CSV</button>
      <button class="btn" data-export="companies">All companies as CSV</button>
      <button class="btn" data-export="audit">Back up the audit log</button>
    </div>
    <div id="export-result"></div>`;
  screen.querySelector('#report-name').onchange = function (event) {
    report.name = event.target.value;
    run(function () {
      return showReports(screen);   // the company picker appears or disappears
    });
  };
  onPick(screen, loadReport);
  for (const button of screen.querySelectorAll('[data-export]')) {
    button.onclick = function () {
      runWithButton(button, async function () {
        const answer = await api('POST', '/api/export', { what: button.dataset.export });
        const fileRows = [];
        for (const file of answer.files) {
          fileRows.push({ title: `<span class="path">${esc(file)}</span>` });
        }
        document.getElementById('export-result').innerHTML =
          tapeSide(esc(answer.message), 'in the data folder', fileRows, '');
      });
    };
  }
  if (needsCompany && companies.length === 0) {
    document.getElementById('report-table').innerHTML = '<p class="empty">There are no companies yet.</p>';
    return;
  }
  await loadReport();
}

async function loadReport() {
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

  let html;
  if (table.rows.length === 0) {
    html = `<h2>${esc(table.title)}</h2><p class="empty">This report has no rows yet.</p>`;
  } else {
    let wrapClass = 'table-wrap';
    if (table.headers.length <= 2) {
      wrapClass = 'table-wrap narrow';   // a two-column table stays narrow, so a label and its value stay close
    }
    html = `<div class="${wrapClass}"><table class="ruled report">
         <caption>${esc(table.title)}</caption>
         <thead><tr>${headings}</tr></thead><tbody>${rows}</tbody>
       </table></div>`;
  }
  document.getElementById('report-table').innerHTML = html;
}
