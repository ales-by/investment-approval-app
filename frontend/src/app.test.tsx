import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, test, vi } from 'vitest'
import type { ApplicationDetail, ApplicationSummary, Category, Currency, Page, User } from './api/types'
import { routes } from './routes'

const alice: User = { username: 'alice', role: 'REQUESTER' }
const bob: User = { username: 'bob', role: 'APPROVER' }

const pending: ApplicationDetail = {
  id: '0197-a',
  title: 'Server rack',
  description: 'Replaces the old rack',
  amount: 2000,
  currency: 'EUR',
  usdRate: 1.08,
  amountUsd: 2160,
  category: { id: 1, code: 'IT', name: 'Information technology' },
  costCenter: { id: 11, code: 'IT-OPS', name: 'IT operations' },
  status: 'PENDING',
  approvals: 0,
  requiredApprovals: 3,
  requestedBy: 'alice',
  createdAt: '2026-12-11T10:00:00Z',
  finalizedAt: null,
  decisions: [],
}

const categories: Category[] = [
  {
    id: 1,
    code: 'IT',
    name: 'Information technology',
    costCenters: [
      { id: 11, code: 'IT-OPS', name: 'IT operations' },
      { id: 12, code: 'IT-DEV', name: 'Software development' },
    ],
  },
  { id: 2, code: 'FAC', name: 'Facilities', costCenters: [{ id: 21, code: 'FAC-HQ', name: 'Headquarters' }] },
]

const currencies: Currency[] = [
  { code: 'EUR', usdRate: 1.08, maxAmount: 4629.62 },
  { code: 'USD', usdRate: 1, maxAmount: 5000 },
]

type Request = { method: string; path: string; headers: Headers; body: unknown }
type Reply = Response | Promise<Response>

/** The server's answers by "METHOD /path", without the query. A test adds and replaces entries. */
let server: Record<string, (request: Request) => Reply>
let requests: Request[]

beforeEach(() => {
  server = {}
  requests = []
  vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) => {
    const request: Request = {
      method: init.method ?? 'GET',
      path: url.replace('/api/v1', ''),
      headers: new Headers(init.headers),
      body: init.body ? JSON.parse(String(init.body)) : undefined,
    }
    requests.push(request)
    const reply = server[`${request.method} ${request.path.split('?')[0]}`]
    return reply ? reply(request) : problem(404, `The test has no answer for ${request.method} ${request.path}`)
  })
})

afterEach(() => {
  cleanup()
  sessionStorage.clear()
})

