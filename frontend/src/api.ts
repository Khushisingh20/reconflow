export const labels = {
  MATCH: 'Matched', AMOUNT_MISMATCH: 'Amount mismatch', CURRENCY_MISMATCH: 'Currency mismatch',
  DUPLICATE_ID: 'Duplicate ID', MISSING_LEDGER: 'Missing ledger', MISSING_SETTLEMENT: 'Missing settlement',
}
export type Payment = { currency: string; amount: string }
export type Row = {
  id: string; status: keyof typeof labels
  ledger?: Payment[] | null; settlement?: Payment[] | null; difference?: string | null
}
export type Summary = {
  id: string; createdAt: string; status: 'MATCHED' | 'HAS_EXCEPTIONS'
  matchedCount: number; mismatchCount: number; duplicateCount: number
  missingLedgerCount: number; missingSettlementCount: number
}
export type Report = Summary & { results: Row[] }
export type HistoryPage = {
  content: Summary[]
  page: { number: number; totalPages: number; totalElements: number }
}

const base = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '')
const url = base + '/reconciliations'
export type Account = {username:string; role:'ANALYST'|'REVIEWER'|'ADMIN'|'DEMO'}
let csrf = ''

export async function session(signal?:AbortSignal):Promise<Account|null> {
  const response = await fetch(base+'/auth/session',{cache:'no-store',signal})
  if (!response.ok) throw new Error('Unable to check your session.')
  const data = await response.json()
  signal?.throwIfAborted()
  csrf = data.csrf
  return data.username ? {username:data.username, role:data.role} : null
}

export async function authenticate(action:'register'|'login'|'logout',username='',password='') {
  const fields={username,password}
  const response=await fetch(base+'/auth/'+action,{
    method:'POST',
    headers:{'X-CSRF-TOKEN':csrf,...(action==='register'?{'Content-Type':'application/json'}:{})},
    body:action==='register'?JSON.stringify(fields):action==='login'?new URLSearchParams(fields):undefined,
  })
  if (response.status===403) {
    await session()
    throw new Error('Your session changed. Please try again.')
  }
  if (!response.ok) {
    const error=await response.json().catch(()=>null)
    throw new Error(response.status===401?'Incorrect username or password.':error?.detail||'Request failed. Please try again.')
  }
}

function checkAccess(response:Response) {
  if (response.status===401 || response.status===403) {
    window.dispatchEvent(new Event('session-check'))
    throw new Error('Access denied. Check your session or permissions.')
  }
}

export async function accountCounts(signal:AbortSignal):Promise<{role:string;count:number}[]> {
  const response=await fetch(base+'/admin/accounts',{signal})
  checkAccess(response)
  if(!response.ok) throw new Error('Could not load account counts.')
  return response.json()
}

export async function workflow<T>(path:string,signal?:AbortSignal,data?:object):Promise<T>{
  const response=await fetch(base+'/exceptions'+path,{
    signal,...(data?{method:'POST',headers:{'Content-Type':'application/json','X-CSRF-TOKEN':csrf},
      body:JSON.stringify(data)}:{})
  })
  checkAccess(response)
  const result=await response.json().catch(()=>null)
  if(!response.ok||!result)throw new Error(result?.detail||'Could not load this exception. Please try again.')
  return result
}

async function request<T>(path: string, options: RequestInit): Promise<T> {
  const response = await fetch(url + path, options)
  checkAccess(response)
  const body = await response.json().catch(() => null)
  if (!response.ok || !body) {
    throw new Error(body?.detail || (response.status === 404 ? 'Report not found.' :
      'Unable to reach the reconciliation API. Check the server and try again.'))
  }
  return body
}

export function submit(ledger: File, settlement: File) {
  const body = new FormData()
  body.set('ledger', ledger)
  body.set('settlement', settlement)
  return request<Report>('', { method: 'POST', headers:{'X-CSRF-TOKEN':csrf}, body })
}

export function detail(id: string, signal: AbortSignal) {
  return request<Report>('/' + encodeURIComponent(id), { signal })
}

export function historyPage(page: number, size: number, status: string, signal: AbortSignal) {
  const params = new URLSearchParams({ page: String(page), size: String(size) })
  if (status) params.set('status', status)
  return request<HistoryPage>('?' + params, { signal })
}

// History is newest first. Stop as soon as we leave the selected date range.
export async function recent(start: number, signal: AbortSignal) {
  const reports = new Map<string, Summary>()
  for (let page = 0; ; page++) {
    const data = await historyPage(page, 100, '', signal)
    for (const row of data.content) {
      if (Date.parse(row.createdAt) < start) return [...reports.values()]
      reports.set(row.id, row)
    }
    if (page + 1 >= data.page.totalPages) return [...reports.values()]
  }
}

export function totals(rows: Summary[]) {
  let matched = 0, mismatch = 0, duplicate = 0, missing = 0
  for (const r of rows) {
    matched += r.matchedCount
    mismatch += r.mismatchCount
    duplicate += r.duplicateCount
    missing += r.missingLedgerCount + r.missingSettlementCount
  }
  const unmatched = mismatch + duplicate + missing
  return { matched, mismatch, duplicate, missing, unmatched, total: matched + unmatched }
}

export function csv(rows: Row[], exceptionsOnly = false) {
  // The API only accepts alphanumeric-leading IDs with letters, digits, hyphens and underscores.
  return 'id,status\r\n' + rows.filter(row => !exceptionsOnly || row.status !== 'MATCH')
    .map(row => row.id + ',' + row.status + '\r\n').join('')
}
