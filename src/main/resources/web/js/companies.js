// Screen 2: add, update, delete and list companies and their criteria (CompanyValidator checks them).

async function showCompanies(screen) {
  screen.innerHTML = pageHead('Companies', {
    kicker: '02 · Records',
    lede: 'Recruiting partners, available seats, and the requirements students need to meet.',
    controls: '<button class="btn primary" id="company-add">Add a company</button>',
  }) + '<div id="company-table"></div>';
  screen.querySelector('#company-add').onclick = function () {
    openCompanyForm(null);
  };
  await loadCompanyTable();
}

async function loadCompanyTable() {
  const companies = await loadCompanies();
  const box = document.getElementById('company-table');
  if (companies.length === 0) {
    box.innerHTML = panel('Company register', '0 records', emptyState(
      'No companies on file',
      'A company carries the minimum CGPA, backlog limit, allowed branches, package and seat count used by every decision on the desk.',
      '<button class="btn primary" id="company-empty-add">Add the first company</button><a class="btn" href="#import">Import a CSV</a>'
    ));
    box.querySelector('#company-empty-add').onclick = function () {
      openCompanyForm(null);
    };
    return;
  }

  let rows = '';
  for (const c of companies) {
    let branches = '<span class="chip">All branches</span>';
    if (c.branches.length > 0) {
      branches = c.branches.map(function (branch) {
        return `<span class="chip">${esc(branch)}</span>`;
      }).join(' ');
    }
    rows += `
    <tr>
      <td class="num">${c.id}</td>
      <td class="nowrap">${esc(c.name)}</td>
      <td class="num">${twoDecimals(c.minCgpa)}</td>
      <td class="num">${c.maxBacklogs}</td>
      <td>${branches}</td>
      <td class="num">${twoDecimals(c.packageLpa)}</td>
      <td class="num">${c.seats}</td>
      <td class="actions"><span class="row-actions">
        <button class="row-link" data-rank="${c.id}">Rank</button>
        <button class="row-link" data-edit="${c.id}">Edit</button>
        <button class="row-link danger" data-delete="${c.id}">Delete</button>
      </span></td>
    </tr>`;
  }

  box.innerHTML = `<p class="count">${plural(companies.length, 'company', 'companies')}
      · ${plural(totalSeats(companies), 'seat', 'seats')} on offer</p>
    <div class="table-scroll"><table class="ledger">
      <thead><tr><th class="num">Id</th><th>Company</th><th class="num">Min CGPA</th><th class="num">Max backlogs</th>
        <th>Branches</th><th class="num">LPA</th><th class="num">Seats</th><th><span class="sr">Actions</span></th></tr></thead>
      <tbody>${rows}</tbody>
    </table></div>`;

  for (const button of box.querySelectorAll('[data-edit]')) {
    button.onclick = function () {
      openCompanyForm(findCompany(companies, button.dataset.edit));
    };
  }
  for (const button of box.querySelectorAll('[data-delete]')) {
    button.onclick = function () {
      confirmThen(button, function () {
        return deleteCompany(button.dataset.delete);
      });
    };
  }
  for (const button of box.querySelectorAll('[data-rank]')) {
    button.onclick = function () {
      remembered.companyId = String(button.dataset.rank);
      location.hash = 'ranked';
    };
  }
}

function totalSeats(companies) {
  let total = 0;
  for (const c of companies) {
    total += c.seats;
  }
  return total;
}

// The company with this id (the id arrives as text from the button), or null.
function findCompany(companies, id) {
  for (const c of companies) {
    if (String(c.id) === id) {
      return c;
    }
  }
  return null;
}

function openCompanyForm(company) {
  const existing = document.getElementById('company-form') || document.createElement('form');
  // c holds the text shown in the form fields: empty ones to add, filled in ones to update
  let c = { id: '', name: '', minCgpa: '', maxBacklogs: '0', branches: '', packageLpa: '', seats: '' };
  if (company) {
    c = {
      id: company.id,
      name: company.name,
      minCgpa: twoDecimals(company.minCgpa),
      maxBacklogs: company.maxBacklogs,
      branches: company.branches.join(', '),
      packageLpa: twoDecimals(company.packageLpa),
      seats: company.seats,
    };
  }
  existing.id = 'company-form';
  existing.className = 'panel form-panel form-grid';
  existing.innerHTML = `
    <h2>${company ? 'Update ' + esc(c.name) : 'Add a company'}</h2>
    <p class="form-note wide">${company
      ? 'Changes apply to every future check. The company id stays the same.'
      : 'One record per recruiting company. The criteria below are the only eligibility test applied.'}</p>
    <input type="hidden" name="id" value="${esc(c.id)}">
    <p class="form-section">Company and offer</p>
    <label class="field">Company name<input name="name" required value="${esc(c.name)}" autocomplete="off"></label>
    <label class="field">Package (LPA)<input name="packageLpa" type="number" required min="0" step="0.01" inputmode="decimal" value="${esc(c.packageLpa)}"></label>
    <label class="field">Seats<input name="seats" type="number" required min="0" step="1" inputmode="numeric" value="${esc(c.seats)}"></label>
    <p class="form-section">Eligibility criteria</p>
    <label class="field">Minimum CGPA<input name="minCgpa" type="number" required min="0" max="10" step="0.01" inputmode="decimal" value="${esc(c.minCgpa)}"></label>
    <label class="field">Max active backlogs<input name="maxBacklogs" type="number" required min="0" step="1" inputmode="numeric" value="${esc(c.maxBacklogs)}"></label>
    <label class="field wide">Allowed branches<input name="branches" value="${esc(c.branches)}" placeholder="blank = all branches" autocomplete="off">
      <span class="field-hint">Separate with commas, semicolons or spaces: CSE, IT. Leave blank for every branch.</span></label>
    <div class="form-actions">
      <button class="btn primary" type="submit">${company ? 'Save changes' : 'Add company'}</button>
      <button class="btn" type="button" id="company-cancel">Cancel</button>
    </div>`;
  showRecordForm(existing);
  existing.querySelector('input[name="name"]').focus();
  existing.querySelector('#company-cancel').onclick = function () {
    closeRecordForm();
  };
  existing.onsubmit = function (event) {
    event.preventDefault();
    const submit = existing.querySelector('[type="submit"]');
    runWithButton(submit, async function () {
      const path = company ? '/api/companies/update' : '/api/companies/add';
      const answer = await api('POST', path, new FormData(existing));
      showMessage(answer.message);
      if (existing.isConnected) closeRecordForm();
      await loadCompanyTable();
    });
  };
}

async function deleteCompany(id) {
  const answer = await api('POST', '/api/companies/delete', { id: id });
  showMessage(answer.message);
  await loadCompanyTable();
}
