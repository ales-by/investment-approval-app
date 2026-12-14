import { STATUSES, type ApplicationDetail, type Currency, type Status, type User } from './api/types'
import { money } from './format'

/** Explains why the backend would reject this amount, or returns null if it would accept it. */
export function amountError(input: string, currency: Currency): string | null {
  const text = input.trim()
  if (!/^\d+(\.\d+)?$/.test(text)) return 'Enter an amount such as 1250.50.'
  if (!/^\d+(\.\d{1,2})?$/.test(text)) return 'Use at most 2 decimal places.'
  const amount = Number(text)
  if (amount === 0) return 'The amount must be greater than zero.'
  if (amount > currency.maxAmount) return `The maximum is ${money(currency.maxAmount, currency.code)}.`
  return null
}

/** Only hides buttons that the backend would refuse; the backend decides. */
export function canDecide(me: User, app: ApplicationDetail): boolean {
  return (
    me.role === 'APPROVER' &&
    app.status === 'PENDING' &&
    !app.decisions.some((decision) => decision.approver === me.username)
  )
}

const LAST_PAGE = 1_000_000

/** The 1-based page number in the URL; 1 when it is missing or invalid. */
export function pageParam(params: URLSearchParams): number {
  const page = Number(params.get('page'))
  return Number.isInteger(page) && page >= 1 && page <= LAST_PAGE ? page : 1
}

/** The status filter in the URL; undefined when it is missing or unknown. */
export function statusParam(params: URLSearchParams): Status | undefined {
  return STATUSES.find((status) => status === params.get('status'))
}
