import { useCallback, useEffect, useRef, useState, useSyncExternalStore } from 'react';
import { api, getBusy, subscribeBusy } from './api';
import { Dialog } from './components';
import { Icon } from './Icon';
import { useResource, WorkspaceContext } from './state';
import Overview from './pages/Overview';
import Records from './pages/Records';
import Eligibility from './pages/Eligibility';
import Ranked from './pages/Ranked';
import { EligibilityGaps, WhatIf } from './pages/Insights';
import Drive from './pages/Drive';
import Reports from './pages/Reports';
import ImportData from './pages/ImportData';

const navigation = [
  { name: 'overview', title: 'Overview', icon: 'overview' },
  { name: 'students', title: 'Students', icon: 'students', group: 'Manage' },
  { name: 'companies', title: 'Companies', icon: 'companies' },
  { name: 'eligibility', title: 'Check eligibility', icon: 'check', group: 'Evaluate' },
  { name: 'ranked', title: 'Ranked list', icon: 'rank' },
  { name: 'why-not', title: 'Eligibility gaps', icon: 'explain' },
  { name: 'what-if', title: 'What-if simulator', icon: 'sliders' },
  { name: 'drive', title: 'Placement drive', icon: 'drive', group: 'Operations' },
  { name: 'reports', title: 'Reports & exports', icon: 'reports' },
  { name: 'import', title: 'Import data', icon: 'upload' },
];
const screens = { overview: Overview, students: Records, companies: Records, eligibility: Eligibility, ranked: Ranked, 'why-not': EligibilityGaps, 'what-if': WhatIf, drive: Drive, reports: Reports, import: ImportData };
function routeName() { const name = location.hash.slice(1); return Object.hasOwn(screens, name) ? name : 'overview'; }

