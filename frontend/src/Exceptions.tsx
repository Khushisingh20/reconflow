import { useCallback, useState, type FormEvent } from 'react'
import { ArrowLeft, ArrowRight, Check, Search, Send, X } from 'lucide-react'
import { labels, workflow, type Account, type Row } from './api'
import { count, date, Empty, Load, Pager } from './shared'
import { Badge, Evidence } from './TransactionTable'

const states = {OPEN:'Open', PENDING_REVIEW:'Pending review', RESOLVED:'Resolved', REJECTED:'Rejected'}
const colors = {OPEN:'purple', PENDING_REVIEW:'amber', RESOLVED:'green', REJECTED:'red'}
type Status = keyof typeof states
type Item = {
  id:string; transactionId:string; reason:Row['status']; maker:string; reviewer:string|null
  status:Status; version:number; updatedAt:string
}
type Event = {
  actor:string; timestamp:string; previousStatus:Status|null; newStatus:Status
  reviewer:string|null; comments:string
}
type Detail = {item:Item; transaction:Row; events:Event[]}
type Queue = {content:Item[]; totalPages:number; totalElements:number}
type Counts = {open:number; pendingReview:number; resolved:number; rejected:number}
const stats=(signal:AbortSignal)=>workflow<Counts>('/stats',signal)
const reviewers=(signal:AbortSignal)=>workflow<string[]>('/reviewers',signal)

function State({status}:{status:Status}){
  return <span className={'badge '+colors[status]}>{states[status]}</span>
}

export function WorkflowStats({reviewer}:{reviewer:boolean}){
  return <Load load={stats}>{data=><section className="panel">
    <div className="section-head"><h2>{reviewer?'Assigned exceptions':'Exception workflow'} · All time</h2>
      <a href="#exceptions">{reviewer?'Review queue':'Exceptions'} <ArrowRight size={15}/></a></div>
    <div className="grid grid-cols-2 gap-4 px-6 pb-5 lg:grid-cols-4">
      {([['OPEN',data.open],['PENDING_REVIEW',data.pendingReview],['RESOLVED',data.resolved],['REJECTED',data.rejected]] as const)
        .map(([status,value])=><div key={status} className="flex flex-wrap items-center gap-2">
          <State status={status}/><strong>{count(value)}</strong>
        </div>)}
    </div>
  </section>}</Load>
}

export function Exceptions({user}:{user:Account}){
  const review=user.role==='REVIEWER'
  const [status,setStatus]=useState(review?'PENDING_REVIEW':'')
  const [reason,setReason]=useState('')
  const [q,setSearch]=useState('')
  const [page,setPage]=useState(0)
  const load=useCallback((signal:AbortSignal)=>{
    const params=new URLSearchParams({q,reason,page:String(page),size:'20'})
    if(status)params.set('status',status)
    return workflow<Queue>('?'+params,signal)
  },[page,q,status,reason])
  return <>
    <div><h1>{review?'Review queue':'Exceptions'}</h1>
      <p>{review?'Review exceptions assigned to you.':'Track unmatched transactions across your reports.'}</p>
    </div>
    <section className="panel">
      <div className="flex flex-wrap gap-3 p-5">
        <label className="btn"><Search size={16}/><input placeholder="Search transaction ID" aria-label="Search transaction ID" maxLength={64}
          value={q} onChange={e=>{setSearch(e.target.value);setPage(0)}}/></label>
        <select aria-label="Workflow status" className="btn" value={status} onChange={e=>{setStatus(e.target.value);setPage(0)}}>
          <option value="">All workflow statuses</option>
          {Object.entries(states).map(([k,v])=><option key={k} value={k}>{v}</option>)}
        </select>
        <select aria-label="Exception type" className="btn" value={reason} onChange={e=>{setReason(e.target.value);setPage(0)}}>
          <option value="">All exception types</option>
          {Object.entries(labels).filter(([k])=>k!=='MATCH').map(([k,v])=><option key={k} value={k}>{v}</option>)}
        </select>
      </div>
      <Load load={load}>{data=>data.content.length?<>
        <div className="overflow-x-auto"><table>
          <thead><tr><th>Transaction ID</th><th>Exception</th><th>Workflow</th><th>{review?'Analyst':'Reviewer'}</th><th>Updated</th><th>Action</th></tr></thead>
          <tbody>{data.content.map(c=><tr key={c.id}>
            <td><a className="report-link" href={'#exception/'+c.id}>{c.transactionId}</a></td>
            <td><Badge status={c.reason}/></td><td><State status={c.status}/></td>
            <td>{review?c.maker:c.reviewer||'Unassigned'}</td><td>{date(c.updatedAt)}</td>
            <td><a className="report-link" href={'#exception/'+c.id}>{review&&c.status==='PENDING_REVIEW'?'Review':'View details'}</a></td>
          </tr>)}</tbody>
        </table></div>
        <div className="flex flex-wrap items-center justify-between pl-5"><p>{count(data.totalElements)} exceptions</p>
          <Pager page={page} pages={data.totalPages} change={setPage}/></div>
      </>:<Empty title="No exceptions match this view"/>}</Load>
    </section>
  </>
}

