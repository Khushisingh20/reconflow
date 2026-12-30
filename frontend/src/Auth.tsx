import { useEffect, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { ArrowLeftRight, ArrowRight, ChevronDown, LockKeyhole, LogOut, UserRound } from 'lucide-react'
import { authenticate, session, type Account } from './api'

export function SignIn({onLogin,expired}:{onLogin:()=>void;expired:boolean}){
  const [register,setRegister]=useState(false)
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [created,setCreated]=useState(false)
  const [username,setUsername]=useState('')
  async function submit(e:FormEvent<HTMLFormElement>){
    e.preventDefault()
    const data=new FormData(e.currentTarget)
    const password=String(data.get('password'))
    setCreated(false)
    if(!/^[a-zA-Z0-9][a-zA-Z0-9_.-]{2,47}$/.test(username)){
      setError('Use 3–48 letters, digits, dots, underscores or hyphens. Start with a letter or digit.')
      return
    }
    if(register && (!password.trim() || password.length<12 || new TextEncoder().encode(password).length>72)){
      setError('Use at least 12 characters and at most 72 UTF-8 bytes.')
      return
    }
    if(register && password!==data.get('confirm')){
      setError('Passwords do not match.')
      return
    }
    setError('');setBusy(true)
    try{
      await authenticate(register?'register':'login',username,password)
      if(register){setCreated(true);setRegister(false)}
      else onLogin()
    }catch(e){setError(e instanceof Error?e.message:'Unable to connect. Please try again.')}
    finally{setBusy(false)}
  }
  return <div className="auth-page">
    <div className="w-full max-w-[430px]">
      <div className="brand text-white justify-center"><span><ArrowLeftRight size={22}/></span>ReconFlow</div>
      <section className="panel p-7 sm:p-9">
        <h1>{register?'Create account':'Sign in'}</h1>
        <p>{register?'New accounts start with analyst access.':'Access your payment reconciliation workspace.'}</p>
        <form className="mt-6 grid gap-4" onSubmit={submit}>
          <label>Username<div><UserRound size={17}/><input autoComplete="username" name="username" required value={username} maxLength={48} onChange={e=>setUsername(e.target.value)} placeholder="Your username"/></div></label>
          <label>Password<div><LockKeyhole size={17}/><input key={String(register)} type="password" name="password" required autoComplete={register?'new-password':'current-password'} placeholder={register?'At least 12 characters':'Your password'}/></div></label>
          {register&&<label>Confirm password<div><LockKeyhole size={17}/><input required name="confirm" type="password" autoComplete="new-password" placeholder="Repeat password"/></div></label>}
          {error?<p role="alert" className="error">{error}</p>:created?<p role="status" className="text-emerald-700!">Account created. Sign in to continue.</p>:expired&&!register&&<p role="status">Your session expired. Please sign in again.</p>}
          <button className="btn primary h-11" disabled={busy}>{busy?'Please wait…':register?'Create account':'Sign in'}<ArrowRight size={16}/></button>
        </form>
        <p className="mt-6 text-center">{register?'Already registered?':'New to ReconFlow?'}{' '}
          <button className="text-emerald-700 font-semibold" disabled={busy} onClick={()=>{setRegister(!register);setCreated(false);setError('')}}>{register?'Sign in':'Create account'}</button>
        </p>
      </section>
      <div className="text-center mt-6 text-sm text-slate-400">Payment Reconciliation Platform</div>
    </div>
  </div>
}

export function Profile({user,logout}:{user:Account;logout:()=>void}){
  return <details className="relative">
    <summary className="btn cursor-pointer" aria-label="User menu"><span className="font-bold text-emerald-700">{user.username[0].toUpperCase()}</span><ChevronDown size={14}/></summary>
    <div className="panel absolute right-0 top-12 z-10 w-56 p-4 shadow-lg!">
      <strong className="break-all">{user.username}</strong><p className="mt-1 mb-4">{user.role}</p>
      <button className="btn w-full" onClick={logout}><LogOut size={15}/>Sign out</button>
    </div>
  </details>
}

export function Auth({children}:{children:(user:Account,logout:()=>void)=>ReactNode}){
  const [user,setUser]=useState<Account|null>()
  const [expired,setExpired]=useState(false)
  const [failed,setFailed]=useState(false)
  const [version,refresh]=useState(0)
  const channel=useRef<BroadcastChannel|null>(null)
  const notifyOthers=useRef(false)
  const check=()=>refresh(n=>n+1)
  useEffect(()=>{
    const controller=new AbortController()
    session(controller.signal).then(next=>{
      if(controller.signal.aborted)return
      setFailed(false)
      if(user&&!next)setExpired(true)
      setUser(next)
      // Refresh the session cookie and CSRF token before other tabs request them.
      if(notifyOthers.current){
        notifyOthers.current=false
        channel.current?.postMessage('changed')
      }
    }).catch(()=>{if(!controller.signal.aborted)setFailed(true)})
    return ()=>controller.abort()
  },[version])
  useEffect(()=>{
    const updates=new BroadcastChannel('reconflow-session')
    channel.current=updates
    updates.onmessage=()=>{setUser(undefined);check()}
    window.addEventListener('session-check',check)
    window.addEventListener('focus',check)
    return ()=>{updates.close();window.removeEventListener('session-check',check);window.removeEventListener('focus',check)}
  },[])
  function changed(){
    notifyOthers.current=true
    setUser(undefined);setExpired(false);check()
  }
  async function logout(){
    try{
      await authenticate('logout')
      location.hash='dashboard'
      changed()
    }catch{setFailed(true)}
  }
  if(failed)return <div className="empty min-h-screen!">Could not confirm your session.<button className="btn" onClick={check}>Retry</button></div>
  if(user===undefined)return <div className="empty min-h-screen!" role="status">Checking session…</div>
  if(!user)return <SignIn expired={expired} onLogin={changed}/>
  return children(user,logout)
}
