import { apiRequest } from '@/shared/api/httpClient'
import type { AdminSubscriptionItem } from '@/features/subscriptions/services/subscriptionService'

export interface AdminCustomerSummary {
  id: string
  email: string
  name: string | null
  taxId: string | null
  country: string | null
  activeSubscriptions: number
  createdAt: string
}

export interface AdminCustomersResponse {
  customers: AdminCustomerSummary[]
  total: number
  limit: number
  offset: number
}

export interface AdminCustomerProviderRef {
  providerAccountId: string
  provider: string
  providerAccountKey: string
  providerCustomerId: string
  createdAt: string
}

export interface AdminCustomerDetail {
  id: string
  email: string
  name: string | null
  taxId: string | null
  country: string | null
  createdAt: string
  updatedAt: string
  providerRefs: AdminCustomerProviderRef[]
  subscriptions: AdminSubscriptionItem[]
}

export function fetchCustomers(params: {
  q?: string
  limit?: number
  offset?: number
}): Promise<AdminCustomersResponse> {
  const qs = new URLSearchParams()
  if (params.q?.trim()) qs.set('q', params.q.trim())
  qs.set('limit', String(params.limit ?? 25))
  qs.set('offset', String(params.offset ?? 0))
  return apiRequest<AdminCustomersResponse>(`/v1/admin/customers?${qs.toString()}`)
}

export function fetchCustomerDetail(customerId: string): Promise<AdminCustomerDetail> {
  return apiRequest<AdminCustomerDetail>(`/v1/admin/customers/${customerId}`)
}
