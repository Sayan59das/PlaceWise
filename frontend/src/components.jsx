import { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { Icon } from './Icon';
import { decimal, getDirectory, importSamples, plural } from './api';
import { useResource, useTask, useWorkspace } from './state';

export function PageHead({ title, lede, controls }) {
  return <header className="page-head"><div className="page-head-text"><h1 className="page-title">{title}</h1>{lede && <p className="page-lede">{lede}</p>}</div>{controls && <div className="head-actions">{controls}</div>}</header>;
}
export function Panel({ title, meta, children, flush = false, note }) {
  return <section className="panel"><header className="panel-head"><h2 className="panel-title">{title}</h2>{meta && <span className="panel-meta">{meta}</span>}</header><div className={'panel-body' + (flush ? ' flush' : '')}>{children}{note && <p className="panel-note">{note}</p>}</div></section>;
}
export function Loading() { return <div className="boot"><span className="loading-spinner" aria-hidden="true"/><p>Loading your workspace…</p></div>; }
export function EmptyState({ title, note, children, compact = false }) {
  return <div className={'empty-state' + (compact ? ' compact' : '')}>{!compact && <span className="empty-icon"><Icon name="records"/></span>}{title && <h3 className="empty-title">{title}</h3>}<p className="empty-note">{note}</p>{children && <div className="actions-row">{children}</div>}</div>;
}
export function Resource({ resource, title, children }) {
  if (resource.error) return <><PageHead title={title}/><Panel title="Unable to load this screen"><EmptyState title="Let’s try that again" note={resource.error.message}><button className="btn primary" id="retry-screen" onClick={resource.reload}>Retry</button></EmptyState></Panel></>;
  if (!resource.data) return <Loading/>;
  return children(resource.data);
}
export function ActionButton({ pending, children, className = '', ...props }) {
  return <button {...props} className={'btn ' + className + (pending ? ' is-pending' : '')} disabled={pending || props.disabled} aria-busy={pending || undefined}>{children}</button>;
}
export function ConfirmDelete({ onDelete, value }) {
  const [confirm, setConfirm] = useState(false);
  const task = useTask();
  useEffect(() => { if (confirm) { const timer = setTimeout(() => setConfirm(false), 4000); return () => clearTimeout(timer); } }, [confirm]);
  return <button className={'row-link danger' + (confirm ? ' confirm' : '')} data-delete={value} disabled={task.pending} onClick={() => confirm ? task.run(onDelete) : setConfirm(true)}>{confirm ? 'Click again' : 'Delete'}</button>;
}
export function Field({ label, hint, wide, ...props }) {
  return <label className={'field' + (wide ? ' wide' : '')}>{label}<input {...props}/>{hint && <span className="field-hint">{hint}</span>}</label>;
}
export function Control({ label, children, wide }) { return <label className={'control' + (wide ? ' control-wide' : '')}><span className="control-label">{label}</span>{children}</label>; }
export function Picker({ kind, records, value, onChange }) {
  return <Control label={kind === 'student' ? 'Candidate' : 'Company'} wide><select id={'pick-' + kind} value={value} onChange={event => onChange(event.target.value)}>{records.map(record => <option key={kind === 'student' ? record.rollNo : record.id} value={kind === 'student' ? record.rollNo : record.id}>{kind === 'student' ? record.rollNo + ' · ' : ''}{record.name}</option>)}</select></Control>;
}
export function NeedData({ title, reload }) {
  const task = useTask(); const { notify } = useWorkspace();
  return <><PageHead title={title} lede="Add students and recruiting companies to begin."/><Panel title="The register is empty" meta="Nothing loaded"><EmptyState title="Load the sample data to begin" note="Start with fifty students and five companies, or import your own records."><ActionButton id="need-data" className="primary" pending={task.pending} onClick={() => task.run(async () => { notify(await importSamples()); reload(); })}>Load the sample data</ActionButton><a className="btn" href="#import">Import a CSV file</a></EmptyState></Panel></>;
}
export function Directory({ title, children }) {
  const resource = useResource(getDirectory, []);
  return <Resource resource={resource} title={title}>{directory => directory.students.length && directory.companies.length ? children(directory) : <NeedData title={title} reload={resource.reload}/>}</Resource>;
}
export function Badge({ kind = 'neutral', children }) { return <span className={'stamp ' + kind}>{children}</span>; }
export function StatLedger({ stats, label = 'Summary' }) {
  return <section className="stat-ledger" style={{ '--stat-count': stats.length }} aria-label={label}>{stats.map(stat => {
    const contents = <><span className="stat-top"><span className="stat-label">{stat.label}</span>{stat.icon && <Icon name={stat.icon}/>}</span><strong className="stat-value">{stat.value}</strong><span className="stat-note">{stat.note}</span></>;
    return stat.href ? <a className="stat" key={stat.label} href={stat.href}>{contents}</a> : <div className="stat" key={stat.label}>{contents}</div>;
  })}</section>;
}
function Facts({ facts }) { return <div className="case-facts">{facts.map(fact => <div className="case-fact" key={fact.label}><span className="cf-label">{fact.label}</span><span className={'cf-value' + (fact.fail ? ' fail' : '')}>{fact.value}</span></div>)}</div>; }
export function StudentFile({ student: s, badge }) {
  return <section className="case-file"><span className="case-tab">Candidate file</span><div className="case-head"><div><h2 className="case-title">{s.name}<span className="case-id">{s.rollNo}</span></h2><p className="case-sub">{s.branch}{s.email ? ' · ' + s.email : ''}</p></div>{badge}</div><Facts facts={[{ label: 'CGPA', value: decimal(s.cgpa) }, { label: 'Active backlogs', value: s.activeBacklogs, fail: s.activeBacklogs > 0 }, { label: 'Semester', value: s.semester }]}/></section>;
}
export function CompanyFile({ company: c, badge, extraFacts = [] }) {
  return <section className="case-file"><span className="case-tab">Company file</span><div className="case-head"><div><h2 className="case-title">{c.name}</h2><p className="case-sub">Recruiting criteria for this placement season.</p></div>{badge}</div><Facts facts={[{ label: 'Minimum CGPA', value: decimal(c.minCgpa) }, { label: 'Max active backlogs', value: c.maxBacklogs }, { label: 'Package', value: decimal(c.packageLpa) + ' LPA' }, { label: 'Seats', value: c.seats }, ...extraFacts]}/><div className="case-chips"><span className="cf-label">Branches</span>{(c.branches.length ? c.branches : ['All branches']).map(branch => <span className="chip" key={branch}>{branch}</span>)}</div></section>;
}
export function FactsLine({ parts }) { return parts.map((part, i) => <span className="part" key={i}>{part}{i < parts.length - 1 ? ' · ' : ''}</span>); }
export function Mark({ failed, children }) { return failed ? <s className="fail">{children}<span className="sr"> (not met)</span></s> : children; }
export function VerdictPanel({ kind, title, rows, one = 'company', many = 'companies', emptyText }) {
  return <section className={'verdict-panel ' + kind}><header className="verdict-head"><h2 className="verdict-title"><Icon name={kind === 'clear' ? 'check' : 'explain'}/>{title}</h2><span className="verdict-count">{plural(rows.length, one, many)}</span></header>{rows.length ? <ol className="verdict-list">{rows.map((row, i) => <li className={'verdict-row' + (row.pencil ? ' pencil' : '')} key={row.key ?? i}><span className="verdict-no">{String(i + 1).padStart(2, '0')}</span><div className="verdict-main"><div className="verdict-title-line">{row.title} {row.tag}</div>{row.detail && <div className="verdict-detail">{row.detail}</div>}</div>{row.gap ? <div className="verdict-gap">{row.gap}</div> : <div className="verdict-right"><span className="verdict-figure">{row.figure}</span></div>}</li>)}</ol> : <EmptyState compact note={emptyText}/>}</section>;
}
export function RowList({ rows }) { return <ul className="branch-list">{rows.map(row => <li className="branch-row" key={row.title}><div><div className="branch-name">{row.title}</div>{row.detail && <div className="branch-detail">{row.detail}</div>}</div><div className="branch-figure">{row.figure}</div></li>)}</ul>; }

// Native dialogs provide focus containment and Escape handling; React owns their content.
export function Dialog({ children, onClose, drawer = false, id, titleId }) {
  const ref = useRef(null);
  const close = useRef(onClose); close.current = onClose;
  useEffect(() => {
    const dialog = ref.current; const previousFocus = document.activeElement;
    dialog.showModal();
    const input = dialog.querySelector('input:not([readonly]):not([type="hidden"])');
    if (input) input.focus();
    return () => { dialog.close(); if (previousFocus?.isConnected) previousFocus.focus(); };
  }, []);
  return createPortal(<dialog ref={ref} id={id} className={drawer ? 'record-dialog' : undefined} aria-labelledby={titleId} onCancel={event => { event.preventDefault(); close.current(); }} onClick={event => { if (event.target === event.currentTarget) close.current(); }}>{children}<button className={'icon-button ' + (drawer ? 'drawer-close' : '')} type="button" aria-label="Close form" onClick={onClose}>×</button></dialog>, document.body);
}
