import { ref } from 'vue'
import {
  createProviderAccount,
  fetchProviderAccounts,
  fetchSupportedProviders,
  updateProviderAccount,
  type CreateProviderAccountPayload,
  type ProviderAccount,
  type SupportedProvider,
  type UpdateProviderAccountPayload,
} from '../services/providerService'

export function useProviderAccounts() {
  const accounts = ref<ProviderAccount[]>([])
  const supportedProviders = ref<SupportedProvider[]>([])
  const isLoading = ref(false)
  const error = ref<string | null>(null)

  async function load() {
    isLoading.value = true
    error.value = null
    try {
      const [accountList, providerList] = await Promise.all([
        fetchProviderAccounts(),
        fetchSupportedProviders(),
      ])
      accounts.value = accountList
      supportedProviders.value = providerList
    } catch (err: unknown) {
      error.value = err instanceof Error ? err.message : 'Failed to load provider accounts'
    } finally {
      isLoading.value = false
    }
  }

  async function create(payload: CreateProviderAccountPayload) {
    const created = await createProviderAccount(payload)
    accounts.value = [...accounts.value, created]
    return created
  }

  async function update(id: string, payload: UpdateProviderAccountPayload) {
    const updated = await updateProviderAccount(id, payload)
    accounts.value = accounts.value.map((a) => (a.id === id ? updated : a))
    return updated
  }

  return { accounts, supportedProviders, isLoading, error, load, create, update }
}
