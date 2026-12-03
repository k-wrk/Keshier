<script setup lang="ts">
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import { Lock, Moon, Sun, ShieldAlert } from 'lucide-vue-next'
import { useAuthStore } from '@/stores/useAuthStore'
import { useThemeStore } from '@/stores/useThemeStore'
import { ApiError } from '@/shared/api/httpClient'

const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()

const email = ref('')
const password = ref('')
const isSubmitting = ref(false)
const errorMessage = ref<string | null>(null)

async function handleSubmit() {
  errorMessage.value = null
  isSubmitting.value = true
  try {
    await authStore.login(email.value, password.value)
    await router.push({ name: 'overview' })
  } catch (err) {
    if (err instanceof ApiError) {
      errorMessage.value = err.message
    } else {
      errorMessage.value = 'Unable to sign in. Check your connection and try again.'
    }
  } finally {
    isSubmitting.value = false
  }
}
</script>

<template>
  <div class="relative flex min-h-screen flex-col items-center justify-center px-4 py-12">
    <button
      type="button"
      class="absolute right-5 top-5 rounded-lg border border-[var(--k-border)] bg-[var(--k-surface)] p-2 text-[var(--k-text-secondary)] hover:text-[var(--k-text)] cursor-pointer"
      aria-label="Toggle theme"
      @click="themeStore.toggle()"
    >
      <Sun v-if="themeStore.isDark" class="h-4 w-4" />
      <Moon v-else class="h-4 w-4" />
    </button>

    <div class="w-full max-w-md">
      <div class="mb-8 text-center">
        <div
          class="mx-auto mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--k-primary)] text-white shadow-lg shadow-[#412ad5]/30"
        >
          <Lock class="h-5 w-5" />
        </div>
        <h1 class="text-2xl font-bold tracking-tight">Keshier Admin</h1>
        <p class="mt-1.5 text-sm text-[var(--k-text-secondary)]">
          Sign in with the Superadmin credentials from your deploy config.
        </p>
      </div>

      <div class="k-card p-6 shadow-xl">
        <div
          v-if="!authStore.dashboardEnabled"
          class="flex items-start gap-3 rounded-xl border border-amber-500/30 bg-amber-500/10 p-4 text-sm text-amber-300"
        >
          <ShieldAlert class="mt-0.5 h-5 w-5 shrink-0" />
          <div>
            <p class="font-semibold">Dashboard login is disabled</p>
            <p class="mt-1 text-xs opacity-90">
              Configure <code class="font-mono">KESHIER_DEPLOY_CONFIG</code> (pointing to
              <code class="font-mono">keshier-deploy.json</code>) or
              <code class="font-mono">KESHIER_SUPERADMIN_EMAIL</code> /
              <code class="font-mono">KESHIER_SUPERADMIN_PASSWORD</code> and restart Keshier.
            </p>
          </div>
        </div>

        <form v-else class="space-y-4" @submit.prevent="handleSubmit">
          <div>
            <label for="email" class="mb-1.5 block text-xs font-medium text-[var(--k-text-secondary)]">
              Superadmin Email
            </label>
            <input
              id="email"
              v-model="email"
              type="email"
              required
              autocomplete="username"
              placeholder="admin@keshier.local"
              class="k-input w-full"
            />
          </div>

          <div>
            <label for="password" class="mb-1.5 block text-xs font-medium text-[var(--k-text-secondary)]">
              Password
            </label>
            <input
              id="password"
              v-model="password"
              type="password"
              required
              autocomplete="current-password"
              placeholder="••••••••••••"
              class="k-input w-full"
            />
          </div>

          <p
            v-if="errorMessage"
            class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400"
          >
            {{ errorMessage }}
          </p>

          <button type="submit" :disabled="isSubmitting" class="k-btn-primary w-full py-2.5">
            {{ isSubmitting ? 'Signing in…' : 'Sign in to Dashboard' }}
          </button>
        </form>
      </div>
    </div>
  </div>
</template>