function json(body: unknown, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

function problem(status: number, detail: string) {
  return json({ type: 'about:blank', status, detail }, status)
}

function badGateway() {
  return new Response('<html><h1>502 Bad Gateway</h1></html>', {
    status: 502,
    headers: { 'Content-Type': 'text/html' },
  })
}

function pageOf(...items: ApplicationSummary[]): Page<ApplicationSummary> {
  return { items, page: 0, size: 20, totalElements: items.length, totalPages: 1 }
}

function logIn(user: User) {
  sessionStorage.setItem('token', `token-of-${user.username}`)
  server['GET /me'] = () => json(user)
}

function visit(path: string) {
  const router = createMemoryRouter(routes, { initialEntries: [path] })
  render(<RouterProvider router={router} />)
  return { router, user: userEvent.setup() }
}

function sent(method: string, path: string) {
  return requests.filter((request) => request.method === method && request.path === path)
}

async function alertText() {
  return (await screen.findByRole('alert')).textContent
}

describe('login', () => {
  async function submitLogin(password: string) {
    const { user, router } = visit('/login')
    await user.type(await screen.findByLabelText('Username'), 'alice')
    await user.type(screen.getByLabelText('Password'), password)
    await user.click(screen.getByRole('button', { name: 'Log in' }))
    return router
  }

  test('logs in without sending an old token, then uses the new one', async () => {
    sessionStorage.setItem('token', 'stale')
    server['POST /auth/token'] = () => json({ accessToken: 'fresh', tokenType: 'Bearer', expiresIn: 3600 })
    server['GET /me'] = () => json(alice)
    server['GET /applications'] = () => json(pageOf(pending))

    await submitLogin('password')

    await screen.findByRole('heading', { name: 'My applications' })
    const [tokenRequest] = sent('POST', '/auth/token')
    expect(tokenRequest.body).toEqual({ username: 'alice', password: 'password' })
    expect(tokenRequest.headers.has('Authorization')).toBe(false)
    expect(sent('GET', '/me')[0].headers.get('Authorization')).toBe('Bearer fresh')
  })

  test('shows why a wrong password is refused', async () => {
    server['POST /auth/token'] = () => problem(401, 'Invalid username or password')

    const router = await submitLogin('wrong')

    expect(await alertText()).toBe('Invalid username or password')
    expect(router.state.location.pathname).toBe('/login')
  })

  test('says when the server cannot be reached', async () => {
    server['POST /auth/token'] = () => Promise.reject(new TypeError('Failed to fetch'))

    await submitLogin('password')

    expect(await alertText()).toContain('Cannot reach the server')
  })
})

describe('session', () => {
  test('without a token, every page leads to the login page', async () => {
    visit('/applications/new')

    await screen.findByRole('button', { name: 'Log in' })
    expect(requests).toEqual([])
  })

  test('an expired token is dropped and leads to the login page', async () => {
    sessionStorage.setItem('token', 'expired')
    server['GET /me'] = () => problem(401, 'A valid bearer token is required')
    server['GET /applications'] = () => problem(401, 'A valid bearer token is required')

    visit('/applications')

    await screen.findByRole('button', { name: 'Log in' })
    expect(sessionStorage.getItem('token')).toBeNull()
  })

  test('logging out drops the token', async () => {
    logIn(alice)
    server['GET /applications'] = () => json(pageOf())
    const { user } = visit('/applications')

    await user.click(await screen.findByRole('button', { name: 'Log out' }))

    await screen.findByRole('button', { name: 'Log in' })
    expect(sessionStorage.getItem('token')).toBeNull()
  })

  test.each([
    { who: alice, heading: 'My applications', path: 'GET /applications' },
    { who: bob, heading: 'Awaiting my decision', path: 'GET /applications/awaiting-my-decision' },
  ])('the home page of $who.role is "$heading"', async ({ who, heading, path }) => {
    logIn(who)
    server[path] = () => json(pageOf(pending))

    visit('/')

    await screen.findByRole('heading', { name: heading })
    expect(screen.getByRole('link', { name: 'Server rack' }).getAttribute('href')).toBe('/applications/0197-a')
  })
})

describe('application list', () => {
  test('asks for the status and the page in the URL and follows the links', async () => {
    logIn(alice)
    server['GET /applications'] = ({ path }) => {
      const query = new URLSearchParams(path.split('?')[1])
      return json({ ...pageOf(pending), page: Number(query.get('page')), totalPages: 3 })
    }
    const { user } = visit('/applications?status=APPROVED&page=2')

    await screen.findByText('Page 2 of 3')
    expect(sent('GET', '/applications?page=1&status=APPROVED')).toHaveLength(1)

    await user.click(screen.getByRole('link', { name: 'Next' }))
    await screen.findByText('Page 3 of 3')
    expect(sent('GET', '/applications?page=2&status=APPROVED')).toHaveLength(1)

    await user.click(screen.getByRole('link', { name: 'Rejected' }))
    await screen.findByText('Page 1 of 3')
    expect(sent('GET', '/applications?page=0&status=REJECTED')).toHaveLength(1)
  })

  test('ignores invalid URL parameters', async () => {
    logIn(alice)
    server['GET /applications'] = () => json(pageOf(pending))

    visit('/applications?status=FOO&page=-1')

    await screen.findByRole('link', { name: 'Server rack' })
    expect(sent('GET', '/applications?page=0')).toHaveLength(1)
  })
})

describe('new application', () => {
  beforeEach(() => {
    logIn(alice)
    server['GET /categories'] = () => json(categories)
    server['GET /currencies'] = () => json(currencies)
    server['GET /applications/0197-a'] = () => json(pending)
  })

  async function openForm() {
    const page = visit('/applications/new')
    await screen.findByLabelText('Title')
    return page
  }

  async function fillForm(user: ReturnType<typeof userEvent.setup>) {
    await user.type(screen.getByLabelText('Title'), 'Server rack')
    await user.type(screen.getByLabelText('Description'), 'Replaces the old rack')
    await user.type(screen.getByLabelText('Amount'), '2000.50')
    await user.selectOptions(screen.getByLabelText('Category'), 'Information technology')
    await user.selectOptions(screen.getByLabelText('Cost center'), 'IT operations')
  }

  function submit(user: ReturnType<typeof userEvent.setup>) {
    return user.click(screen.getByRole('button', { name: 'Submit application' }))
  }

  function keys() {
    return sent('POST', '/applications').map((request) => request.headers.get('Idempotency-Key'))
  }

  test('sends the application and opens its page', async () => {
    server['POST /applications'] = () => json(pending, 201)
    const { user, router } = await openForm()

    await fillForm(user)
    await submit(user)

    await screen.findByRole('heading', { name: 'Server rack' })
    expect(router.state.location.pathname).toBe('/applications/0197-a')
    expect(sent('POST', '/applications')[0].body).toEqual({
      title: 'Server rack',
      description: 'Replaces the old rack',
      amount: 2000.5,
      currency: 'EUR',
      categoryId: 1,
      costCenterId: 11,
    })
  })

  test.each([
    ['a network failure', () => Promise.reject(new TypeError('Failed to fetch')), 'Cannot reach the server'],
    ['a 502 with an HTML body', badGateway, 'HTTP 502'],
    ['a response that breaks off', () => new Response('{"id":', { status: 201 }), 'HTTP 201'],
  ])('keeps the fields and the idempotency key after %s', async (_, failure, message) => {
    const { user } = await openForm()
    await fillForm(user)
    for (const route of Object.keys(server)) server[route] = failure
    server['POST /applications'] = failure

    await submit(user)

    expect(await alertText()).toContain(message)
    expect(screen.getByLabelText<HTMLInputElement>('Title').value).toBe('Server rack')
    expect(screen.getByLabelText<HTMLInputElement>('Amount').value).toBe('2000.50')
    expect(screen.getByLabelText<HTMLSelectElement>('Cost center').value).toBe('11')

    await submit(user)

    await waitFor(() => expect(keys()).toHaveLength(2))
    expect(keys()[0]).toMatch(/^[0-9a-f]{8}-/)
    expect(keys()[1]).toBe(keys()[0])
  })

  test.each<[string, (user: ReturnType<typeof userEvent.setup>) => Promise<void>]>([
    ['typing', (user) => user.type(screen.getByLabelText('Title'), ' 2')],
    ['selecting', (user) => user.selectOptions(screen.getByLabelText('Cost center'), 'Software development')],
  ])('uses a new idempotency key after a field changes by %s', async (_, change) => {
    server['POST /applications'] = () => problem(500, 'Unexpected error')
    const { user } = await openForm()
    await fillForm(user)
    await submit(user)
    await screen.findByText('Unexpected error')

    await change(user)
    await submit(user)

    await waitFor(() => expect(keys()).toHaveLength(2))
    expect(keys()[1]).not.toBe(keys()[0])
  })

  test('cannot be submitted again while it is being sent', async () => {
    server['POST /applications'] = () => new Promise(() => {})
    const { user } = await openForm()
    await fillForm(user)

    await submit(user)

    const button = await screen.findByRole<HTMLButtonElement>('button', { name: 'Submitting…' })
    expect(button.disabled).toBe(true)
  })

  test('checks the amount against the limit of the selected currency', async () => {
    const { user } = await openForm()
    await fillForm(user)
    const amount = screen.getByLabelText('Amount')
    expect(screen.getByText('Maximum 4,629.62 EUR')).toBeTruthy()

    await user.clear(amount)
    await user.type(amount, '4800')
    await submit(user)

    expect(await alertText()).toBe('The maximum is 4,629.62 EUR.')
    expect(sent('POST', '/applications')).toEqual([])

    await user.selectOptions(screen.getByLabelText('Currency'), 'USD')
    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.getByText('Maximum 5,000.00 USD')).toBeTruthy()

    await user.selectOptions(screen.getByLabelText('Currency'), 'EUR')
    expect(await alertText()).toBe('The maximum is 4,629.62 EUR.')
  })

  test('shows an error of the server', async () => {
    server['POST /applications'] = () => problem(400, 'Amount exceeds approval capacity')
    const { user } = await openForm()
    await fillForm(user)

    await submit(user)

    expect(await alertText()).toBe('Amount exceeds approval capacity')
  })

  test('refuses a blank title', async () => {
    const { user } = await openForm()
    await fillForm(user)
    await user.clear(screen.getByLabelText('Title'))
    await user.type(screen.getByLabelText('Title'), '   ')

    await submit(user)

    expect(await alertText()).toContain('must not be blank')
    expect(sent('POST', '/applications')).toEqual([])
  })

  test('offers the cost centers of the selected category only', async () => {
    const { user } = await openForm()
    const costCenter = screen.getByLabelText<HTMLSelectElement>('Cost center')
    expect(costCenter.disabled).toBe(true)

    await user.selectOptions(screen.getByLabelText('Category'), 'Information technology')
    await user.selectOptions(screen.getByLabelText('Cost center'), 'IT operations')
    await user.selectOptions(screen.getByLabelText('Category'), 'Facilities')

    const updated = screen.getByLabelText<HTMLSelectElement>('Cost center')
    expect(updated.value).toBe('')
    expect(within(updated).getAllByRole('option').map((option) => option.textContent)).toEqual([
      'Select a cost center',
      'Headquarters',
    ])
  })

  test('is refused to an approver', async () => {
    logIn(bob)
    vi.spyOn(console, 'error').mockImplementation(() => {})

    visit('/applications/new')

    await screen.findByRole('heading', { name: 'Not allowed' })
    expect(screen.queryByLabelText('Title')).toBeNull()
  })
})