export function ResolutionForm({item,user,done}:{item:Item;user:Account;done:(d:Detail)=>void}){
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [decision,choose]=useState<'APPROVE'|'REJECT'>('APPROVE')
  const review=user.role==='REVIEWER' && user.username===item.reviewer && user.username!==item.maker && item.status==='PENDING_REVIEW'
  const submit=user.role==='ANALYST' && user.username===item.maker && ['OPEN','REJECTED'].includes(item.status)
  if(!submit&&!review)return null
  async function send(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    if(busy)return
    const form=new FormData(e.currentTarget)
    const comments=String(form.get('comments')).trim()
    if(!comments&&(submit||decision==='REJECT')){
      setError(submit?'Enter your investigation and proposed resolution.':'Explain why this resolution needs correction.')
      return
    }
    if(submit&&!form.get('reviewer')){setError('Select a reviewer.');return}
    setBusy(true);setError('')
    try{
      const data={version:item.version,comments,...(submit?{reviewer:form.get('reviewer')}:{decision})}
      done(await workflow<Detail>('/'+item.id+(submit?'/submit':'/decision'),undefined,data))
    }catch(e){setError(e instanceof Error?e.message:'Request failed. Try again.')}
    finally{setBusy(false)}
  }
  const reject=review&&decision==='REJECT'
  return <form onSubmit={send} className="panel grid gap-4 p-5">
    <h3 className="mb-0!">{review?'Review resolution':item.status==='REJECTED'?'Correct resolution':'Propose resolution'}</h3>
    {submit?<Load load={reviewers}>{names=>names.length?
      <label className="grid gap-2 text-sm">Assigned reviewer
        <select className="btn w-full" name="reviewer" defaultValue={names.includes(item.reviewer||'')?item.reviewer! : ''} required>
          <option value="">Choose a reviewer</option>{names.map(n=><option key={n}>{n}</option>)}
        </select>
      </label>:<p>No eligible reviewers. Ask the local operator to configure a reviewer account.</p>}</Load>:
      <div className="flex gap-3">{(['APPROVE','REJECT'] as const).map(choice=>
        <button type="button" key={choice} aria-pressed={decision===choice} className={'btn flex-1 '+(decision===choice?'primary':'')}
          onClick={()=>{choose(choice);setError('')}}>{choice==='APPROVE'?<><Check size={16}/>Approve</>:<><X size={16}/>Reject</>}</button>)}</div>}
    <label className="grid gap-2 text-sm">{submit?'Investigation and resolution':reject?'Rejection reason':'Comments (optional)'}
      <textarea className="border border-slate-200 rounded-lg p-3" name="comments" rows={4} maxLength={2000} required={submit||reject}/>
    </label>
    {error&&<p className="error" role="alert">{error}</p>}
    <button className="btn primary" disabled={busy}><Send size={16}/>{busy?'Saving…':submit?'Submit for review':reject?'Confirm rejection':'Confirm approval'}</button>
  </form>
}

function CaseDetail({initial,user}:{initial:Detail;user:Account}){
  const [data,update]=useState(initial)
  const {item,events,transaction}=data
  return <>
    <div className="heading"><div className="min-w-0">
      <a href="#exceptions" className="back"><ArrowLeft size={16}/>{user.role==='REVIEWER'?'Review queue':'Exceptions'}</a>
      <h1 className="break-all">{item.transactionId}</h1>
      <p className="break-all">Owner · {item.maker} &nbsp; Reviewer · {item.reviewer||'Unassigned'}</p>
    </div><div role="status"><State status={item.status}/></div></div>
    <div className="grid gap-5 lg:grid-cols-2 items-start">
      <div className="space-y-4 min-w-0 case-evidence"><Evidence row={transaction}/></div>
      <div className="space-y-5 min-w-0">
        <ResolutionForm key={item.version} user={user} item={item} done={update}/>
        <section className="panel"><h2>Audit history</h2>
          <ol className="px-6 pb-5 divide-y divide-slate-100">{events.map((event,i)=>
            <li key={i} className="py-4 space-y-2 break-words">
              <div className="flex items-center flex-wrap gap-2">
                {event.previousStatus&&<><State status={event.previousStatus}/><ArrowRight size={14}/></>}<State status={event.newStatus}/>
              </div>
              <p><strong>{event.actor}</strong> · {date(event.timestamp)}</p>
              {event.reviewer&&event.newStatus==='PENDING_REVIEW'&&<p>Assigned to {event.reviewer}</p>}
              {event.comments&&<div className="text-sm whitespace-pre-wrap">{event.comments}</div>}
            </li>)}</ol>
        </section>
      </div>
    </div>
  </>
}

export function CasePage({user,id}:{user:Account;id:string}){
  const load=useCallback((signal:AbortSignal)=>workflow<Detail>('/'+encodeURIComponent(id),signal),[id])
  return <Load load={load}>{data=><CaseDetail initial={data} user={user}/>}</Load>
}
