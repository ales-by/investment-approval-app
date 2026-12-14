import { redirect, type RouteObject } from 'react-router'
import { createApplication, decide, loginAction } from './actions'
import { api } from './api/client'
import type { ApplicationDetail, ApplicationSummary, Category, Currency, Page, User } from './api/types'
import ErrorPage from './components/ErrorPage'
import Layout from './components/Layout'
import { pageParam, statusParam } from './domain'
import ApplicationDetailPage from './pages/ApplicationDetail'
import Applications from './pages/Applications'
import Login from './pages/Login'
import NewApplication from './pages/NewApplication'
import Queue from './pages/Queue'

export const routes: RouteObject[] = [
  { path: '/login', Component: Login, ErrorBoundary: ErrorPage, action: loginAction },
  {
    path: '/',
    Component: Layout,
    ErrorBoundary: ErrorPage,
    hydrateFallbackElement: <p className="loading">Loading…</p>,
    loader: loadUser,
    // The user cannot change while the layout is on screen.
    shouldRevalidate: () => false,
    children: [
      {
        // Shows the errors of the pages below inside the layout, so the menu stays usable.
        ErrorBoundary: ErrorPage,
        children: [
          { index: true, loader: async () => redirect(homePath(await loadUser())) },
          {
            path: 'applications',
            Component: Applications,
            loader: ({ request }) => api<Page<ApplicationSummary>>(`/applications?${listQuery(request)}`),
          },
          {
            path: 'queue',
            Component: Queue,
            loader: ({ request }) =>
              api<Page<ApplicationSummary>>(`/applications/awaiting-my-decision?${pageQuery(request)}`),
          },
          {
            path: 'applications/new',
            Component: NewApplication,
            loader: () => Promise.all([api<Category[]>('/categories'), api<Currency[]>('/currencies')]),
            action: createApplication,
          },
          {
            path: 'applications/:id',
            Component: ApplicationDetailPage,
            loader: ({ params }) => api<ApplicationDetail>(`/applications/${params.id}`),
            action: decide,
          },
        ],
      },
    ],
  },
]

function loadUser() {
  return api<User>('/me')
}

function homePath(user: User) {
  return user.role === 'APPROVER' ? '/queue' : '/applications'
}

function pageQuery(request: Request) {
  const page = pageParam(new URL(request.url).searchParams)
  return new URLSearchParams({ page: String(page - 1) })
}

function listQuery(request: Request) {
  const query = pageQuery(request)
  const status = statusParam(new URL(request.url).searchParams)
  if (status) query.set('status', status)
  return query
}
