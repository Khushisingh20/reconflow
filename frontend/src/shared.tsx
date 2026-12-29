import { useEffect, useState, type ReactNode } from 'react'
import { AlertCircle, ArrowRight, CheckCircle2, ChevronLeft, ChevronRight, ClipboardList, Inbox, Layers3, LoaderCircle, TriangleAlert } from 'lucide-react'
import { totals, type Summary } from './api'

export const count = (n: number) => n.toLocaleString('en-US')
export const date = (s: string) => new Date(s).toLocaleString('en-GB', { day:'numeric', month:'short', year:'numeric', hour:'2-digit', minute:'2-digit' })
export function Load<T>({load, children}: {load: (signal: AbortSignal) => Promise<T>, children: (data: T) => ReactNode}) {
  const [state, set] = useState<{data?: T; error?: string}>({})
  const [attempt, retry] = useState(0)
  useEffect(() => {
    const controller = new AbortController()
    set({})
    load(controller.signal).then(data => {
      if (!controller.signal.aborted) set({data})
    }).catch(error => {
      if (!controller.signal.aborted) set({error: error.message})
    })
    return () => controller.abort()
  }, [load, attempt])
  if (state.error) return <div role="alert" className="panel empty"><AlertCircle className="text-rose-600"/><strong>{state.error}</strong><button className="btn" onClick={() => retry(attempt+1)}>Try again</button></div>
  if (state.data === undefined) return <div role="status" className="panel empty"><LoaderCircle className="animate-spin text-emerald-600"/>Loading reports…</div>
  return children(state.data)
}

export function Empty({title, children}: {title: string; children?: ReactNode}) {
  return <div className="empty"><Inbox size={32}/><strong>{title}</strong>{children}</div>
}

export function Metrics({rows, details=false}: {rows: Summary[]; details?: boolean}) {
  const {total,matched,unmatched,duplicate} = totals(rows)
  const cards = [
    {label:'Reconciliations', value:rows.length, Icon:ClipboardList, color:'blue'},
    {label:'Transactions', value:total, Icon:Layers3, color:'purple'},
    {label:'Matched', value:matched, Icon:CheckCircle2, color:'green'},
    {label:'Unmatched', value:unmatched, Icon:TriangleAlert, color:'amber'},
  ]
  if (details) cards.push({...cards.shift()!, label:'Duplicate IDs',value:duplicate})
  return <div className="grid grid-cols-2 gap-3 lg:grid-cols-4 lg:gap-5">
    {cards.map(({label,value,Icon,color}) => <div key={label} className="panel metric">
      <div><span>{label}</span><strong>{count(value)}</strong></div><i className={color}><Icon size={21}/></i>
    </div>)}
  </div>
}

export function Reports({rows}: {rows: Summary[]}) {
  return <div className="overflow-x-auto">
    <div className="sm:hidden">{rows.map(r => (
      <a className="block border-t border-slate-100 p-4 text-sm" key={r.id} href={'#report/'+r.id}>
        <div className="flex justify-between items-center"><strong className="text-emerald-700">{r.id.slice(0,8)}</strong>
          <span className={'badge '+(r.status==='MATCHED'?'green':'amber')}>{r.status==='MATCHED'?'Matched':'Has exceptions'}</span>
        </div>
        <p className="mt-2">{date(r.createdAt)} · {count(totals([r]).total)} transactions</p>
      </a>
    ))}</div>
    <table className="hidden sm:table"><thead><tr>
    {['Report ID','Created','Transactions','Matched','Unmatched','Status',''].map(t => <th key={t}>{t}</th>)}
  </tr></thead><tbody>{rows.map(r => {
    const {total,unmatched} = totals([r])
    return <tr key={r.id}>
      <td><a className="report-link" title={r.id} href={'#report/'+r.id}>{r.id.slice(0,8)}</a></td>
      <td>{date(r.createdAt)}</td><td>{count(total)}</td><td className="text-emerald-700">{count(r.matchedCount)}</td>
      <td>{count(unmatched)}</td><td><span className={'badge '+(unmatched?'amber':'green')}>{unmatched?'Has exceptions':'Matched'}</span></td>
      <td><a aria-label={'Open report '+r.id} href={'#report/'+r.id}><ArrowRight size={16}/></a></td>
    </tr>
  })}</tbody></table></div>
}

export function Pager({page,pages,change}: {page:number;pages:number;change:(n:number)=>void}) {
  return <div className="flex items-center justify-end gap-3 p-4 text-sm text-slate-600">
    Page {page+1} of {pages}
    <button className="btn" aria-label="Previous page" disabled={!page} onClick={()=>change(page-1)}><ChevronLeft size={16}/></button>
    <button className="btn" aria-label="Next page" disabled={page+1>=pages} onClick={()=>change(page+1)}><ChevronRight size={16}/></button>
  </div>
}
