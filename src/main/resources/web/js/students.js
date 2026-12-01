// Screen 1: add, update, delete, search and sort students. The Java side checks every value
// (StudentValidator), so a mistake comes back as a message listing every problem at once.

let studentSort = 'ROLL_NO';
let studentTableRequest = 0;

// sort = the sort key the server understands, label = the column heading, type = 'num' for right-aligned numbers
const STUDENT_COLUMNS = [
  { sort: 'ROLL_NO', label: 'Roll no', type: '' },
  { sort: 'NAME', label: 'Name', type: '' },
  { sort: 'BRANCH', label: 'Branch', type: '' },
  { sort: 'SEMESTER', label: 'Sem', type: 'num' },
  { sort: 'CGPA', label: 'CGPA', type: 'num' },
  { sort: 'BACKLOGS', label: 'Backlogs', type: 'num' },
];

async function showStudents(screen) {
  screen.innerHTML = pageHead('Students', {
    kicker: '01 · Records',
    lede: 'Manage academic records and check each student’s placement eligibility.',
    controls: `${control('Search by name', '<input id="student-search" type="search" placeholder="Search student names…" autocomplete="off">')}
      <button class="btn primary" id="student-add">Add a student</button>`,
  }) + '<div id="student-table"></div>';

  const search = screen.querySelector('#student-search');
  search.oninput = debounce(function () {
    run(loadStudentTable);
  }, 220);
  screen.querySelector('#student-add').onclick = function () {
    openStudentForm(null);
  };
  await loadStudentTable();
  if (remembered.addStudent && screen.isConnected) {
    remembered.addStudent = false;
    openStudentForm(null);
  }
}

async function loadStudentTable() {
  const searchField = document.getElementById('student-search');
  if (!searchField) return;
  const search = searchField.value;
  const box = document.getElementById('student-table');
  const request = ++studentTableRequest;
  const answer = await api('GET', '/api/students', { sort: studentSort, search: search });
  const students = answer.students;
  if (request !== studentTableRequest || !box.isConnected) return;
  if (students.length === 0) {
    box.innerHTML = panel('Candidate register', '0 records', emptyState(
      search ? `No candidate matches “${esc(search)}”` : 'No candidates on file',
      search
        ? 'The search looks at names only. Clear the box to see the whole register.'
        : 'Add a student by hand, or bring in a CSV from the import screen.',
      search
        ? '<button class="btn" id="student-clear">Clear the search</button>'
        : '<button class="btn primary" id="student-empty-add">Add the first student</button><a class="btn" href="#import">Import a CSV</a>'
    ));
    const clear = box.querySelector('#student-clear');
    if (clear) {
      clear.onclick = function () {
        document.getElementById('student-search').value = '';
        run(loadStudentTable);
      };
    }
    const add = box.querySelector('#student-empty-add');
    if (add) {
      add.onclick = function () {
        openStudentForm(null);
      };
    }
    return;
  }

  let headings = '';
  for (const column of STUDENT_COLUMNS) {
    // CGPA sorts highest first; every other column sorts A to Z / smallest first
    let order = 'none';
    if (column.sort === studentSort) {
      order = 'ascending';
      if (column.sort === 'CGPA') {
        order = 'descending';
      }
    }
    let arrow = '';
    if (order === 'ascending') {
      arrow = ' ↑';
    } else if (order === 'descending') {
      arrow = ' ↓';
    }
    headings += `<th class="${column.type}" aria-sort="${order}"><button data-sort="${column.sort}">${column.label}${arrow}</button></th>`;
  }

  let rows = '';
  for (const s of students) {
    rows += `
    <tr>
      <td class="id">${esc(s.rollNo)}</td>
      <td class="nowrap">${esc(s.name)}</td>
      <td>${esc(s.branch)}</td>
      <td class="num">${s.semester}</td>
      <td class="num">${twoDecimals(s.cgpa)}</td>
      <td class="num">${s.activeBacklogs}</td>
      <td class="soft"><span class="email" title="${esc(s.email || '')}">${esc(s.email || '—')}</span></td>
      <td class="actions"><span class="row-actions">
        <button class="row-link" data-check="${esc(s.rollNo)}">Check</button>
        <button class="row-link" data-edit="${esc(s.rollNo)}">Edit</button>
        <button class="row-link danger" data-delete="${esc(s.rollNo)}">Delete</button>
      </span></td>
    </tr>`;
  }

  const sortLabel = headingOf(studentSort);
  box.innerHTML = `<p class="count">${plural(students.length, 'candidate', 'candidates')}${search ? ' matching the search' : ''}
      · sorted by ${sortLabel.toLowerCase()} · click a heading to sort</p>
    <div class="table-scroll"><table class="ledger">
      <thead><tr>${headings}<th>Email</th><th><span class="sr">Actions</span></th></tr></thead>
      <tbody>${rows}</tbody>
    </table></div>`;

  for (const button of box.querySelectorAll('[data-sort]')) {
    button.onclick = function () {
      studentSort = button.dataset.sort;
      run(loadStudentTable);
    };
  }
  for (const button of box.querySelectorAll('[data-edit]')) {
    button.onclick = function () {
      openStudentForm(findStudent(students, button.dataset.edit));
    };
  }
  for (const button of box.querySelectorAll('[data-delete]')) {
    button.onclick = function () {
      confirmThen(button, function () {
        return deleteStudent(button.dataset.delete);
      });
    };
  }
  for (const button of box.querySelectorAll('[data-check]')) {
    button.onclick = function () {
      remembered.rollNo = button.dataset.check;
      location.hash = 'eligibility';
    };
  }
}

