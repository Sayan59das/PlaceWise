import { useState } from 'react';
import { api, decimal, plural } from '../api';
import { Badge, CompanyFile, Directory, FactsLine, Mark, PageHead, Picker, Resource, StudentFile, VerdictPanel } from '../components';
import { useResource, useSelection } from '../state';

export default function Eligibility() { return <Directory title="Eligibility check">{directory => <EligibilityDesk directory={directory}/>}</Directory>; }
function EligibilityDesk({ directory }) {
  const selection = useSelection(directory);
  const [mode, setMode] = useState('student');
  const id = mode === 'student' ? selection.rollNo : selection.companyId;
  const resource = useResource(signal => api('GET', '/api/eligibility/' + mode, mode === 'student' ? { rollNo: id } : { companyId: id }, signal), [mode, id]);
  return <><PageHead title="Eligibility check" lede="Check students against company requirements and see exactly what qualifies or falls short." controls={<><div className="segmented" role="group" aria-label="Check against">{['student','company'].map(value => <button className="btn" key={value} data-mode={value} aria-pressed={mode === value} onClick={() => setMode(value)}>One {value === 'student' ? 'candidate' : 'company'}</button>)}</div><Picker kind={mode} records={mode === 'student' ? directory.students : directory.companies} value={id} onChange={mode === 'student' ? selection.setRollNo : selection.setCompanyId}/></>}/><div id="eligibility-result" role="region" aria-label="Eligibility result"><Resource resource={resource} title="Eligibility check">{answer => <Decision answer={answer} mode={mode}/>}</Resource></div></>;
}
function Decision({ answer, mode }) {
  const companyMode = mode === 'company';
  // While a new mode is loading, do not display the previous mode's record.
  if ((companyMode && !answer.company) || (!companyMode && !answer.student)) return null;
  const cleared = answer.rows.filter(row => row.eligible).map(row => companyMode ? studentRow(row) : companyRow(row));
  const blocked = answer.rows.filter(row => !row.eligible).map(row => companyMode ? studentRow(row) : companyRow(row));
  const one = companyMode ? 'candidate' : 'company'; const many = companyMode ? 'candidates' : 'companies';
  const badge = <Badge kind={cleared.length === 0 ? 'bad' : cleared.length === answer.rows.length ? 'ok' : 'neutral'}>{cleared.length} of {answer.rows.length} cleared</Badge>;
  return <>{companyMode ? <CompanyFile company={answer.company} badge={badge} extraFacts={[{ label: 'Eligible candidates', value: cleared.length + ' of ' + answer.rows.length }]}/> : <StudentFile student={answer.student} badge={badge}/>}<p className="verdict-summary">Eligible: <b>{cleared.length}</b> of {plural(answer.rows.length,one,many)}. {blocked.length ? 'See the remaining requirements below.' : 'Every stored requirement is met.'}</p><div className="verdict-grid"><VerdictPanel kind="clear" title="Eligible" rows={cleared} one={one} many={many} emptyText={'No ' + one + ' cleared every requirement.'}/><VerdictPanel kind="blocked" title="Not eligible" rows={blocked} one={one} many={many} emptyText={'No ' + one + ' was blocked.'}/></div><div className="actions-row">{companyMode ? <a className="btn primary" href="#ranked">Open the ranked list</a> : <>{blocked.length > 0 && <a className="btn" href="#why-not">Explain the rejections</a>}<a className="btn" href="#what-if">Try a change in the simulator</a></>}</div></>;
}
export function CompanyCriteria({ company: c, cgpaFails, backlogsFail, branchFails }) {
  return <FactsLine parts={[<Mark failed={cgpaFails}>min CGPA {decimal(c.minCgpa)}</Mark>,<Mark failed={backlogsFail}>max {plural(c.maxBacklogs,'backlog')}</Mark>,<Mark failed={branchFails}>{c.branches.length ? c.branchesLabel : 'all branches'}</Mark>]}/>;
}
function companyRow(row) {
  const c = row.company;
  return { key:c.id, title:c.name, detail:<CompanyCriteria company={c} {...row}/>, figure:row.eligible ? decimal(c.packageLpa) + ' LPA' : '', gap:row.eligible ? '' : row.remark, pencil:!row.eligible };
}
function studentRow(row) {
  const s=row.student;
  return { key:s.rollNo, title:s.name, detail:<FactsLine parts={[s.rollNo,<Mark failed={row.branchFails}>{s.branch}</Mark>,<Mark failed={row.cgpaFails}>CGPA {decimal(s.cgpa)}</Mark>,<Mark failed={row.backlogsFail}>{plural(s.activeBacklogs,'backlog')}</Mark>]}/>, figure:row.eligible ? decimal(s.cgpa) : '', gap:row.eligible ? '' : row.remark, pencil:!row.eligible };
}
