// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { csv, recent, totals, type Report } from './api'
import { Transactions } from './History'
import Upload from './Upload'
import { Auth, SignIn } from './Auth'

const report: Report = {
  id:'abc', createdAt:'2026-03-01T00:00:00Z', status:'HAS_EXCEPTIONS',
  matchedCount:1, mismatchCount:0, duplicateCount:1, missingLedgerCount:1, missingSettlementCount:0,
  results:[{id:'A1',status:'MATCH'},{id:'B2',status:'DUPLICATE_ID'},{id:'AB3',status:'MISSING_LEDGER'}],
}

afterEach(()=>{cleanup();vi.unstubAllGlobals()})

it('validates confirmation and sends registration without a role',async()=>{
  const fetch=vi.fn().mockResolvedValue(new Response(null,{status:201}))
  vi.stubGlobal('fetch',fetch)
  render(<SignIn expired={false} onLogin={vi.fn()}/>)
  fireEvent.click(screen.getByText('Create account'))
  const change=(label:string,value:string)=>fireEvent.change(screen.getByLabelText(label),{target:{value}})
  const password=crypto.randomUUID()
  change('Username','new_analyst')
  change('Password',password)
  change('Confirm password','different')
  fireEvent.click(screen.getByRole('button',{name:'Create account'}))
  expect(screen.getByRole('alert').textContent).toContain('do not match')
  expect(fetch).not.toHaveBeenCalled()
  change('Confirm password',password)
  fireEvent.click(screen.getByRole('button',{name:'Create account'}))
  await screen.findByText(/Account created/)
  expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({username:'new_analyst',password})
})

it('loads one fresh session before notifying other tabs after login',async()=>{
  const notify=vi.fn()
  const created=vi.fn()
  vi.stubGlobal('BroadcastChannel',class {
    constructor(){created()}
    postMessage=notify
    close(){}
  })
  let finish!:(response:Response)=>void
  const pending=new Promise<Response>(resolve=>{finish=resolve})
  const fetch=vi.fn()
    .mockResolvedValueOnce(Response.json({username:null,csrf:'initial'}))
    .mockResolvedValueOnce(new Response(null,{status:204}))
    .mockReturnValueOnce(pending)
  vi.stubGlobal('fetch',fetch)
  render(<Auth>{user=><p>Signed in as {user.username}</p>}</Auth>)
  fireEvent.change(await screen.findByLabelText('Username'),{target:{value:'analyst'}})
  fireEvent.change(screen.getByLabelText('Password'),{target:{value:crypto.randomUUID()}})
  fireEvent.click(screen.getByRole('button',{name:'Sign in'}))
  await waitFor(()=>expect(fetch).toHaveBeenCalledTimes(3))
  expect(notify).not.toHaveBeenCalled()
  finish(Response.json({username:'analyst',role:'ANALYST',csrf:'fresh'}))
  await screen.findByText('Signed in as analyst')
  expect(created).toHaveBeenCalledOnce()
  expect(notify).toHaveBeenCalledOnce()
  expect(fetch).toHaveBeenCalledTimes(3)
})

it('removes protected content when a session expires',async()=>{
  vi.stubGlobal('fetch',vi.fn()
    .mockResolvedValueOnce(Response.json({username:'user',role:'ANALYST',csrf:'a'}))
    .mockResolvedValueOnce(Response.json({username:null,role:null,csrf:'b'})))
  render(<Auth>{user=><p>Private reports for {user.username}</p>}</Auth>)
  await screen.findByText('Private reports for user')
  fireEvent(window,new Event('session-check'))
  await screen.findByText(/session expired/)
  expect(screen.queryByText(/Private reports/)).toBeNull()
})

it('counts missing and duplicate transactions exactly once',()=>{
  expect(totals([report,report])).toMatchObject({total:6,matched:2,unmatched:4,missing:2,duplicate:2})
  expect(totals([]).total).toBe(0)
})

