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

const url = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '') + '/reconciliations'

async function request<T>(path: string, options: RequestInit): Promise<T> {
  const response = await fetch(url + path, options)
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
  return request<Report>('', { method: 'POST', body })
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
