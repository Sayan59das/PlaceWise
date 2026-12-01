import { useState } from 'react';
import { api, decimal, plural } from '../api';
import { Badge, CompanyFile, Control, Directory, EmptyState, PageHead, Panel, Picker, Resource } from '../components';
import { useDebounced, useResource, useSelection } from '../state';

export default function Ranked() { return <Directory title="Ranked list">{directory => <RankedDesk directory={directory}/>}</Directory>; }
function RankedDesk({ directory }) {
  const selection=useSelection(directory);
  const [filters,setFilters]=useState({ branch:'',minCgpa:'',pageSize:'10',page:1 });
  const minCgpa=useDebounced(filters.minCgpa,150);
  const resource=useResource(signal => api('GET','/api/ranked',{...filters,minCgpa,companyId:selection.companyId},signal),[selection.companyId,filters.branch,minCgpa,filters.pageSize,filters.page]);
  const branches=[...new Set(directory.students.map(s=>s.branch))].sort();
  function update(key,value) { setFilters(previous=>({...previous,[key]:value,page:1})); }
  return <><PageHead title="Ranked list" lede="Eligible students ranked by CGPA, then fewer backlogs, then name. Filter to refine the shortlist." controls={<><Picker kind="company" records={directory.companies} value={selection.companyId} onChange={id=>{selection.setCompanyId(id);update('page',1);}}/><Control label="Branch"><select id="ranked-branch" value={filters.branch} onChange={e=>update('branch',e.target.value)}><option value="">Any branch</option>{branches.map(b=><option key={b}>{b}</option>)}</select></Control><Control label="Minimum CGPA"><input id="ranked-cgpa" type="number" min="0" max="10" step="0.01" placeholder="any" value={filters.minCgpa} onChange={e=>update('minCgpa',e.target.value)}/></Control><Control label="Per page"><select id="ranked-size" value={filters.pageSize} onChange={e=>update('pageSize',e.target.value)}>{['5','10','25','50'].map(size=><option key={size}>{size}</option>)}</select></Control></>}/><div id="ranked-result" role="region" aria-label="Ranked candidates"><Resource resource={resource} title="Ranked list">{answer=>{
    const pages=Math.max(1,Math.ceil(answer.total/answer.pageSize));
    const first=answer.total ? (answer.page-1)*answer.pageSize+1 : 0;
    const last=Math.min(answer.page*answer.pageSize,answer.total);
    return <><CompanyFile company={answer.company} badge={answer.total ? <Badge kind="ok">{answer.total} eligible</Badge> : null}/>{!answer.total ? <Panel title="Ranked list" meta="0 eligible"><EmptyState title="No candidate clears this filter" note="No eligible candidate matches these filters. Widen the filter to see the full shortlist."><button className="btn" id="ranked-clear" onClick={()=>setFilters(previous=>({...previous,branch:'',minCgpa:'',page:1}))}>Clear branch and CGPA filters</button></EmptyState></Panel> : <section className="panel"><header className="panel-head"><h2 className="panel-title">Shortlist, best first</h2><span className="panel-meta">showing {first}–{last} of {answer.total}</span></header><ol className="rank-list">{answer.students.map(s=><li className={'rank-row'+(s.rank<=3?' top':'')} key={s.rollNo}><span className="rank-no">{String(s.rank).padStart(2,'0')}</span><div><div className="rank-name">{s.name}</div><div className="rank-detail">{s.rollNo} · {s.branch} · {plural(s.activeBacklogs,'backlog')}</div></div><div className="rank-right"><div className="rank-cgpa">{decimal(s.cgpa)}</div><span className="rank-label">CGPA</span></div></li>)}</ol><div className="panel-foot"><span className="count">Page {answer.page} of {pages}</span><span className="toolbar-actions"><button className="btn" id="ranked-prev" disabled={answer.page<=1 || resource.loading} onClick={()=>setFilters(previous=>({...previous,page:previous.page-1}))}>Previous page</button><button className="btn" id="ranked-next" disabled={answer.page>=pages || resource.loading} onClick={()=>setFilters(previous=>({...previous,page:previous.page+1}))}>Next page</button></span></div></section>}</>;
  }}</Resource></div></>;
}
