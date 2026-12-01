import { useState } from 'react';
import { api, getCompanies, plural } from '../api';
import { ActionButton, EmptyState, PageHead, Panel, Picker, Resource } from '../components';
import { useResource, useTask, useWorkspace } from '../state';

const reports=[['overall','Overall summary'],['branch','By branch'],['eligible','Eligible list'],['ranked','Ranked list']];
const exports=[['reports','Every report','All four reports, as text and CSV, into data/reports.','Write the reports'],['students','Student register','All students as students-export.csv.','Export students'],['companies','Company register','All companies as companies-export.csv.','Export companies'],['audit','Audit log','A backup of the placement desk’s audit trail.','Back up audit log']];
export default function Reports() {
  const companies=useResource(getCompanies,[]);
  return <Resource resource={companies} title="Reports & exports">{records=><ReportsDesk companies={records}/>}</Resource>;
}
function ReportsDesk({ companies }) {
  const {companyId,setCompanyId}=useWorkspace();
  const [name,setName]=useState('overall');
  const id=companies.some(c=>String(c.id)===companyId)?companyId:String(companies[0]?.id||'');
  const needsCompany=name==='eligible'||name==='ranked';
  return <><PageHead title="Reports & exports" lede="Review placement summaries and shortlists. Export files are saved to the project’s data folder." controls={needsCompany&&companies.length>0?<Picker kind="company" records={companies} value={id} onChange={setCompanyId}/>:null}/><div className="toolbar"><div><p className="control-label">Report</p><div className="report-switch" role="group" aria-label="Report">{reports.map(([value,label])=><button className="report-option" key={value} data-report={value} aria-pressed={name===value} onClick={()=>setName(value)}>{label}</button>)}</div></div></div><div className="columns report-layout"><div className="stack"><div id="report-table" role="region" aria-label="Report table">{needsCompany&&!companies.length?<Panel title="Report" meta="No company"><EmptyState title="There are no companies yet" note="Add a company before opening this report."><a className="btn" href="#companies">Open the company register</a></EmptyState></Panel>:<ReportTable name={name} companyId={id}/>}</div></div><div className="stack"><ExportPanel/></div></div></>;
}
function ReportTable({name,companyId}) {
  const resource=useResource(signal=>api('GET','/api/report',{name,companyId},signal),[name,companyId]);
  return <Resource resource={resource} title="Report">{table=><Panel title={table.title} meta={plural(table.rows.length,'row')} flush>{table.rows.length?<div className={'table-scroll'+(table.headers.length===2?' report-pairs':'')}><table className="ledger"><thead><tr>{table.headers.map((heading,i)=><th key={i}>{heading}</th>)}</tr></thead><tbody>{table.rows.map((row,i)=><tr key={i}>{row.map((cell,j)=><td key={j}>{cell}</td>)}</tr>)}</tbody></table></div>:<EmptyState title="This report has no rows yet" note="Import students and companies, or run a placement drive on the stored register."/>}</Panel>}</Resource>;
}
function ExportPanel() {
  const task=useTask();const [receipt,setReceipt]=useState(null);
  return <section className="panel"><header className="panel-head"><h2 className="panel-title">Export files</h2><span className="panel-meta">written into the data folder</span></header><div className="export-list">{exports.map(([what,title,note,label])=><div className="export-item" key={what}><div><h3 className="export-title">{title}</h3><p className="export-note">{note}</p></div><ActionButton data-export={what} pending={task.pending} onClick={()=>task.run(async()=>setReceipt(await api('POST','/api/export',{what})))}>{label}</ActionButton></div>)}</div>{receipt&&<div className="panel-body" id="export-result"><div className="receipt"><p className="receipt-title">{receipt.message}</p><p className="field-hint">Inside the data folder:</p><ul className="receipt-paths">{receipt.files.map(file=><li className="receipt-path" key={file}>{file}</li>)}</ul></div></div>}</section>;
}