describe('application page', () => {
  const path = '/applications/0197-a'
  const approvedByBob: ApplicationDetail = {
    ...pending,
    approvals: 1,
    decisions: [{ approver: 'bob', type: 'APPROVE', comment: 'Go ahead', createdAt: '2026-12-11T11:00:00Z' }],
  }

  test('shows the amount in both currencies, the approvals and the history', async () => {
    logIn(alice)
    server[`GET ${path}`] = () => json(approvedByBob)

    visit(path)

    await screen.findByRole('heading', { name: 'Server rack' })
    expect(screen.getByText('2,000.00 EUR')).toBeTruthy()
    expect(screen.getByText(/2,160\.00 USD/)).toBeTruthy()
    expect(screen.getByText('1 of 3')).toBeTruthy()
    expect(screen.getByText('Pending')).toBeTruthy()
    expect(screen.getByText('Go ahead')).toBeTruthy()
  })

  test('does not let a requester decide', async () => {
    logIn(alice)
    server[`GET ${path}`] = () => json(pending)

    visit(path)

    await screen.findByRole('heading', { name: 'Server rack' })
    expect(screen.queryByRole('button', { name: 'Approve' })).toBeNull()
    expect(screen.queryByRole('button', { name: 'Reject' })).toBeNull()
  })

  test.each([
    { button: 'Approve', comment: 'Go ahead', body: { type: 'APPROVE', comment: 'Go ahead' } },
    { button: 'Reject', comment: '', body: { type: 'REJECT', comment: null } },
  ])('$button sends the decision and shows the result', async ({ button, comment, body }) => {
    logIn(bob)
    let current = pending
    server[`GET ${path}`] = () => json(current)
    server[`POST ${path}/decisions`] = () => {
      current = approvedByBob
      return json(current, 201)
    }
    const { user } = visit(path)
    const commentBox = await screen.findByLabelText('Comment (optional)')

    if (comment) await user.type(commentBox, comment)
    await user.click(screen.getByRole('button', { name: button }))

    await screen.findByText('1 of 3')
    expect(sent('POST', `${path}/decisions`).map((request) => request.body)).toEqual([body])
    expect(screen.queryByRole('button', { name: 'Approve' })).toBeNull()
  })

  test('on a conflict, shows the reason and the current state', async () => {
    logIn(bob)
    let current = pending
    server[`GET ${path}`] = () => json(current)
    server[`POST ${path}/decisions`] = () => {
      current = {
        ...pending,
        status: 'REJECTED',
        finalizedAt: '2026-12-11T11:00:00Z',
        decisions: [{ approver: 'carol', type: 'REJECT', comment: 'Too late', createdAt: '2026-12-11T11:00:00Z' }],
      }
      return problem(409, 'Application is already REJECTED')
    }
    const { user } = visit(path)

    await user.click(await screen.findByRole('button', { name: 'Approve' }))

    await screen.findByText('Too late')
    expect(await alertText()).toBe('Application is already REJECTED')
    expect(screen.getByText('Rejected')).toBeTruthy()
    expect(screen.queryByRole('button', { name: 'Approve' })).toBeNull()
  })

  test('keeps the comment when the decision could not be sent', async () => {
    logIn(bob)
    server[`GET ${path}`] = () => json(pending)
    const { user } = visit(path)
    await user.type(await screen.findByLabelText('Comment (optional)'), 'Go ahead')
    for (const route of Object.keys(server)) server[route] = badGateway
    server[`POST ${path}/decisions`] = badGateway

    await user.click(screen.getByRole('button', { name: 'Approve' }))

    expect(await alertText()).toContain('HTTP 502')
    expect(screen.getByLabelText<HTMLTextAreaElement>('Comment (optional)').value).toBe('Go ahead')
  })

  test('cannot be decided again while a decision is being sent', async () => {
    logIn(bob)
    server[`GET ${path}`] = () => json(pending)
    server[`POST ${path}/decisions`] = () => new Promise(() => {})
    const { user } = visit(path)
    const approve = await screen.findByRole<HTMLButtonElement>('button', { name: 'Approve' })

    await user.click(approve)

    await waitFor(() => expect(approve.disabled).toBe(true))
    expect(screen.getByRole<HTMLButtonElement>('button', { name: 'Reject' }).disabled).toBe(true)
  })

  test('does not show a late error on another application', async () => {
    logIn(bob)
    const other = { ...pending, id: '0197-b', title: 'Office chairs' }
    let refuse: (response: Response) => void = () => {}
    server[`GET ${path}`] = () => json(pending)
    server['GET /applications/0197-b'] = () => json(other)
    server[`POST ${path}/decisions`] = () => new Promise((resolve) => (refuse = resolve))
    const { user, router } = visit(path)
    await user.type(await screen.findByLabelText('Comment (optional)'), 'For the rack')
    await user.click(screen.getByRole('button', { name: 'Approve' }))

    await router.navigate('/applications/0197-b')
    await screen.findByRole('heading', { name: 'Office chairs' })
    refuse(problem(409, 'Application is already REJECTED'))
    await new Promise((resolve) => setTimeout(resolve, 50))

    expect(screen.queryByRole('alert')).toBeNull()
    expect(screen.getByLabelText<HTMLTextAreaElement>('Comment (optional)').value).toBe('')
  })
})

