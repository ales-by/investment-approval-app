import { Link, useSearchParams } from 'react-router'
import type { Page } from '../api/types'

export default function Pager({ result }: { result: Page<unknown> }) {
  const [params] = useSearchParams()
  const page = result.page + 1
  const lastPage = Math.max(result.totalPages, 1)
  if (page === 1 && lastPage === 1) return null

  function linkTo(target: number) {
    const next = new URLSearchParams(params)
    next.set('page', String(target))
    return `?${next}`
  }

  return (
    <nav className="pager" aria-label="Pages">
      {page > 1 && <Link to={linkTo(Math.min(page - 1, lastPage))}>Previous</Link>}
      <span>
        Page {page} of {lastPage}
      </span>
      {page < lastPage && <Link to={linkTo(page + 1)}>Next</Link>}
    </nav>
  )
}
