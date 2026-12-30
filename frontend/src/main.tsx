import { lazy, Suspense, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowLeftRight, ChevronRight, FileUp, History as Clock, LayoutDashboard, Menu, PanelLeft, Plus, RefreshCw, X } from 'lucide-react'
import '@fontsource-variable/inter'
import './style.css'
import History, { Detail } from './History'
import Upload from './Upload'
import { Auth, Profile } from './Auth'
import { accountCounts, type Account } from './api'
import { Load } from './shared'
import { Users, ListChecks } from 'lucide-react'
import { Exceptions, CasePage } from './Exceptions'

const Dashboard = lazy(() => import('./Dashboard'))
function App({user,logout}:{user:Account;logout:()=>void}){
  const demo=user.role==='DEMO'
  const canUpload=user.role==='ANALYST'||user.role==='ADMIN'
  const links = [
  {id:'dashboard', name:'Dashboard', Icon:LayoutDashboard},
  ...(canUpload?[{id:'new', name:'New reconciliation', Icon:FileUp}]:[]),
  {id:'history', name:'History', Icon:Clock},
  {id:'exceptions', name:user.role==='REVIEWER'?'Review queue':'Exceptions', Icon:ListChecks},
  ...(user.role==='ADMIN'?[{id:'accounts',name:'Accounts',Icon:Users}]:[]),
  ]
  const [route,setRoute]=useState(location.hash.slice(1))
  const [open,toggle]=useState(false)
  const [revision,refresh]=useState(0)
  useEffect(()=>{
    function navigate(){
      setRoute(location.hash.slice(1))
      toggle(false)
      window.scrollTo(0,0)
    }
    const close=(e:KeyboardEvent)=>{if(e.key==='Escape') toggle(false)}
    window.addEventListener('hashchange',navigate)
    window.addEventListener('keydown',close)
    return ()=>{window.removeEventListener('hashchange',navigate);window.removeEventListener('keydown',close)}
  },[])
  const [view,id]=route.split('/')
  const active=view==='report'?'history':view==='exception'?'exceptions':view||'dashboard'
  return <>
    {open&&<button className="veil" aria-label="Close navigation" onClick={()=>toggle(false)}/>}
    <aside className={open?'shown':''}>
      <a href="#dashboard" className="brand"><span><ArrowLeftRight size={22} strokeWidth={2.7}/></span>ReconFlow</a>
      <div className="caption">Workspace</div>
      <nav>{links.map(({id,name,Icon})=><a key={id} aria-current={active===id?'page':undefined} href={'#'+id} onClick={()=>toggle(false)}><Icon size={18}/>{name}</a>)}</nav>
      <div className="mt-auto border-t border-white/10 pt-5 text-xs leading-5 text-slate-400">Payment Reconciliation Platform</div>
    </aside>
    <div className="workspace">
      <header>
        <button className="mobile" aria-label="Open navigation" onClick={()=>toggle(!open)}>{open?<X/>:<Menu/>}</button>
        <div className="crumb"><PanelLeft size={17}/> Workspace <ChevronRight size={14}/><strong>{view==='report'?'Report details':links.find(l=>l.id===active)?.name}</strong></div>
        <div className="flex items-center gap-3 ml-auto">{view!=='new'&&<>
          <button className="btn" title="Refresh data" aria-label="Refresh data" onClick={()=>refresh(revision+1)}><RefreshCw size={16}/></button>
          {canUpload&&<a href="#new" className="btn primary"><Plus size={17}/>New reconciliation</a>}</>}
          {demo?<strong className="text-xs text-emerald-700">Read-only demo</strong>:<Profile user={user} logout={logout}/>}
        </div>
      </header>
      <main key={route+revision}><Suspense fallback={<div role="status" className="panel empty">Loading dashboard…</div>}>
        {view==='new'&&canUpload?<Upload/>:view==='history'?<History/>:view==='report'&&id?<Detail id={id}/>:
          view==='exceptions'?<Exceptions user={user}/>:view==='exception'&&id?<CasePage user={user} id={id}/>:
          view==='accounts'&&user.role==='ADMIN'?<>
            <h1>Accounts</h1><Load load={accountCounts}>{counts=><section className="panel">
              <h2>Registered accounts by role</h2>
              <table><thead><tr><th>Role</th><th>Accounts</th></tr></thead>
                <tbody>{counts.map(c=><tr key={c.role}><td>{c.role}</td><td>{c.count}</td></tr>)}</tbody>
              </table></section>}</Load></>:<Dashboard canUpload={canUpload} demo={demo}/>}
      </Suspense></main>
    </div>
  </>
}
createRoot(document.getElementById('root')!).render(
  <Auth>{(user,logout)=><App key={user.username+user.role} user={user} logout={logout}/>}</Auth>
)
