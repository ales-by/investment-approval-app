export type Role = 'REQUESTER' | 'APPROVER'

export const STATUSES = ['PENDING', 'APPROVED', 'REJECTED'] as const
export type Status = (typeof STATUSES)[number]

export type DecisionType = 'APPROVE' | 'REJECT'

export type User = { username: string; role: Role }

export type Ref = { id: number; code: string; name: string }

export type Category = Ref & { costCenters: Ref[] }

export type Currency = { code: string; usdRate: number; maxAmount: number }

export type ApplicationSummary = {
  id: string
  title: string
  amount: number
  currency: string
  amountUsd: number
  status: Status
  approvals: number
  requiredApprovals: number
  requestedBy: string
  createdAt: string
}

export type Decision = {
  approver: string
  type: DecisionType
  comment: string | null
  createdAt: string
}

export type ApplicationDetail = ApplicationSummary & {
  description: string
  usdRate: number
  category: Ref
  costCenter: Ref
  finalizedAt: string | null
  decisions: Decision[]
}

export type Page<T> = {
  items: T[]
  page: number
  size: number
  totalElements: number
  totalPages: number
}