function headingOf(sortKey) {
  for (const column of STUDENT_COLUMNS) {
    if (column.sort === sortKey) {
      return column.label;
    }
  }
  return sortKey;
}

// The student with this roll number, or null.
function findStudent(students, rollNo) {
  for (const s of students) {
    if (s.rollNo === rollNo) {
      return s;
    }
  }
  return null;
}

// Opens the form above the table: empty to add, filled in to update (the roll number cannot change).
function openStudentForm(student) {
  const form = document.getElementById('student-form');
  const s = student || { rollNo: '', name: '', branch: '', semester: '', cgpa: '', activeBacklogs: '0', email: '' };
  const existing = form || document.createElement('form');
  existing.id = 'student-form';
  existing.className = 'panel form-panel form-grid';
  existing.innerHTML = `
    <h2>${student ? 'Update ' + esc(s.rollNo) : 'Add a student'}</h2>
    <p class="form-note wide">${student
      ? 'The roll number identifies the record and cannot be changed. Every other field can be corrected.'
      : 'The register keeps the candidate’s current academic record.'}</p>
    <p class="form-section">Identity</p>
    <label class="field">Roll number<input name="rollNo" required value="${esc(s.rollNo)}" ${student ? 'readonly' : ''} autocomplete="off"></label>
    <label class="field">Name<input name="name" required value="${esc(s.name)}" autocomplete="off"></label>
    <label class="field">Branch<input name="branch" required value="${esc(s.branch)}" placeholder="e.g. CSE" autocomplete="off"></label>
    <p class="form-section">Academic record</p>
    <label class="field">Semester (1–8)<input name="semester" type="number" required min="1" max="8" step="1" inputmode="numeric" value="${esc(s.semester)}"></label>
    <label class="field">CGPA (0–10)<input name="cgpa" type="number" required min="0" max="10" step="0.01" inputmode="decimal" value="${student ? twoDecimals(s.cgpa) : ''}"></label>
    <label class="field">Active backlogs<input name="activeBacklogs" type="number" required min="0" step="1" inputmode="numeric" value="${esc(s.activeBacklogs)}"></label>
    <label class="field wide">Email (optional)<input name="email" type="email" value="${esc(s.email || '')}" autocomplete="off"></label>
    <div class="form-actions">
      <button class="btn primary" type="submit">${student ? 'Save changes' : 'Add student'}</button>
      <button class="btn" type="button" id="student-cancel">Cancel</button>
    </div>`;
  showRecordForm(existing);
  existing.querySelector('input:not([readonly])').focus();
  existing.querySelector('#student-cancel').onclick = function () {
    closeRecordForm();
  };
  existing.onsubmit = function (event) {
    event.preventDefault();
    const submit = existing.querySelector('[type="submit"]');
    runWithButton(submit, async function () {
      const path = student ? '/api/students/update' : '/api/students/add';
      const answer = await api('POST', path, new FormData(existing));
      showMessage(answer.message);
      if (existing.isConnected) closeRecordForm();
      await loadStudentTable();
    });
  };
}

async function deleteStudent(rollNo) {
  const answer = await api('POST', '/api/students/delete', { rollNo: rollNo });
  showMessage(answer.message);
  await loadStudentTable();
}
