import { ref } from 'vue'
import {
  fetchOverview,
  triggerReconcile,
  type AdminOverview,
  type ReconcileReport,
} from '../services/overviewService'

export function useOverview() {
  const overview = ref<AdminOverview | null>(null)
  const isLoading = ref(false)
  const error = ref<string | null>(null)

  const isReconciling = ref(false)
  const reconcileReport = ref<ReconcileReport | null>(null)
  const reconcileError = ref<string | null>(null)

  async function load() {
    isLoading.value = true
    error.value = null
    try {
      overview.value = await fetchOverview()
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'Failed to load overview'
    } finally {
      isLoading.value = false
    }
  }

  async function runReconcile() {
    isReconciling.value = true
    reconcileError.value = null
    reconcileReport.value = null
    try {
      reconcileReport.value = await triggerReconcile()
      await load()
    } catch (err: unknown) {
      reconcileError.value = err instanceof Error ? err.message : 'Reconciliation failed'
    } finally {
      isReconciling.value = false
    }
  }

  return {
    overview,
    isLoading,
    error,
    isReconciling,
    reconcileReport,
    reconcileError,
    load,
    runReconcile,
  }
}
