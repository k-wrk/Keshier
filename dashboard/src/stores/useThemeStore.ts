import { defineStore } from 'pinia'
import { ref } from 'vue'

const STORAGE_KEY = 'keshier_admin_theme'

export const useThemeStore = defineStore('theme', () => {
  const stored = typeof window !== 'undefined' ? window.localStorage.getItem(STORAGE_KEY) : null
  const isDark = ref(stored ? stored === 'dark' : true)

  function applyTheme() {
    if (typeof document === 'undefined') return
    document.documentElement.classList.toggle('dark', isDark.value)
  }

  function toggle() {
    isDark.value = !isDark.value
    if (typeof window !== 'undefined') {
      window.localStorage.setItem(STORAGE_KEY, isDark.value ? 'dark' : 'light')
    }
    applyTheme()
  }

  applyTheme()

  return { isDark, toggle, applyTheme }
})
