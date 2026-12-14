import { useRef, useState } from 'react'
import { Form, useActionData, useLoaderData, useNavigation, useOutletContext } from 'react-router'
import type { ActionError } from '../actions'
import { ApiError } from '../api/client'
import type { Category, Currency, User } from '../api/types'
import { amountError } from '../domain'
import { money } from '../format'

export default function NewApplication() {
  const [categories, currencies] = useLoaderData<[Category[], Currency[]]>()
  const me = useOutletContext<User>()
  const error = useActionData<ActionError>()?.error
  const busy = useNavigation().state !== 'idle'

  const [idempotencyKey, setIdempotencyKey] = useState(() => crypto.randomUUID())
  const [amount, setAmount] = useState('')
  const [amountChecked, setAmountChecked] = useState(false)
  const [currencyCode, setCurrencyCode] = useState(currencies[0].code)
  const [categoryId, setCategoryId] = useState('')
  const amountInput = useRef<HTMLInputElement>(null)

  if (me.role !== 'REQUESTER') throw new ApiError(403, 'Only requesters can create applications.')

  const currency = currencies.find(({ code }) => code === currencyCode) ?? currencies[0]
  const costCenters = categories.find(({ id }) => String(id) === categoryId)?.costCenters ?? []
  const invalidAmount = amountError(amount, currency)
  const shownAmountError = amountChecked ? invalidAmount : null

  return (
    <>
      <h1>New application</h1>
      <Form
        method="post"
        className="form card"
        onChange={() => setIdempotencyKey(crypto.randomUUID())}
        onSubmit={(event) => {
          if (!invalidAmount) return
          event.preventDefault()
          setAmountChecked(true)
          amountInput.current?.focus()
        }}
      >
        <input type="hidden" name="idempotencyKey" value={idempotencyKey} />
        <div className="field">
          <label htmlFor="title">Title</label>
          <input id="title" name="title" required maxLength={200} />
        </div>
        <div className="field">
          <label htmlFor="description">Description</label>
          <textarea id="description" name="description" required maxLength={4000} rows={5} />
        </div>
        <div className="row">
          <div className="field">
            <label htmlFor="amount">Amount</label>
            <input
              id="amount"
              ref={amountInput}
              name="amount"
              inputMode="decimal"
              autoComplete="off"
              required
              value={amount}
              onChange={(event) => setAmount(event.target.value)}
              onBlur={() => setAmountChecked(amount !== '')}
              aria-invalid={shownAmountError !== null}
              aria-describedby="amount-max amount-error"
            />
            <span id="amount-max" className="muted hint">
              Maximum {money(currency.maxAmount, currency.code)}
            </span>
            {shownAmountError && (
              <p id="amount-error" className="error" role="alert">
                {shownAmountError}
              </p>
            )}
          </div>
          <div className="field">
            <label htmlFor="currency">Currency</label>
            <select
              id="currency"
              name="currency"
              value={currencyCode}
              onChange={(event) => setCurrencyCode(event.target.value)}
            >
              {currencies.map(({ code }) => (
                <option key={code}>{code}</option>
              ))}
            </select>
          </div>
        </div>
        <div className="row">
          <div className="field">
            <label htmlFor="categoryId">Category</label>
            <select
              id="categoryId"
              name="categoryId"
              required
              value={categoryId}
              onChange={(event) => setCategoryId(event.target.value)}
            >
              <option value="">Select a category</option>
              {categories.map(({ id, name }) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
            </select>
          </div>
          <div className="field">
            <label htmlFor="costCenterId">Cost center</label>
            <select
              key={categoryId}
              id="costCenterId"
              name="costCenterId"
              required
              disabled={!categoryId}
            >
              <option value="">{categoryId ? 'Select a cost center' : 'Select a category first'}</option>
              {costCenters.map(({ id, name }) => (
                <option key={id} value={id}>
                  {name}
                </option>
              ))}
            </select>
          </div>
        </div>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <button className="primary" disabled={busy}>
          {busy ? 'Submitting…' : 'Submit application'}
        </button>
      </Form>
    </>
  )
}
