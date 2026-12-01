import { useEffect, useState } from 'react';
import { api, decimal, getCompanies, getStudents, plural } from '../api';
import { ActionButton, ConfirmDelete, Control, Dialog, EmptyState, Field, PageHead, Panel, Resource } from '../components';
import { useDebounced, useResource, useTask, useWorkspace } from '../state';

const columns = [
  ['ROLL_NO','Roll no',''], ['NAME','Name',''], ['BRANCH','Branch',''],
  ['SEMESTER','Sem','num'], ['CGPA','CGPA','num'], ['BACKLOGS','Backlogs','num'],
];
export default function Records({ kind }) {
  const students = kind === 'students';
  const title = students ? 'Students' : 'Companies';
  const entity = students ? 'student' : 'company';
  const workspace = useWorkspace();
  const [search, setSearch] = useState('');
  const [sort, setSort] = useState('ROLL_NO');
  const [editor, setEditor] = useState(null);
  const debounced = useDebounced(search);
  const resource = useResource(signal => students ? getStudents(signal, { sort, search: debounced }) : getCompanies(signal), [kind, sort, debounced]);
  useEffect(() => {
    if (students && workspace.addStudent && resource.data) { setEditor({ record: null }); workspace.setAddStudent(false); }
  }, [students, workspace.addStudent, resource.data]);
  async function remove(record) {
    const answer = await api('POST', students ? '/api/students/delete' : '/api/companies/delete', students ? { rollNo: record.rollNo } : { id: record.id });
    workspace.notify(answer.message); resource.reload();
  }
  return <><PageHead title={title} lede={students ? 'Manage academic records and check each student’s placement eligibility.' : 'Recruiting partners, available seats, and the requirements students need to meet.'} controls={<>{students && <Control label="Search by name"><input id="student-search" type="search" placeholder="Search student names…" autoComplete="off" value={search} onChange={event => setSearch(event.target.value)}/></Control>}<button className="btn primary" id={entity + '-add'} onClick={() => setEditor({ record: null })}>Add a {entity}</button></>}/>
    <div id={entity + '-table'}><Resource resource={resource} title={title}>{records => records.length ? <>
      <p className="count">{plural(records.length, students ? 'candidate' : 'company', students ? 'candidates' : 'companies')}{students ? (search ? ' matching the search' : '') + ' · sorted by ' + columns.find(c => c[0] === sort)[1].toLowerCase() + ' · click a heading to sort' : ' · ' + plural(records.reduce((sum,c) => sum + c.seats, 0),'seat') + ' on offer'}</p>
      <div className="table-scroll"><table className="ledger"><thead><tr>{students ? columns.map(([key,label,type]) => <th key={key} className={type} aria-sort={sort === key ? (key === 'CGPA' ? 'descending' : 'ascending') : 'none'}><button data-sort={key} onClick={() => setSort(key)}>{label}{sort === key ? (key === 'CGPA' ? ' ↓' : ' ↑') : ''}</button></th>) : <><th className="num">Id</th><th>Company</th><th className="num">Min CGPA</th><th className="num">Max backlogs</th><th>Branches</th><th className="num">LPA</th><th className="num">Seats</th></>}{students && <th>Email</th>}<th><span className="sr">Actions</span></th></tr></thead><tbody>{records.map(record => <tr key={students ? record.rollNo : record.id}>{students ? <><td className="id">{record.rollNo}</td><td className="nowrap">{record.name}</td><td>{record.branch}</td><td className="num">{record.semester}</td><td className="num">{decimal(record.cgpa)}</td><td className="num">{record.activeBacklogs}</td><td className="soft"><span className="email" title={record.email}>{record.email || '—'}</span></td></> : <><td className="num">{record.id}</td><td className="nowrap">{record.name}</td><td className="num">{decimal(record.minCgpa)}</td><td className="num">{record.maxBacklogs}</td><td>{(record.branches.length ? record.branches : ['All branches']).map(branch => <span className="chip" key={branch}>{branch}</span>)}</td><td className="num">{decimal(record.packageLpa)}</td><td className="num">{record.seats}</td></>}<td className="actions"><span className="row-actions"><button className="row-link" data-check={students ? record.rollNo : undefined} data-rank={students ? undefined : record.id} onClick={() => { if (students) { workspace.setRollNo(record.rollNo); location.hash = 'eligibility'; } else { workspace.setCompanyId(String(record.id)); location.hash = 'ranked'; } }}>{students ? 'Check' : 'Rank'}</button><button className="row-link" data-edit={students ? record.rollNo : record.id} onClick={() => setEditor({ record })}>Edit</button><ConfirmDelete value={students ? record.rollNo : record.id} onDelete={() => remove(record)}/></span></td></tr>)}</tbody></table></div>
    </> : <Panel title={students ? 'Candidate register' : 'Company register'} meta="0 records"><EmptyState title={search ? `No candidate matches “${search}”` : 'No ' + (students ? 'candidates' : 'companies') + ' on file'} note={search ? 'The search looks at names only. Clear the box to see the whole register.' : 'Add a record by hand, or bring in a CSV from the import screen.'}>{search ? <button className="btn" id="student-clear" onClick={() => setSearch('')}>Clear the search</button> : <><button className="btn primary" id={entity + '-empty-add'} onClick={() => setEditor({ record: null })}>Add the first {entity}</button><a className="btn" href="#import">Import a CSV</a></>}</EmptyState></Panel>}</Resource></div>
    {editor && <RecordEditor kind={entity} record={editor.record} onClose={() => setEditor(null)} onSaved={() => { setEditor(null); resource.reload(); }}/>}</>;
}

