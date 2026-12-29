// @vitest-environment jsdom
import { afterEach, expect, it, vi } from 'vitest'
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { Exceptions, ResolutionForm } from './Exceptions'

afterEach(()=>{cleanup();vi.unstubAllGlobals()})

const item={id:'case1',transactionId:'T1',reason:'DUPLICATE_ID',maker:'maker',reviewer:'checker',
  status:'PENDING_REVIEW',version:3,updatedAt:'2026-02-03T00:00:00Z'} as const
const reviewer={username:'checker',role:'REVIEWER'} as const

it('only shows decision actions to the assigned independent reviewer',()=>{
  for(const account of [ {...reviewer,username:'other'}, {...reviewer,username:'maker'}, {username:'maker',role:'ADMIN' as const} ]){
    const {container}=render(<ResolutionForm user={account} item={item} done={vi.fn()}/>)
    expect(container.children).toHaveLength(0)
  }
})

it('requires a reason for rejection and sends the current version',async()=>{
  const fetch=vi.fn().mockResolvedValue(Response.json({saved:true}))
  vi.stubGlobal('fetch',fetch)
  const done=vi.fn()
  render(<ResolutionForm user={reviewer} item={item} done={done}/>)
  fireEvent.click(screen.getByText('Reject'))
  const reason=screen.getByLabelText('Rejection reason')
  fireEvent.change(reason,{target:{value:'  '}})
  fireEvent.click(screen.getByText('Confirm rejection'))
  expect(screen.getByRole('alert')).toBeTruthy()
  expect(fetch).not.toHaveBeenCalled()
  fireEvent.change(reason,{target:{value:'Missing reference'}})
  fireEvent.click(screen.getByText('Confirm rejection'))
  await waitFor(()=>expect(done).toHaveBeenCalledOnce())
  expect(JSON.parse(fetch.mock.calls[0][1].body)).toEqual({version:3,decision:'REJECT',comments:'Missing reference'})
})

it('resubmits corrected comments and handles stale responses',async()=>{
  const fetch=vi.fn().mockResolvedValueOnce(Response.json(['checker']))
    .mockResolvedValueOnce(Response.json({detail:'Refresh required'},{status:409}))
  vi.stubGlobal('fetch',fetch)
  const done=vi.fn()
  render(<ResolutionForm user={{role:'ANALYST',username:'maker'}} item={{...item,status:'REJECTED'}} done={done}/>)
  await screen.findByText('checker')
  fireEvent.change(screen.getByLabelText('Investigation and resolution'),{target:{value:'Fixed reference'}})
  fireEvent.click(screen.getByText('Submit for review'))
  await screen.findByText('Refresh required')
  expect(done).not.toHaveBeenCalled()
  expect(JSON.parse(fetch.mock.calls[1][1].body)).toMatchObject({reviewer:'checker',comments:'Fixed reference'})
})

it('starts the reviewer queue on pending cases and resets pagination on search',async()=>{
  const fetch=vi.fn().mockImplementation(()=>Promise.resolve(Response.json({content:[item],totalPages:2,totalElements:21})))
  vi.stubGlobal('fetch',fetch)
  render(<Exceptions user={reviewer}/>)
  await screen.findByText('T1')
  expect(fetch.mock.calls[0][0]).toContain('status=PENDING_REVIEW')
  fireEvent.click(screen.getByLabelText('Next page'))
  await screen.findByText('Page 2 of 2')
  fireEvent.change(screen.getByLabelText('Search transaction ID'),{target:{value:'T1'}})
  await screen.findByText('Page 1 of 2')
  expect(fetch.mock.calls.at(-1)![0]).toContain('q=T1')
})
