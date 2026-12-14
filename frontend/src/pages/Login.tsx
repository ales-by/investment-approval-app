import { Form, useActionData, useNavigation } from 'react-router'
import type { ActionError } from '../actions'

export default function Login() {
  const error = useActionData<ActionError>()?.error
  const busy = useNavigation().state !== 'idle'

  return (
    <main className="login">
      <h1>Investment Approval</h1>
      <Form method="post" className="form card">
        <label>
          Username
          <input name="username" autoComplete="username" required maxLength={100} />
        </label>
        <label>
          Password
          <input name="password" type="password" autoComplete="current-password" required maxLength={200} />
        </label>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
        <button className="primary" disabled={busy}>
          {busy ? 'Logging in…' : 'Log in'}
        </button>
      </Form>
    </main>
  )
}
