import { Link, useLoaderData, useOutletContext, useSearchParams } from 'react-router'
import { STATUSES, type ApplicationSummary, type Page, type User } from '../api/types'
import ApplicationTable from '../components/ApplicationTable'
import Pager from '../components/Pager'
import { statusParam } from '../domain'
import { label } from '../format'

export default function Applications() {
  const result = useLoaderData<Page<ApplicationSummary>>()
  const me = useOutletContext<User>()
  const [params] = useSearchParams()
  const status = statusParam(params)

  return (
    <>
      <h1>{me.role === 'APPROVER' ? 'All applications' : 'My applications'}</h1>
      <nav className="filter" aria-label="Filter by status">
        <Link to="/applications" aria-current={status ? undefined : 'true'}>
          All
        </Link>
        {STATUSES.map((option) => (
          <Link
            key={option}
            to={`/applications?status=${option}`}
            aria-current={option === status ? 'true' : undefined}
          >
            {label(option)}
          </Link>
        ))}
      </nav>
      {result.items.length > 0 ? (
        <ApplicationTable applications={result.items} />
      ) : (
        <p className="empty">No applications to show.</p>
      )}
      <Pager result={result} />
    </>
  )
}
