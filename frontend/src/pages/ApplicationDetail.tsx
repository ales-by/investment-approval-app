import { Form, useActionData, useLoaderData, useNavigation, useOutletContext } from 'react-router'
import type { ActionError } from '../actions'
import type { ApplicationDetail, User } from '../api/types'
import StatusBadge from '../components/StatusBadge'
import { canDecide } from '../domain'
import { dateTime, money } from '../format'

export default function ApplicationDetailPage() {
  const app = useLoaderData<ApplicationDetail>()
  const me = useOutletContext<User>()
  const error = useActionData<ActionError>()?.error

  return (
    <article>
      <header className="title">
        <h1>{app.title}</h1>
        <StatusBadge status={app.status} />
      </header>

      <dl className="facts card">
        <div>
          <dt>Amount</dt>
          <dd>
            {money(app.amount, app.currency)}
            {app.currency !== 'USD' && (
              <span className="muted usd">
                {money(app.amountUsd, 'USD')} (1 {app.currency} = {app.usdRate} USD)
              </span>
            )}
          </dd>
        </div>
        <div>
          <dt>Approvals</dt>
          <dd>
            {app.approvals} of {app.requiredApprovals}
          </dd>
        </div>
        <div>
          <dt>Category</dt>
          <dd>{app.category.name}</dd>
        </div>
        <div>
          <dt>Cost center</dt>
          <dd>{app.costCenter.name}</dd>
        </div>
        <div>
          <dt>Requested by</dt>
          <dd>{app.requestedBy}</dd>
        </div>
        <div>
          <dt>Created</dt>
          <dd>
            <time dateTime={app.createdAt}>{dateTime(app.createdAt)}</time>
          </dd>
        </div>
        {app.finalizedAt && (
          <div>
            <dt>Finalized</dt>
            <dd>
              <time dateTime={app.finalizedAt}>{dateTime(app.finalizedAt)}</time>
            </dd>
          </div>
        )}
      </dl>

      <section>
        <h2>Description</h2>
        <p className="prose">{app.description}</p>
      </section>

      <section>
        <h2>Decision history</h2>
        {app.decisions.length > 0 ? (
          <ol className="decisions">
            {app.decisions.map((decision) => (
              <li key={decision.approver}>
                <strong>{decision.approver}</strong> {decision.type === 'APPROVE' ? 'approved' : 'rejected'}{' '}
                <time className="muted" dateTime={decision.createdAt}>
                  {dateTime(decision.createdAt)}
                </time>
                {decision.comment && <p className="prose">{decision.comment}</p>}
              </li>
            ))}
          </ol>
        ) : (
          <p className="muted">No decisions yet.</p>
        )}
      </section>

      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {canDecide(me, app) && <DecisionForm key={app.id} />}
    </article>
  )
}

function DecisionForm() {
  const busy = useNavigation().state !== 'idle'

  return (
    <section>
      <h2>Your decision</h2>
      <Form method="post" className="form card">
        <label>
          Comment (optional)
          <textarea name="comment" maxLength={1000} rows={3} />
        </label>
        <p className="muted hint">A decision is final. One rejection rejects the application.</p>
        <div className="actions">
          <button className="approve" name="type" value="APPROVE" disabled={busy}>
            Approve
          </button>
          <button className="reject" name="type" value="REJECT" disabled={busy}>
            Reject
          </button>
        </div>
      </Form>
    </section>
  )
}