function RecordEditor({ kind, record, onClose, onSaved }) {
  const student = kind === 'student';
  const task = useTask(); const { notify } = useWorkspace();
  const data = record || (student ? { rollNo:'',name:'',branch:'',semester:'',cgpa:'',activeBacklogs:0,email:'' } : { id:'',name:'',packageLpa:'',seats:'',minCgpa:'',maxBacklogs:0,branches:[] });
  async function save(event) {
    event.preventDefault();
    const values = new FormData(event.currentTarget);
    task.run(async () => { const answer = await api('POST', '/api/' + (student ? 'students' : 'companies') + '/' + (record ? 'update' : 'add'), values); notify(answer.message); onSaved(); });
  }
  return <Dialog drawer id="record-dialog" titleId="record-form-title" onClose={onClose}><form id={kind + '-form'} className="panel form-panel form-grid" onSubmit={save}><h2 id="record-form-title">{record ? 'Update ' + (student ? data.rollNo : data.name) : 'Add a ' + kind}</h2><p className="form-note wide">{student ? (record ? 'The roll number identifies the record and cannot be changed. Every other field can be corrected.' : 'The register keeps the candidate’s current academic record.') : 'Changes apply to future eligibility checks. Java validates every field before saving.'}</p>
    {student ? <><p className="form-section">Identity</p><Field label="Roll number" name="rollNo" required defaultValue={data.rollNo} readOnly={Boolean(record)} autoComplete="off"/><Field label="Name" name="name" required defaultValue={data.name} autoComplete="off"/><Field label="Branch" name="branch" required defaultValue={data.branch} placeholder="e.g. CSE"/><p className="form-section">Academic record</p><Field label="Semester (1–8)" name="semester" type="number" required min="1" max="8" step="1" defaultValue={data.semester}/><Field label="CGPA (0–10)" name="cgpa" type="number" required min="0" max="10" step="0.01" defaultValue={record ? decimal(data.cgpa) : ''}/><Field label="Active backlogs" name="activeBacklogs" type="number" required min="0" step="1" defaultValue={data.activeBacklogs}/><Field label="Email (optional)" name="email" type="email" wide defaultValue={data.email || ''}/></> : <><input type="hidden" name="id" value={data.id}/><p className="form-section">Company and offer</p><Field label="Company name" name="name" required defaultValue={data.name}/><Field label="Package (LPA)" name="packageLpa" type="number" required min="0" step="0.01" defaultValue={data.packageLpa}/><Field label="Seats" name="seats" type="number" required min="0" step="1" defaultValue={data.seats}/><p className="form-section">Eligibility criteria</p><Field label="Minimum CGPA" name="minCgpa" type="number" required min="0" max="10" step="0.01" defaultValue={data.minCgpa}/><Field label="Max active backlogs" name="maxBacklogs" type="number" required min="0" step="1" defaultValue={data.maxBacklogs}/><Field label="Allowed branches" name="branches" wide defaultValue={data.branches.join(', ')} placeholder="blank = all branches" hint="Separate with commas, semicolons or spaces: CSE, IT. Leave blank for every branch."/></>}
    <div className="form-actions"><ActionButton className="primary" type="submit" pending={task.pending}>{record ? 'Save changes' : 'Add ' + kind}</ActionButton><button className="btn" type="button" id={kind + '-cancel'} onClick={onClose}>Cancel</button></div></form></Dialog>;
}