describe('error page', () => {
  test.each([
    ['an HTML 502', badGateway, 'Something went wrong'],
    ['a missing application', () => problem(404, 'Application not found'), 'Not found'],
    ['an id that is not a UUID', () => problem(400, "Failed to convert 'id'"), 'Not found'],
    ['a forbidden request', () => problem(403, 'Your role may not perform this request'), 'Not allowed'],
  ])('explains %s and leads home', async (_, reply, heading) => {
    logIn(alice)
    server['GET /applications/x'] = reply

    visit('/applications/x')

    await screen.findByRole('heading', { name: heading })
    expect(screen.getByRole('link', { name: 'Go to the home page' }).getAttribute('href')).toBe('/')
    expect(screen.getByRole('button', { name: 'Log out' })).toBeTruthy()
  })

  test('retries after the server comes back', async () => {
    sessionStorage.setItem('token', 'token')
    server['GET /me'] = badGateway
    server['GET /applications'] = badGateway
    const { user } = visit('/applications')
    await screen.findByRole('heading', { name: 'Something went wrong' })

    server['GET /me'] = () => json(alice)
    server['GET /applications'] = () => json(pageOf(pending))
    await user.click(screen.getByRole('button', { name: 'Try again' }))

    await screen.findByRole('link', { name: 'Server rack' })
  })

  test('explains an unknown path', async () => {
    visit('/nowhere')

    await screen.findByRole('heading', { name: 'Not found' })
  })
})
