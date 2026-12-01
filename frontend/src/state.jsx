import { createContext, useContext, useEffect, useRef, useState } from 'react';

export const WorkspaceContext = createContext(null);
export const useWorkspace = () => useContext(WorkspaceContext);

export function useSelection({ students, companies }) {
  const workspace = useWorkspace();
  const rollNo = students.some(s => s.rollNo === workspace.rollNo) ? workspace.rollNo : students[0]?.rollNo || '';
  const companyId = companies.some(c => String(c.id) === workspace.companyId) ? workspace.companyId : String(companies[0]?.id || '');
  useEffect(() => {
    if (rollNo !== workspace.rollNo) workspace.setRollNo(rollNo);
    if (companyId !== workspace.companyId) workspace.setCompanyId(companyId);
  }, [rollNo, companyId, workspace.rollNo, workspace.companyId]);
  return { rollNo, companyId, setRollNo: workspace.setRollNo, setCompanyId: workspace.setCompanyId };
}

// Cleanup cancels requests on navigation and whenever a filter changes.
// The active flag also protects against a response already being decoded.
export function useResource(load, dependencies = []) {
  const [version, setVersion] = useState(0);
  const [state, setState] = useState({ data: null, loading: true, error: null });
  useEffect(() => {
    const controller = new AbortController();
    let active = true;
    setState(previous => ({ ...previous, loading: true, error: null }));
    Promise.resolve().then(() => load(controller.signal)).then(data => {
      if (active) setState({ data, loading: false, error: null });
    }).catch(error => {
      if (active && error.name !== 'AbortError') setState(previous => ({ ...previous, loading: false, error }));
    });
    return () => { active = false; controller.abort(); };
  }, [...dependencies, version]);
  return { ...state, reload: () => setVersion(value => value + 1) };
}

export function useDebounced(value, delay = 220) {
  const [settled, setSettled] = useState(value);
  useEffect(() => { const timer = setTimeout(() => setSettled(value), delay); return () => clearTimeout(timer); }, [value, delay]);
  return settled;
}

export function useTask() {
  const { notify } = useWorkspace();
  const [pending, setPending] = useState(false);
  const running = useRef(false);
  const mounted = useRef(true);
  useEffect(() => { mounted.current = true; return () => { mounted.current = false; }; }, []);
  async function run(action) {
    if (running.current) return;
    running.current = true;
    setPending(true);
    try { return await action(); }
    catch (error) { if (error.name !== 'AbortError') notify(error); }
    finally { running.current = false; if (mounted.current) setPending(false); }
  }
  return { run, pending };
}
