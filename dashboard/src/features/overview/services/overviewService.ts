import { apiRequest } from '@/shared/api/httpClient'

export interface AdminOverview {
  productsTotal: number
  productsActive: number
  plansActive: number
  providerAccountsActive: number
  customersTotal: number
  subscriptionsByStatus: Record<string, number>
  webhooksByStatus: Record<string, number>
  oldestPendingWebhookAgeSeconds: number
}

export interface ReconcileReport {
  accountsChecked: number
  subscriptionsScanned: number
  divergencesCorrected: number
  localOrphansDetected: number
  skippedDueToLock: boolean
}

export function fetchOverview(): Promise<AdminOverview> {
  return apiRequest<AdminOverview>('/v1/admin/overview')
}

export function triggerReconcile(): Promise<ReconcileReport> {
  return apiRequest<ReconcileReport>('/v1/admin/reconcile', { method: 'POST' })
}
