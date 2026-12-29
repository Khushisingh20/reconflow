import { useCallback, useState } from 'react'
import { ArrowLeft, Download, Search } from 'lucide-react'
import { csv, detail, historyPage, labels, type Report } from './api'
import { count, date, Empty, Load, Metrics, Pager, Reports } from './shared'

export default function History(){
  const [status,setStatus]=useState('')
  const [page,setPage]=useState(0)
  const load=useCallback((signal:AbortSignal)=>historyPage(page,10,status,signal),[page,status])
  return <>
    <div className="heading"><div><h1>History</h1><p>Review saved reconciliation reports.</p></div>
      <select aria-label="Report status" className="btn" value={status} onChange={e=>{setStatus(e.target.value);setPage(0)}}>
        <option value="">All statuses</option><option value="MATCHED">Matched</option><option value="HAS_EXCEPTIONS">Has exceptions</option>
      </select>
    </div>
    <Load load={load}>{data=><section className="panel">
      {data.content.length ? <><h2>Reports ({count(data.page.totalElements)})</h2><Reports rows={data.content}/>
        <Pager page={page} pages={data.page.totalPages} change={setPage}/></>:<Empty title="No reports match this filter"/>}
    </section>}</Load>
  </>
}

function download(report:Report){
  const link=document.createElement('a')
  link.download='reconflow-'+report.id+'.csv'
  link.href=URL.createObjectURL(new Blob([csv(report.results)],{type:'text/csv;charset=utf-8'}))
  link.click()
  setTimeout(()=>URL.revokeObjectURL(link.href),1000)
}

export function Transactions({report}:{report:Report}){
  const [search,setSearch]=useState('')
  const [status,setStatus]=useState('')
  const [page,setPage]=useState(0)
  const term=search.trim().toLowerCase()
  const rows=report.results.filter(r=>(!status||r.status===status)&&r.id.toLowerCase().includes(term))
  return <>
    <div className="heading"><div><a href="#history" className="back"><ArrowLeft size={15}/>History</a>
      <h1>Report {report.id.slice(0,8)}</h1><p className="break-all">{date(report.createdAt)} · {report.id}</p></div>
      <button className="btn primary" onClick={()=>download(report)}><Download size={16}/>Export all CSV</button>
    </div>
    <Metrics rows={[report]} details/>
    <section className="panel">
      <div className="section-head"><h2>Transactions ({count(rows.length)})</h2>
        <div className="flex flex-wrap gap-2">
          <label className="btn"><Search size={15}/><input aria-label="Search transaction ID" placeholder="Search transaction ID" value={search} onChange={e=>{setSearch(e.target.value);setPage(0)}}/></label>
          <select className="btn" aria-label="Transaction status" value={status} onChange={e=>{setStatus(e.target.value);setPage(0)}}>
            <option value="">All statuses</option>{Object.entries(labels).map(([k,v])=><option key={k} value={k}>{v}</option>)}
          </select>
        </div>
      </div>
      {rows.length ? <><table className="transactions"><thead><tr><th>Transaction ID</th><th>Status</th></tr></thead>
        <tbody>{rows.slice(page*20,page*20+20).map(r=><tr key={r.id}><td>{r.id}</td>
          <td><span className={'badge '+(r.status==='MATCH'?'green':r.status.startsWith('MISSING')?'purple':r.status==='DUPLICATE_ID'?'red':'amber')}>{labels[r.status]}</span></td>
        </tr>)}</tbody></table>
        <Pager page={page} pages={Math.ceil(rows.length/20)} change={setPage}/></>:
        <Empty title={report.results.length?'No transactions match your filters':'This report contains no transactions'}/>}
    </section>
  </>
}

export function Detail({id}:{id:string}){
  const load=useCallback((signal:AbortSignal)=>detail(id,signal),[id])
  return <Load load={load}>{report=><Transactions report={report}/>}</Load>
}
