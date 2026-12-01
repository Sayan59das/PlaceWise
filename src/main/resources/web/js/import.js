// Screen 9: import students or companies from CSV. Bad rows are not imported: they are written to
// rejects.csv with the reason, and shown here exactly as that file contains them.

async function showImport(screen) {
  screen.innerHTML = pageHead('Import data', {
    kicker: '09 · Output',
    lede: 'Add students or companies from a CSV file. Invalid rows are listed separately for you to fix.',
  }) + `<div class="columns-even">
      <section class="panel">
        <header class="panel-head">
          <h2 class="panel-title">Sample files</h2>
          <span class="panel-meta">from sample-data/</span>
        </header>
        <div class="panel-body">
          <p class="result-line">Use the course files to open the desk quickly, or to rehearse the rejects table.</p>
          <div class="actions-row">
            <button class="btn primary" data-sample="students">Import 50 students</button>
            <button class="btn primary" data-sample="companies">Import 5 companies</button>
          </div>
          <div class="actions-row">
            <button class="btn" data-sample="students-with-errors">Import a file with mistakes</button>
          </div>
          <p class="panel-note">The third file is deliberately broken: it shows how rejects are recorded without losing the good rows.</p>
        </div>
      </section>
      <form class="panel form-panel" id="upload-form">
        <h2>Your own file</h2>
        <p class="form-note">The import reads the header row, then checks every data row against the same validators the terminal uses.</p>
        <fieldset>
          <legend>The file holds</legend>
          <div class="radio-row">
            <label class="choice"><input type="radio" name="type" value="students" checked><span>Students</span></label>
            <label class="choice"><input type="radio" name="type" value="companies"><span>Companies</span></label>
          </div>
        </fieldset>
        <label class="field" style="margin-top:.9rem">CSV file<input type="file" name="file" required accept=".csv,text/csv"></label>
        <div class="form-actions">
          <button class="btn primary" type="submit">Import the file</button>
        </div>
      </form>
    </div>
    <div id="import-result" role="region" aria-label="Import result"></div>`;

  for (const button of screen.querySelectorAll('[data-sample]')) {
    button.onclick = function () {
      runWithButton(button, async function () {
        showImportResult(await api('POST', '/api/import/sample', { sample: button.dataset.sample }));
      });
    };
  }
  const form = screen.querySelector('#upload-form');
  form.onsubmit = function (event) {
    event.preventDefault();
    runWithButton(form.querySelector('[type="submit"]'), async function () {
      const file = form.elements.namedItem('file').files[0];
      if (!file) {
        throw new Error('Choose a CSV file first.');
      }
      const csv = await file.text();   // the browser reads the file; the Java side checks every row
      showImportResult(await api('POST', '/api/import/upload', { type: form.elements.namedItem('type').value, csv: csv }));
    });
  };
}

// "C:\data\rejects.csv" or "data/rejects.csv" becomes "rejects.csv": the part after the last slash.
function fileNameOf(path) {
  const text = String(path);
  const lastSlash = Math.max(text.lastIndexOf('/'), text.lastIndexOf('\\'));
  return text.substring(lastSlash + 1);
}

function showImportResult(result) {
  let stampText = 'Nothing imported';
  let stampKind = 'bad';
  if (result.imported > 0 && result.rejected === 0) {
    stampText = 'Imported';
    stampKind = 'ok';
  } else if (result.imported > 0) {
    stampText = 'Partly imported';
    stampKind = 'neutral';
  }

  // every rejected row is [line number, reason, the row as written in the file]
  let rows = '';
  for (const rejected of result.rejectedRows) {
    rows += `
    <tr><td class="num">${esc(rejected[0])}</td><td class="reason">${esc(rejected[1])}</td><td class="soft">${esc(rejected[2])}</td></tr>`;
  }
  let rejectedTable = '';
  if (result.rejected > 0) {
    rejectedTable = `<p class="panel-note" style="margin:1rem 0 .6rem">Written to
      <span class="path">${esc(fileNameOf(result.rejectsFile))}</span> in the data folder.</p>
      <div class="table-scroll"><table class="ledger">
        <thead><tr><th class="num">Line</th><th>Reason</th><th>The row in the file</th></tr></thead>
        <tbody>${rows}</tbody>
      </table></div>`;
  } else {
    rejectedTable = '<p class="panel-note">Every data row was accepted.</p>';
  }

  document.getElementById('import-result').innerHTML = `<section class="panel">
      <header class="panel-head">
        <h2 class="panel-title">Import receipt</h2>
        <span class="panel-meta">${plural(result.dataRows, 'data row', 'data rows')}</span>
      </header>
      <div class="panel-body">
        <div class="result-summary">
          ${stamp(stampText, stampKind)}
          <p class="result-line"><b>${result.imported}</b> imported, <b>${result.rejected}</b> rejected.</p>
        </div>
        ${rejectedTable}
      </div>
    </section>`;
}
