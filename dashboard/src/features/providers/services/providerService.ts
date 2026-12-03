import { apiRequest } from '@/shared/api/httpClient'

export interface SupportedProvider {
  key: string
  capabilities: string[]
}

export interface ProviderAccount {
  id: string
  provider: string
  key: string
  displayName: string
  country: string | null
  secretRef: string
  active: boolean
}

export interface CreateProviderAccountPayload {
  provider: string
  key: string
  displayName: string
  country?: string | null
  secretRef: string
}

export interface UpdateProviderAccountPayload {
  displayName?: string
  country?: string | null
  secretRef?: string
  active?: boolean
}

export async function fetchSupportedProviders(): Promise<SupportedProvider[]> {
  const res = await apiRequest<{ providers: SupportedProvider[] }>('/v1/admin/providers')
  return res.providers
}

export async function fetchProviderAccounts(): Promise<ProviderAccount[]> {
  const res = await apiRequest<{ providerAccounts: ProviderAccount[] }>('/v1/admin/provider-accounts')
  return res.providerAccounts
}

export function createProviderAccount(payload: CreateProviderAccountPayload): Promise<ProviderAccount> {
  return apiRequest<ProviderAccount>('/v1/admin/provider-accounts', {
    method: 'POST',
    body: payload,
  })
}

export function updateProviderAccount(
  id: string,
  payload: UpdateProviderAccountPayload,
): Promise<ProviderAccount> {
  return apiRequest<ProviderAccount>(`/v1/admin/provider-accounts/${id}`, {
    method: 'PATCH',
    body: payload,
  })
}
