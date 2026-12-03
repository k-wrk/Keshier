import { apiRequest } from '@/shared/api/httpClient'

export interface AdminSubscriptionItem {
  id: string
  customerId: string
  customerEmail: string
  productKey: string
  productName: string
  planKey: string
  planName: string
  provider: string
  providerAccountKey: string
  providerRef: string
  status: string
  quantity: number
  collectionMethod: string
  currency: string
  interval: string
  intervalCount: number
  amountMinor: number
  currentPeriodStart: string | null
  currentPeriodEnd: string | null
  trialEnd: string | null
  cancelAtPeriodEnd: boolean
  canceledAt: string | null
  endedAt: string | null
  updatedAt: string
}

export interface AdminSubscriptionsResponse {
  subscriptions: AdminSubscriptionItem[]
  total: number
  limit: number
  offset: number
}

export function fetchSubscriptions(params: {
  productKey?: string
  status?: string
  limit?: number
  offset?: number
}): Promise<AdminSubscriptionsResponse> {
  const qs = new URLSearchParams()
  if (params.productKey) qs.set('productKey', params.productKey)
  if (params.status) qs.set('status', params.status)
  qs.set('limit', String(params.limit ?? 25))
  qs.set('offset', String(params.offset ?? 0))
  return apiRequest<AdminSubscriptionsResponse>(`/v1/admin/subscriptions?${qs.toString()}`)
}
