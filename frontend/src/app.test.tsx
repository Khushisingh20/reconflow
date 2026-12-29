// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { csv, recent, totals, type Report } from './api'
import { Transactions } from './History'
import Upload from './Upload'

const report: Report = {
  id:'abc', createdAt:'2026-03-01T00:00:00Z', status:'HAS_EXCEPTIONS',
  matchedCount:1, mismatchCount:0, duplicateCount:1, missingLedgerCount:1, missingSettlementCount:0,
  results:[{id:'A1',status:'MATCH'},{id:'B2',status:'DUPLICATE_ID'},{id:'AB3',status:'MISSING_LEDGER'}],
}

afterEach(()=>{cleanup();vi.unstubAllGlobals()})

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
