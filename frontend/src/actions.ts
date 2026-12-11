import { data, redirect, replace, type ActionFunctionArgs } from 'react-router'
import { api, ApiError, login } from './api/client'
import type { ApplicationDetail } from './api/types'

export type ActionError = { error: string }

export async function loginAction({ request }: ActionFunctionArgs) {
  const form = await request.formData()
  try {
    await login(text(form, 'username'), text(form, 'password'))
    return replace('/')
  } catch (error) {
    return failure(error)
  }
}

export async function createApplication({ request }: ActionFunctionArgs) {
  const form = await request.formData()
  const title = text(form, 'title')
  const description = text(form, 'description')
  if (!title.trim() || !description.trim()) {
    return failure(new ApiError(400, 'The title and the description must not be blank.'))
  }
  try {
    const created = await api<ApplicationDetail>('/applications', {
      method: 'POST',
      headers: { 'Idempotency-Key': text(form, 'idempotencyKey') },
      body: JSON.stringify({
        title,
        description,
        amount: Number(text(form, 'amount')),
        currency: text(form, 'currency'),
        categoryId: Number(text(form, 'categoryId')),
        costCenterId: Number(text(form, 'costCenterId')),
      }),
    })
    return redirect(`/applications/${created.id}`)
  } catch (error) {
    return failure(error)
  }
}

export async function decide({ request, params }: ActionFunctionArgs) {
  const form = await request.formData()
  const path = `/applications/${params.id}`
  try {
    await api(`${path}/decisions`, {
      method: 'POST',
      body: JSON.stringify({ type: text(form, 'type'), comment: text(form, 'comment').trim() || null }),
    })
    return redirect(path)
  } catch (error) {
    return failure(error)
  }
}

/**
 * The result of a failed action. React Router reloads the page's data after an action, unless the result has
 * an error status. A conflict means that the data on the page is out of date, so it must reload. After any
 * other failure the reload could fail too, and the error page would replace the form with the user's input.
 */
function failure(error: unknown) {
  if (!(error instanceof ApiError)) throw error
  const body: ActionError = { error: error.message }
  if (error.status === 409) return body
  return data(body, error.status >= 400 ? error.status : 503)
}

function text(form: FormData, name: string): string {
  return String(form.get(name) ?? '')
}
