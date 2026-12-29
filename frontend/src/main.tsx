import { lazy, Suspense, useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import { ArrowLeftRight, ChevronRight, FileUp, History as Clock, LayoutDashboard, Menu, PanelLeft, Plus, RefreshCw, X } from 'lucide-react'
import '@fontsource-variable/inter'
import './style.css'
import History, { Detail } from './History'
import Upload from './Upload'

const Dashboard = lazy(() => import('./Dashboard'))
const links = [
  {id:'dashboard', name:'Dashboard', Icon:LayoutDashboard},
  {id:'new', name:'New reconciliation', Icon:FileUp},
  {id:'history', name:'History', Icon:Clock},
]
function App(){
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
  const active=view==='report'?'history':view||'dashboard'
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
          <a href="#new" className="btn primary"><Plus size={17}/>New reconciliation</a></>}
        </div>
      </header>
      <main key={route+revision}><Suspense fallback={<div role="status" className="panel empty">Loading dashboard…</div>}>
        {view==='new'?<Upload/>:view==='history'?<History/>:view==='report'&&id?<Detail id={id}/>:<Dashboard/>}
      </Suspense></main>
    </div>
  </>
}
createRoot(document.getElementById('root')!).render(<App/>)
