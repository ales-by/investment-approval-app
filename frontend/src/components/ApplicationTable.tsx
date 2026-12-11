import { Link } from 'react-router'
import type { ApplicationSummary } from '../api/types'
import { dateTime, money } from '../format'
import StatusBadge from './StatusBadge'

export default function ApplicationTable({ applications }: { applications: ApplicationSummary[] }) {
  return (
    <table className="applications">
      <thead>
        <tr>
          <th scope="col">Title</th>
          <th scope="col">Requested by</th>
          <th scope="col" className="amount">
            Amount
          </th>
          <th scope="col">Approvals</th>
          <th scope="col">Status</th>
          <th scope="col">Created</th>
        </tr>
      </thead>
      <tbody>
        {applications.map((app) => (
          <tr key={app.id}>
            <th scope="row">
              <Link to={`/applications/${app.id}`}>{app.title}</Link>
            </th>
            <td data-label="Requested by">{app.requestedBy}</td>
            <td data-label="Amount" className="amount">
              {money(app.amount, app.currency)}
              {app.currency !== 'USD' && <span className="muted usd">{money(app.amountUsd, 'USD')}</span>}
            </td>
            <td data-label="Approvals">
              {app.approvals} of {app.requiredApprovals}
            </td>
            <td data-label="Status">
              <StatusBadge status={app.status} />
            </td>
            <td data-label="Created">
              <time dateTime={app.createdAt}>{dateTime(app.createdAt)}</time>
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  )
}
