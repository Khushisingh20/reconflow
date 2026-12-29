import { useState } from 'react'
import { ArrowRight, Download, FileCheck2, LoaderCircle, UploadCloud, X } from 'lucide-react'
import { submit } from './api'

function Drop({name,file,change,disabled}:{name:string;file?:File;change:(file?:File)=>void;disabled:boolean}){
  const [over,setOver]=useState(false)
  const [error,setError]=useState('')
  function accept(files:FileList){
    if(disabled || !files.length) return
    const f=files[0]
    const message=files.length!==1 || !/\.csv$/i.test(f.name) ? 'Choose one CSV file.' :
      !f.size ? 'The file is empty.' : f.size>1048576 ? 'The file exceeds 1 MiB.' : ''
    setError(message)
    change(message ? undefined : f)
  }
  return <div className="relative min-w-0">
    <h3>{name}</h3>
    <label className={'drop '+(over || file?'active':'')}
      onDragOver={e=>{e.preventDefault();setOver(true)}} onDragLeave={()=>setOver(false)}
      onDrop={e=>{e.preventDefault();setOver(false);accept(e.dataTransfer.files)}}>
      <input className="sr-only" type="file" aria-label={name} disabled={disabled} accept=".csv,text/csv" onChange={e=>{if(e.target.files) accept(e.target.files); e.target.value=''}}/>
      {file?<FileCheck2/>:<UploadCloud/>}
      <strong className="max-w-full truncate">{file?.name || 'Drop CSV here or browse'}</strong>
      <span className="muted">{file?Math.ceil(file.size/1024)+' KB · Click to replace':'CSV only · Max 1 MiB'}</span>
    </label>
    {file && <button className="absolute right-3 top-12" disabled={disabled} aria-label={'Remove '+name} onClick={()=>change()}><X size={17}/></button>}
    {error && <p role="alert" className="error">{error}</p>}
  </div>
}

export default function Upload(){
  const [ledger,setLedger]=useState<File>()
  const [settlement,setSettlement]=useState<File>()
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  async function run(){
    if(!ledger || !settlement || busy) return
    setBusy(true);setError('')
    try {
      const report=await submit(ledger,settlement)
      location.hash='report/'+report.id
    } catch(e) {
      setError(e instanceof Error ? e.message : 'Upload failed. Try again.')
    } finally {setBusy(false)}
  }
  return <>
    <div><h1>New reconciliation</h1><p>Compare your internal ledger with the settlement report.</p></div>
    <section className="panel p-6">
      <div className="grid gap-6 md:grid-cols-2">
        <Drop name="Ledger" disabled={busy} file={ledger} change={file=>{setLedger(file);setError('')}}/>
        <Drop name="Settlement" disabled={busy} file={settlement} change={file=>{setSettlement(file);setError('')}}/>
      </div>
      <p className="my-6 rounded-lg bg-slate-50 p-4 leading-6">Use UTF-8 CSV with the exact header <code>id,currency,amount</code>. Use INR, USD or EUR and positive amounts with up to two decimals. No quotes or extra spaces. Identical uploads reopen the saved report.</p>
      {error && <p role="alert" className="error">{error}</p>}
      <div className="flex justify-end"><button className="btn primary" disabled={!ledger||!settlement||busy} onClick={run}>
        {busy?<><LoaderCircle size={16} className="animate-spin"/>Reconciling…</>:<>Run reconciliation <ArrowRight size={16}/></>}
      </button></div>
    </section>
    <section className="panel p-6 grid gap-5 sm:grid-cols-2">
      {['','demo-'].map(prefix=><div key={prefix}>
        <h3>{prefix ? 'Demo dataset' : 'CSV templates'}</h3>
        <p>{prefix ? '1,000 IDs · 950 matches · 50 exceptions' : 'Two example rows per file. Replace them with your data.'}</p>
        <div className="flex flex-wrap gap-3 mt-4">
          {['ledger','settlement'].map(side=><a key={side} className="btn" download href={'/samples/'+prefix+side+'.csv'}>
            <Download size={15}/>{prefix+side}.csv
          </a>)}
        </div>
      </div>)}
    </section>
  </>
}
