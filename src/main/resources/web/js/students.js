// Screen 1: add, update, delete, search and sort students. The Java side checks every value
// (StudentValidator), so a mistake comes back as a message listing every problem at once.

let studentSort = 'ROLL_NO';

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
  screen.innerHTML = titleRow('Students', `
      <label class="field">Search by name<input id="student-search" type="search" placeholder="e.g. Sharma"></label>
      <button class="btn primary" id="student-add">Add a student</button>`) + `
    <form id="student-form" class="sheet form-grid" hidden></form>
    <div id="student-table"></div>`;
  screen.querySelector('#student-search').oninput = function () {
    run(loadStudentTable);
  };
  screen.querySelector('#student-add').onclick = function () {
    openStudentForm(null);
  };
  await loadStudentTable();
}

async function loadStudentTable() {
  const search = document.getElementById('student-search').value;
  const answer = await api('GET', '/api/students', { sort: studentSort, search: search });
  const students = answer.students;
  const box = document.getElementById('student-table');
  if (students.length === 0) {
    box.innerHTML = search
      ? `<p class="empty">No student's name contains "${esc(search)}".</p>`
      : '<p class="empty">There are no students yet. Add one, or load the sample data on the Import screen.</p>';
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
    headings += `<th class="${column.type}" aria-sort="${order}"><button data-sort="${column.sort}">${column.label}</button></th>`;
  }
  let rows = '';
  for (const s of students) {
    rows += `
    <tr>
      <td>${esc(s.rollNo)}</td><td class="nowrap">${esc(s.name)}</td><td>${esc(s.branch)}</td>
      <td class="num">${s.semester}</td><td class="num">${twoDecimals(s.cgpa)}</td>
      <td class="num">${s.activeBacklogs}</td><td class="soft"><span class="email" title="${esc(s.email || '')}">${esc(s.email || '')}</span></td>
      <td class="actions">
        <button class="btn small" data-edit="${esc(s.rollNo)}">Edit</button>
        <button class="btn small danger" data-delete="${esc(s.rollNo)}">Delete</button>
      </td>
    </tr>`;
  }
  box.innerHTML = `<p class="count">${plural(students.length, 'student', 'students')}
      · click a heading to sort</p>
    <div class="table-wrap"><table class="ruled">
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
  form.innerHTML = `
    <h2>${student ? 'Update ' + esc(s.rollNo) : 'Add a student'}</h2>
    <label class="field">Roll number<input name="rollNo" value="${esc(s.rollNo)}" ${student ? 'readonly' : ''}></label>
    <label class="field">Name<input name="name" value="${esc(s.name)}"></label>
    <label class="field">Branch<input name="branch" value="${esc(s.branch)}" placeholder="e.g. CSE"></label>
    <label class="field">Semester (1-8)<input name="semester" inputmode="numeric" value="${esc(s.semester)}"></label>
    <label class="field">CGPA (0-10)<input name="cgpa" inputmode="decimal" value="${student ? twoDecimals(s.cgpa) : ''}"></label>
    <label class="field">Active backlogs<input name="activeBacklogs" inputmode="numeric" value="${esc(s.activeBacklogs)}"></label>
    <label class="field wide">Email (optional)<input name="email" value="${esc(s.email || '')}"></label>
    <div class="form-actions">
      <button class="btn primary" type="submit">${student ? 'Save changes' : 'Add student'}</button>
      <button class="btn" type="button" id="student-cancel">Cancel</button>
    </div>`;
  form.hidden = false;
  form.querySelector('input:not([readonly])').focus();
  form.querySelector('#student-cancel').onclick = function () {
    form.hidden = true;
  };
  form.onsubmit = function (event) {
    event.preventDefault();
    run(async function () {
      const path = student ? '/api/students/update' : '/api/students/add';
      const answer = await api('POST', path, new FormData(form));
      showMessage(answer.message);
      form.hidden = true;
      await loadStudentTable();
    });
  };
}

async function deleteStudent(rollNo) {
  const answer = await api('POST', '/api/students/delete', { rollNo: rollNo });
  showMessage(answer.message);
  await loadStudentTable();
}
