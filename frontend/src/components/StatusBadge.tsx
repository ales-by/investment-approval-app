import type { Status } from '../api/types'
import { label } from '../format'

export default function StatusBadge({ status }: { status: Status }) {
  return <span className={`badge badge-${status.toLowerCase()}`}>{label(status)}</span>
}
