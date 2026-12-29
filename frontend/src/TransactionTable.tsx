import { useEffect, useRef, useState } from 'react'
import { X } from 'lucide-react'
import { labels, type Payment, type Row } from './api'

const explanation = {
  MATCH: 'Both records have the same currency and amount.',
  AMOUNT_MISMATCH: 'The currency matches, but the amounts differ. The difference is ledger minus settlement.',
  CURRENCY_MISMATCH: 'The two records use different currencies. No conversion or subtraction was performed.',
  MISSING_LEDGER: 'This ID appears in settlement only. There is no ledger amount to compare.',
  MISSING_SETTLEMENT: 'This ID appears in the ledger only. There is no settlement amount to compare.',
  DUPLICATE_ID: 'At least one file contains this ID more than once. A unique pair cannot be identified. Review each occurrence before comparing amounts.',
}

export function Badge({status}:{status:Row['status']}) {
  const color = status==='MATCH' ? 'green' : status.startsWith('MISSING') ? 'purple' : status==='DUPLICATE_ID' ? 'red' : 'amber'
  return <span className={'badge '+color}>{labels[status]}</span>
}

function amount(records: Row['ledger']) {
  if (!records) return 'Unavailable'
  if (!records.length) return 'Missing'
  if (records.length > 1) return records.length+' records'
  return records[0].amount+' '+records[0].currency
}

function difference(row:Row) {
  return row.difference != null && row.ledger?.length === 1 && row.settlement?.length === 1
    && row.ledger[0].currency === row.settlement[0].currency
    ? row.difference+' '+row.ledger[0].currency : '—'
}

function Records({title, id, records}:{title:string;id:string;records:Payment[]}) {
  return <section className="panel">
    <h2>{title} ({records.length})</h2>
    {!records.length ? <p className="px-6 pb-5">No record for this ID.</p> :
      <table className="transactions"><thead><tr><th>ID</th><th>Currency</th><th>Amount</th></tr></thead>
        <tbody>{records.map((p,i)=><tr key={i}><td>{id}</td><td>{p.currency}</td><td>{p.amount}</td></tr>)}</tbody>
      </table>}
  </section>
}

export function Evidence({row}:{row:Row}) {
  return <>
    <Badge status={row.status}/>
    <p className="leading-6">{explanation[row.status]}</p>
    {row.ledger && row.settlement ? <>
      <div className="flex flex-wrap justify-between gap-2 text-sm"><span>Difference (ledger − settlement)</span><strong>{difference(row)}</strong></div>
      <Records title="Ledger" id={row.id} records={row.ledger}/>
      <Records title="Settlement" id={row.id} records={row.settlement}/>
    </> : <p className="rounded-lg bg-amber-50 p-4">Original records are unavailable for this historical report.</p>}
  </>
}

function Drawer({row,close}:{row:Row;close:()=>void}) {
  const ref=useRef<HTMLDialogElement>(null)
  useEffect(()=>{
    const dialog=ref.current!
    dialog.showModal()
    return ()=>dialog.close()
  },[])
  return <dialog ref={ref} className="drawer" aria-labelledby="drawer-title" onClose={close}
    onClick={e=>{if(e.target===e.currentTarget) ref.current?.close()}}>
    <div className="min-h-full p-5 sm:p-7 space-y-5">
      <div className="flex items-center justify-between">
        <h2 className="p-0!" id="drawer-title">Transaction details</h2>
        <button className="btn" aria-label="Close details" onClick={()=>ref.current?.close()}><X size={16}/></button>
      </div>
      <div className="break-all text-xl font-semibold">{row.id}</div>
      <Evidence row={row}/>
    </div>
  </dialog>
}

export default function TransactionTable({rows}:{rows:Row[]}) {
  const [selected,select]=useState<Row>()
  return <>
    <div className="overflow-x-auto">
      <table className="transactions results"><thead><tr>
        <th>Transaction ID</th><th>Ledger</th><th>Settlement</th><th title="Ledger minus settlement">Difference</th><th>Status</th><th>Action</th>
      </tr></thead>
      <tbody>{rows.map(r=><tr key={r.id} className="cursor-pointer" onClick={()=>select(r)}>
        <td>{r.id}</td><td>{amount(r.ledger)}</td><td>{amount(r.settlement)}</td><td>{difference(r)}</td>
        <td><Badge status={r.status}/></td>
        <td><button className="report-link" aria-label={'View details for '+r.id}>View details</button></td>
      </tr>)}</tbody></table>
    </div>
    {selected && <Drawer row={selected} close={()=>select(undefined)}/>}
  </>
}
