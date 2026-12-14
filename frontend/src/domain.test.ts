import { describe, expect, test } from 'vitest'
import type { ApplicationDetail, Currency, Decision, Status, User } from './api/types'
import { amountError, canDecide, pageParam, statusParam } from './domain'

const EUR: Currency = { code: 'EUR', usdRate: 1.08, maxAmount: 4629.62 }

describe('amountError', () => {
  test.each(['0.01', '1', '1250.5', '4629.62', ' 100 '])('accepts %j', (input) => {
    expect(amountError(input, EUR)).toBeNull()
  })

  test.each([
    ['', 'Enter an amount'],
    ['abc', 'Enter an amount'],
    ['-5', 'Enter an amount'],
    ['1,5', 'Enter an amount'],
    ['1e3', 'Enter an amount'],
    ['0', 'greater than zero'],
    ['0.00', 'greater than zero'],
    ['1.005', '2 decimal places'],
    ['4629.63', 'maximum is 4,629.62 EUR'],
  ])('rejects %j', (input, reason) => {
    expect(amountError(input, EUR)).toContain(reason)
  })
})

describe('canDecide', () => {
  const bob: User = { username: 'bob', role: 'APPROVER' }
  const alice: User = { username: 'alice', role: 'REQUESTER' }

  test.each<[string, User, Status, string[], boolean]>([
    ['an approver decides a pending application', bob, 'PENDING', [], true],
    ['another approver has already decided', bob, 'PENDING', ['carol'], true],
    ['nobody decides twice', bob, 'PENDING', ['carol', 'bob'], false],
    ['an approved application is final', bob, 'APPROVED', ['carol'], false],
    ['a rejected application is final', bob, 'REJECTED', ['carol'], false],
    ['a requester never decides', alice, 'PENDING', [], false],
  ])('%s', (_, me, status, approvers, expected) => {
    const decisions = approvers.map((approver) => ({ approver }) as Decision)
    expect(canDecide(me, { status, decisions } as ApplicationDetail)).toBe(expected)
  })
})

describe('URL parameters', () => {
  test.each([
    ['page=3', 3],
    ['', 1],
    ['page=', 1],
    ['page=abc', 1],
    ['page=-1', 1],
    ['page=0', 1],
    ['page=1.5', 1],
    ['page=1000001', 1],
  ])('%j is page %i', (query, page) => {
    expect(pageParam(new URLSearchParams(query))).toBe(page)
  })

  test.each([
    ['status=APPROVED', 'APPROVED'],
    ['status=FOO', undefined],
    ['status=approved', undefined],
    ['', undefined],
  ])('%j filters by %s', (query, status) => {
    expect(statusParam(new URLSearchParams(query))).toBe(status)
  })
})
