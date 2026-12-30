import { useCallback, useState } from 'react'
import { ArrowRight, CalendarDays, Plus } from 'lucide-react'
import { BarChart, Bar, Cell, Pie, PieChart, ResponsiveContainer, XAxis, YAxis, Tooltip, LabelList } from 'recharts'
import { recent, totals, type Summary } from './api'
import { count, Empty, Load, Metrics, Reports } from './shared'
import { WorkflowStats } from './Exceptions'

function Charts({rows}: {rows:Summary[]}) {
  const t = totals(rows)
  const slices = [
    {name:'Matched',value:t.matched,fill:'#059669'},
    {name:'Unmatched',value:t.unmatched,fill:'#fbbf24'},
  ]
  const issues = [
    {name:'Mismatches', value:t.mismatch, fill:'#f59e0b'},
    {name:'Missing ledger', value:rows.reduce((n,r)=>n+r.missingLedgerCount,0),fill:'#6486ef'},
    {name:'Missing settlement',value:rows.reduce((n,r)=>n+r.missingSettlementCount,0),fill:'#9267dc'},
    {name:'Duplicate IDs',value:t.duplicate,fill:'#f0737a'},
  ]
  return <div className="charts">
    <section className="panel"><h2>Match rate</h2>
      {!t.total ? <Empty title="No transactions"/> : <div className="ring-wrap">
        <div className="relative size-44 shrink-0">
          <PieChart width={176} height={176}>
            <Pie data={slices} dataKey="value" innerRadius={65} outerRadius={85} startAngle={90} endAngle={-270} strokeWidth={2} isAnimationActive={false}/>
          </PieChart>
          <div className="absolute inset-0 flex flex-col items-center justify-center"><b className="text-2xl">{+(100*t.matched/t.total).toFixed(1)}%</b><span className="muted">Matched</span></div>
        </div>
        <div className="grid gap-5">{slices.map(s=><div key={s.name}><span className="muted flex items-center gap-2"><i className="size-2.5 rounded-full" style={{background:s.fill}}/>{s.name}</span><strong className="ml-4 text-xl">{count(s.value)}</strong></div>)}</div>
      </div>}
    </section>
    <section className="panel"><h2>Exception breakdown</h2>
      {!t.unmatched ? <Empty title="No exceptions"/> : <div className="h-[208px] px-4">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={issues} layout="vertical" margin={{left:0,right:38,top:4,bottom:4}}>
            <XAxis type="number" hide domain={[0,'dataMax']}/>
            <YAxis type="category" dataKey="name" width={145} axisLine={false} tickLine={false} tick={{fontSize:12,fill:'#46556c'}}/>
            <Tooltip cursor={false} formatter={value=>[value,'Transactions']}/>
            <Bar dataKey="value" barSize={13} radius={5} background={{fill:'#f1f5f9',radius:5}} isAnimationActive={false}>
              {issues.map(i=><Cell key={i.name} fill={i.fill}/>)}
              <LabelList dataKey="value" position="right" fill="#24334c" fontSize={12}/>
            </Bar>
          </BarChart>
        </ResponsiveContainer>
      </div>}
    </section>
  </div>
}

export default function Dashboard({canUpload,demo=false}:{canUpload:boolean;demo?:boolean}){
  const [days,setDays]=useState(30)
  const load=useCallback((signal:AbortSignal)=>{
    const start=new Date()
    start.setHours(0,0,0,0)
    start.setDate(start.getDate()-days+1)
    return recent(demo?0:start.getTime(),signal)
  },[days,demo])
  return <>
    <div className="heading"><div><h1>Dashboard</h1><p>Monitor payment reconciliation and exceptions.</p></div>
      {demo?<span className="muted">Synthetic data - All time</span>:<label className="btn"><CalendarDays size={16}/><select aria-label="Date range" value={days} onChange={e=>setDays(+e.target.value)}>
        {[7,30,90].map(d=><option key={d} value={d}>Last {d} days</option>)}
      </select></label>}
    </div>
    <WorkflowStats reviewer={!canUpload&&!demo}/>
    <Load load={load}>{rows=>rows.length ? <>
      <Metrics rows={rows}/><Charts rows={rows}/>
      <section className="panel"><div className="section-head"><h2>Recent reconciliations</h2><a href="#history">View all <ArrowRight size={15}/></a></div><Reports rows={rows.slice(0,5)}/></section>
    </>:<div className="panel"><Empty title="No reports in this period">{canUpload && <a className="btn primary" href="#new"><Plus size={16}/>New reconciliation</a>}</Empty></div>}</Load>
  </>
}
