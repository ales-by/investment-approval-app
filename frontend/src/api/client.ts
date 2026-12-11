import { redirect } from 'react-router'

const TOKEN_KEY = 'token'

export class ApiError extends Error {
  /** HTTP status, or 0 when the server could not be reached. */
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

export async function login(username: string, password: string): Promise<void> {
  const { accessToken } = await request<{ accessToken: string }>('/auth/token', {
    method: 'POST',
    body: JSON.stringify({ username, password }),
  })
  sessionStorage.setItem(TOKEN_KEY, accessToken)
}

export function logout(): void {
  sessionStorage.removeItem(TOKEN_KEY)
}

/** Calls the API as the logged-in user. Without a valid token it redirects to the login page. */
export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  const token = sessionStorage.getItem(TOKEN_KEY)
  if (!token) throw redirect('/login')
  try {
    return await request<T>(path, init, token)
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) {
      logout()
      throw redirect('/login')
    }
    throw error
  }
}

async function request<T>(path: string, init: RequestInit, token?: string): Promise<T> {
  const headers = new Headers(init.headers)
  headers.set('Content-Type', 'application/json')
  if (token) headers.set('Authorization', `Bearer ${token}`)

  let response: Response
  try {
    response = await fetch(`/api/v1${path}`, { ...init, headers })
  } catch {
    throw new ApiError(0, 'Cannot reach the server. Check your connection and try again.')
  }

  // Not every response is JSON: nginx answers with HTML when the backend is down.
  const body = await response.json().catch(() => undefined)
  if (!response.ok || body === undefined) {
    throw new ApiError(
      response.status,
      body?.detail ?? `Unexpected response from the server (HTTP ${response.status}). Try again later.`,
    )
  }
  return body
}
