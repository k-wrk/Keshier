import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import {
  fetchAdminMe,
  fetchAuthStatus,
  loginAdmin,
  logoutAdmin,
  type AdminIdentity,
} from '@/features/auth/services/authService'

export const useAuthStore = defineStore('auth', () => {
  const user = ref<AdminIdentity | null>(null)
  const initialized = ref(false)
  const dashboardEnabled = ref(true)

  const isAuthenticated = computed(() => user.value !== null)

  async function hydrate() {
    if (initialized.value) return
    try {
      const status = await fetchAuthStatus()
      dashboardEnabled.value = status.dashboardEnabled
      if (status.dashboardEnabled) {
        user.value = await fetchAdminMe()
      }
    } catch {
      user.value = null
    } finally {
      initialized.value = true
    }
  }

  async function login(email: string, password: string) {
    const res = await loginAdmin(email, password)
    user.value = {
      email: res.email,
      role: res.role,
      authMethod: 'session',
    }
    initialized.value = true
  }

  async function logout() {
    try {
      await logoutAdmin()
    } finally {
      user.value = null
    }
  }

  function clearSession() {
    user.value = null
  }

  return {
    user,
    initialized,
    dashboardEnabled,
    isAuthenticated,
    hydrate,
    login,
    logout,
    clearSession,
  }
})
