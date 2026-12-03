import { apiRequest } from '@/shared/api/httpClient'

export interface AdminWebhookSummary {
  id: number
  providerAccountId: string
  provider: string
  providerAccountKey: string
  eventId: string
  eventType: string
  kind: string
  resourceRef: string | null
  status: string
  attempts: number
  lastError: string | null
  providerCreatedAt: string
  receivedAt: string
  processedAt: string | null
  nextAttemptAt: string
}

export interface AdminWebhookDetail extends AdminWebhookSummary {
  payloadJson: string | null
}

export interface AdminWebhooksResponse {
  webhooks: AdminWebhookSummary[]
  total: number
  limit: number
  offset: number
}

export function fetchWebhooks(params: {
  status?: string
  limit?: number
  offset?: number
}): Promise<AdminWebhooksResponse> {
  const qs = new URLSearchParams()
  if (params.status) qs.set('status', params.status)
  qs.set('limit', String(params.limit ?? 25))
  qs.set('offset', String(params.offset ?? 0))
  return apiRequest<AdminWebhooksResponse>(`/v1/admin/webhooks?${qs.toString()}`)
}

export function fetchWebhookDetail(id: number): Promise<AdminWebhookDetail> {
  return apiRequest<AdminWebhookDetail>(`/v1/admin/webhooks/${id}`)
}

export function retryWebhook(id: number): Promise<{ id: number; status: string }> {
  return apiRequest<{ id: number; status: string }>(`/v1/admin/webhooks/${id}/retry`, {
    method: 'POST',
  })
}