it('loads all pages within the selected window without duplicate IDs',async()=>{
  const page=(content:Report[])=>Response.json({content,page:{totalPages:3}})
  const fetch=vi.fn().mockResolvedValueOnce(page([report])).mockResolvedValueOnce(
    page([report,{...report,id:'2'},{...report,id:'old',createdAt:'2020-01-01'}]))
  vi.stubGlobal('fetch',fetch)
  expect(await recent(Date.parse('2026-01-01'),new AbortController().signal)).toHaveLength(2)
  expect(fetch).toHaveBeenCalledTimes(2)
})

it('combines transaction search and status filtering',()=>{
  render(<Transactions report={report}/>)
  fireEvent.change(screen.getByLabelText('Search transaction ID'),{target:{value:'b'}})
  expect(screen.queryByText('A1')).toBeNull()
  fireEvent.change(screen.getByLabelText('Transaction status'),{target:{value:'MISSING_LEDGER'}})
  expect(screen.getByText('AB3')).toBeTruthy()
  expect(screen.queryByText('B2')).toBeNull()
})

it('exports sorted results in the CLI CSV format',()=>{
  expect(csv(report.results)).toBe('id,status\r\nA1,MATCH\r\nB2,DUPLICATE_ID\r\nAB3,MISSING_LEDGER\r\n')
})

it('exports exceptions across pages without matches',()=>{
  expect(csv(report.results,true)).toBe('id,status\r\nB2,DUPLICATE_ID\r\nAB3,MISSING_LEDGER\r\n')
})

it('paginates and resets the page after filtering',()=>{
  const results=Array.from({length:23},(_,i)=>({...report.results[0],id:'ID-'+i}))
  render(<Transactions report={{...report,results}}/>)
  fireEvent.click(screen.getByLabelText('Next page'))
  expect(screen.getByText('ID-22')).toBeTruthy()
  expect(screen.queryByText('ID-0')).toBeNull()
  fireEvent.change(screen.getByLabelText('Search transaction ID'),{target:{value:'ID-0'}})
  expect(screen.getByText('ID-0')).toBeTruthy()
  expect(screen.getAllByText('Unavailable')).toHaveLength(2)
})

it('renders exact decimal strings and distinguishes missing from duplicate records',()=>{
  const payment={amount:'99999999999999.98',currency:'USD'}
  const results=[
    {...report.results[0],ledger:[payment],settlement:[payment],difference:'0.00'},
    {...report.results[1],ledger:[payment,payment],settlement:[],difference:null},
  ]
  render(<Transactions report={{...report,results}}/>)
  expect(screen.getAllByText('99999999999999.98 USD')).toHaveLength(2)
  expect(screen.getByText('0.00 USD')).toBeTruthy()
  expect(screen.getByText('2 records')).toBeTruthy()
  expect(screen.getByText('Missing')).toBeTruthy()
  expect(screen.getByText('—')).toBeTruthy()
})

it('validates drops and posts both multipart fields, displaying backend errors',async()=>{
  const fetch=vi.fn().mockResolvedValue(Response.json({detail:'Invalid row 3'},{status:400}))
  vi.stubGlobal('fetch',fetch)
  render(<Upload/>)
  const button=screen.getByRole('button',{name:'Run reconciliation'}) as HTMLButtonElement
  const drop=(name:string,file:File)=>fireEvent.drop(screen.getByLabelText(name).parentElement!,{dataTransfer:{files:[file]}})
  drop('Ledger',new File([''],'empty.csv'))
  expect(screen.getByRole('alert').textContent).toContain('empty')
  expect(button.disabled).toBe(true)
  drop('Ledger',new File(['data'],'a.csv'))
  drop('Settlement',new File(['data'],'b.csv'))
  fireEvent.click(button)
  await waitFor(()=>expect(screen.getByRole('alert').textContent).toBe('Invalid row 3'))
  const [url,options]=fetch.mock.calls[0]
  expect(url).toMatch(/\/reconciliations$/)
  expect(options.body.get('ledger').name).toBe('a.csv')
  expect(options.body.get('settlement').name).toBe('b.csv')
})
