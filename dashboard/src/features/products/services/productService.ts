import { apiRequest } from '@/shared/api/httpClient'

export interface Product {
  id: string
  key: string
  name: string
  active: boolean
  createdAt: string
}

export interface ApiClientSummary {
  id: string
  productKey: string
  name: string
  keyPrefix: string
  active: boolean
  createdAt: string
}

export interface CreatedApiClient extends ApiClientSummary {
  apiKey: string
}

export interface PlanLimit {
  value: number
  merge: 'max' | 'sum'
}

export interface PlanFeatures {
  flags: Record<string, boolean>
  limits: Record<string, PlanLimit>
}

export interface AdminPlan {
  id: string
  productKey: string
  key: string
  name: string
  segment: 'B2C' | 'B2B'
  billingModel: 'flat' | 'per_seat'
  groupKey: string | null
  features: PlanFeatures
  pastDueGraceDays: number
  active: boolean
}

export interface AdminPlanPrice {
  id: string
  planKey: string
  provider: string
  providerAccountId: string
  providerPriceId: string
  currency: string
  interval: string
  intervalCount: number
  amountMinor: number
  active: boolean
}

export async function fetchProducts(): Promise<Product[]> {
  const res = await apiRequest<{ products: Product[] }>('/v1/admin/products')
  return res.products
}

export function createProduct(payload: { key: string; name: string }): Promise<Product> {
  return apiRequest<Product>('/v1/admin/products', { method: 'POST', body: payload })
}

export function updateProduct(
  productKey: string,
  payload: { name?: string; active?: boolean },
): Promise<Product> {
  return apiRequest<Product>(`/v1/admin/products/${productKey}`, { method: 'PATCH', body: payload })
}

export async function fetchApiClients(productKey: string): Promise<ApiClientSummary[]> {
  const res = await apiRequest<{ apiClients: ApiClientSummary[] }>(
    `/v1/admin/products/${productKey}/api-clients`,
  )
  return res.apiClients
}

export function createApiClient(productKey: string, name: string): Promise<CreatedApiClient> {
  return apiRequest<CreatedApiClient>(`/v1/admin/products/${productKey}/api-clients`, {
    method: 'POST',
    body: { name },
  })
}

export function revokeApiClient(productKey: string, clientId: string): Promise<void> {
  return apiRequest<void>(`/v1/admin/products/${productKey}/api-clients/${clientId}`, {
    method: 'DELETE',
  })
}

export async function fetchPlans(productKey: string, includeInactive = true): Promise<AdminPlan[]> {
  const res = await apiRequest<{ plans: AdminPlan[] }>(
    `/v1/admin/products/${productKey}/plans?includeInactive=${includeInactive}`,
  )
  return res.plans
}

export function createPlan(
  productKey: string,
  payload: {
    key: string
    name: string
    segment: string
    billingModel: string
    groupKey?: string | null
    features: PlanFeatures
    pastDueGraceDays: number
  },
): Promise<AdminPlan> {
  return apiRequest<AdminPlan>(`/v1/admin/products/${productKey}/plans`, {
    method: 'POST',
    body: payload,
  })
}

export function updatePlan(
  productKey: string,
  planKey: string,
  payload: {
    name?: string
    features?: PlanFeatures
    pastDueGraceDays?: number
    active?: boolean
  },
): Promise<AdminPlan> {
  return apiRequest<AdminPlan>(`/v1/admin/products/${productKey}/plans/${planKey}`, {
    method: 'PATCH',
    body: payload,
  })
}

export async function fetchPlanPrices(productKey: string, planKey: string): Promise<AdminPlanPrice[]> {
  const res = await apiRequest<{ prices: AdminPlanPrice[] }>(
    `/v1/admin/products/${productKey}/plans/${planKey}/prices`,
  )
  return res.prices
}

export function createPlanPrice(
  productKey: string,
  planKey: string,
  payload: {
    provider: string
    providerAccountKey: string
    providerPriceId: string
    currency: string
    interval: string
    intervalCount: number
    amountMinor: number
  },
): Promise<AdminPlanPrice> {
  return apiRequest<AdminPlanPrice>(`/v1/admin/products/${productKey}/plans/${planKey}/prices`, {
    method: 'POST',
    body: payload,
  })
}

export function updatePlanPrice(
  productKey: string,
  planKey: string,
  priceId: string,
  payload: {
    providerPriceId?: string
    currency?: string
    interval?: string
    intervalCount?: number
    amountMinor?: number
    active?: boolean
  },
): Promise<AdminPlanPrice> {
  return apiRequest<AdminPlanPrice>(
    `/v1/admin/products/${productKey}/plans/${planKey}/prices/${priceId}`,
    {
      method: 'PATCH',
      body: payload,
    },
  )
}

export function deletePlanPrice(
  productKey: string,
  planKey: string,
  priceId: string,
): Promise<void> {
  return apiRequest<void>(
    `/v1/admin/products/${productKey}/plans/${planKey}/prices/${priceId}`,
    {
      method: 'DELETE',
    },
  )
}
