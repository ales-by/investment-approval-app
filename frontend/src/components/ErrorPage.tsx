import { isRouteErrorResponse, Link, useRevalidator, useRouteError } from 'react-router'
import { ApiError } from '../api/client'

export default function ErrorPage() {
  const error = useRouteError()
  const { revalidate } = useRevalidator()
  const status = error instanceof ApiError || isRouteErrorResponse(error) ? error.status : undefined
  const temporary = status === 0 || (status !== undefined && status >= 500)
  const { title, message } = describe(error, status)

  return (
    <section className="error-page" role="alert">
      <h1>{title}</h1>
      <p>{message}</p>
      <p className="actions">
        {temporary && (
          <button type="button" onClick={() => revalidate()}>
            Try again
          </button>
        )}
        <Link to="/">Go to the home page</Link>
      </p>
    </section>
  )
}

function describe(error: unknown, status: number | undefined) {
  // The backend answers 400 to an application id in the URL that is not a UUID.
  if (status === 404 || status === 400) {
    return { title: 'Not found', message: 'This page or application does not exist, or you cannot see it.' }
  }
  if (status === 403) {
    return { title: 'Not allowed', message: 'Your role cannot open this page.' }
  }
  return {
    title: 'Something went wrong',
    message: error instanceof ApiError ? error.message : 'An unexpected error occurred.',
  }
}