export default function App() {
  const [screen, setScreen] = useState(routeName);
  const [rollNo, setRollNo] = useState('');
  const [companyId, setCompanyId] = useState('');
  const [addStudent, setAddStudent] = useState(false);
  const [shortcuts, setShortcuts] = useState(false);
  const [message, setMessage] = useState(null);
  const pending = useSyncExternalStore(subscribeBusy, getBusy);
  const storage = useResource(signal => api('GET', '/api/overview', {}, signal), []);
  const content = useRef(null);
  const initial = useRef(true);
  const notify = useCallback(value => {
    const error = value instanceof Error;
    setMessage({ error, text: error ? value.message : String(value), problems: value.problems || [], id: Date.now() + Math.random() });
  }, []);
  useEffect(() => {
    const change = () => setScreen(routeName());
    window.addEventListener('hashchange', change);
    return () => window.removeEventListener('hashchange', change);
  }, []);
  useEffect(() => {
    const title = navigation.find(item => item.name === screen).title;
    document.title = title + ' · PlaceWise';
    document.body.dataset.screen = screen;
    window.scrollTo(0, 0);
    if (window.matchMedia('(max-width:900px)').matches) document.querySelector('.nav-link[aria-current]')?.scrollIntoView({ inline: 'center', block: 'nearest' });
    if (!initial.current) content.current?.focus({ preventScroll: true });
    initial.current = false;
  }, [screen]);
  useEffect(() => { document.body.classList.toggle('is-busy', pending > 0); }, [pending]);
  useEffect(() => {
    if (message && !message.error) { const timer = setTimeout(() => setMessage(null), 7000); return () => clearTimeout(timer); }
  }, [message]);
  useEffect(() => {
    const onKey = event => {
      if (event.altKey || event.ctrlKey || event.metaKey || document.querySelector('dialog[open]') || event.target.closest('input,textarea,select,button,[contenteditable="true"]')) return;
      if (event.key === '?') { event.preventDefault(); setShortcuts(true); }
      if (/^[0-9]$/.test(event.key)) { event.preventDefault(); location.hash = navigation[Number(event.key)].name; }
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, []);
  const Page = screens[screen];
  const title = navigation.find(item => item.name === screen).title;
  const date = new Date();
  const context = { rollNo, setRollNo, companyId, setCompanyId, notify, addStudent, setAddStudent };
  return <WorkspaceContext.Provider value={context}>
    <a className="skip-link" href="#screen" onClick={event => { event.preventDefault(); content.current?.focus(); }}>Skip to content</a>
    <aside className="rail" aria-label="PlaceWise workspace">
      <a className="rail-brand" href="#overview" aria-label="PlaceWise overview"><svg className="brand-mark" viewBox="0 0 36 36" aria-hidden="true"><rect width="36" height="36" rx="10" fill="currentColor"/><path d="M11 26V10h8a5.5 5.5 0 010 11h-3v5M16 15h3" fill="none" stroke="white" strokeWidth="3" strokeLinecap="round" strokeLinejoin="round"/></svg><span className="brand-type"><span className="wordmark">PlaceWise<span className="brand-period">.</span></span><span className="brand-line">Placement workspace</span></span></a>
      <div className="workspace-label"><span className="workspace-avatar">PC</span><span>Placement cell<small>Workspace</small></span></div>
      <nav className="nav" aria-label="Main navigation">{navigation.map((item, i) => <NavItem key={item.name} item={item} index={i} active={screen === item.name}/>)}</nav>
      <div className="rail-foot"><a className="rail-import" href="#import"><Icon name="upload"/><span>Bring your data in<small>Import students or companies</small></span></a><div className="storage"><span className="storage-label">Data source</span><span className="storage-value" id="storage">{storage.error ? 'Server unavailable' : storage.data?.storage || 'Connecting…'}</span></div><button className="shortcut-note" id="shortcuts-open" type="button" onClick={() => setShortcuts(true)}><Icon name="keyboard"/>Keyboard shortcuts<kbd>?</kbd></button></div>
    </aside>
    <div className="workspace"><header className="topbar"><div className="breadcrumb"><span>Workspace</span><span className="breadcrumb-divider">/</span><span id="current-screen">{title}</span></div><div className="topbar-end"><time id="today" dateTime={date.toISOString().slice(0,10)}>{new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'short', year: 'numeric' }).format(date)}</time><span className="topbar-divider"/><span className="local-label">Local workspace</span><span className="user-avatar" aria-label="Placement cell">PC</span></div></header>
      <main id="main"><div id="screen" className="page" ref={content} tabIndex={-1} aria-busy={pending > 0}><Page key={screen} kind={screen}/></div><footer className="workspace-footer"><span>PlaceWise · A clearer path to placement</span><a href="#reports">View reports</a></footer></main>
    </div>
    {message && <div id="message" className={'message' + (message.error ? ' error' : '')} role={message.error ? 'alert' : 'status'} aria-live="polite"><p className="message-label">{message.error ? 'Error' : 'Done'}</p><p>{message.problems.length ? 'Not saved. Please fix:' : message.text}</p>{message.problems.length > 0 && <ul>{message.problems.map((problem, i) => <li key={i}>{problem}</li>)}</ul>}{message.error && <p className="hint">Dismiss this message when you’re ready.</p>}<button className="message-close icon-button" aria-label="Dismiss message" onClick={() => setMessage(null)}>×</button></div>}
    {shortcuts && <Dialog id="shortcuts-dialog" titleId="shortcuts-title" onClose={() => setShortcuts(false)}><div className="dialog-head"><h2 id="shortcuts-title">Keyboard shortcuts</h2></div><p className="muted">Jump between screens when you’re not editing a field.</p><div id="shortcut-list">{navigation.map((item, i) => <div className="shortcut-row" key={item.name}><span>{item.title}</span><kbd>{i}</kbd></div>)}</div><p className="field-hint">Press Esc to close.</p></Dialog>}
  </WorkspaceContext.Provider>;
}
function NavItem({ item, index, active }) {
  return <>{item.group && <p className="nav-group">{item.group}</p>}<a className="nav-link" href={'#' + item.name} data-screen={item.name} aria-current={active ? 'page' : undefined}><Icon name={item.icon}/><span>{item.title}</span><kbd>{index}</kbd></a></>;
}
