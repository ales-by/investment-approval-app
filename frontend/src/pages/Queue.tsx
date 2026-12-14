import { useLoaderData } from 'react-router'
import type { ApplicationSummary, Page } from '../api/types'
import ApplicationTable from '../components/ApplicationTable'
import Pager from '../components/Pager'

export default function Queue() {
  const result = useLoaderData<Page<ApplicationSummary>>()

  return (
    <>
      <h1>Awaiting my decision</h1>
      {result.items.length > 0 ? (
        <ApplicationTable applications={result.items} />
      ) : (
        <p className="empty">Nothing is waiting for your decision.</p>
      )}
      <Pager result={result} />
    </>
  )
}
