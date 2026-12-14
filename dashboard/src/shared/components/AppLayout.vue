<script setup lang="ts">
import { ref } from 'vue'
import { RouterLink, useRoute, useRouter } from 'vue-router'
import {
  LayoutDashboard,
  Boxes,
  Plug,
  Users,
  CreditCard,
  Webhook,
  Sun,
  Moon,
  LogOut,
  Menu,
  X,
} from 'lucide-vue-next'
import { useAuthStore } from '@/stores/useAuthStore'
import { useThemeStore } from '@/stores/useThemeStore'

const route = useRoute()
const router = useRouter()
const authStore = useAuthStore()
const themeStore = useThemeStore()
const mobileOpen = ref(false)

const operationLinks = [
  { name: 'overview', label: 'Overview', to: '/', icon: LayoutDashboard },
  { name: 'customers', label: 'Customers', to: '/customers', icon: Users },
  { name: 'subscriptions', label: 'Subscriptions', to: '/subscriptions', icon: CreditCard },
  { name: 'webhooks', label: 'Webhooks', to: '/webhooks', icon: Webhook },
]

const catalogLinks = [
  { name: 'products', label: 'Products & Plans', to: '/products', icon: Boxes },
  { name: 'providers', label: 'Provider Accounts', to: '/providers', icon: Plug },
]

function isActive(name: string): boolean {
  if (name === 'products' && route.name === 'product-detail') return true
  if (name === 'customers' && route.name === 'customer-detail') return true
  return route.name === name
}

async function handleLogout() {
  await authStore.logout()
  await router.push({ name: 'login' })
}
</script>

<template>
  <div class="flex min-h-screen bg-[var(--k-bg)] text-[var(--k-text)]">
    <!-- Mobile overlay -->
    <div
      v-if="mobileOpen"
      class="fixed inset-0 z-30 bg-black/60 backdrop-blur-xs lg:hidden"
      @click="mobileOpen = false"
    />

    <!-- Sidebar -->
    <aside
      class="fixed inset-y-0 left-0 z-40 flex w-64 flex-col border-r border-[var(--k-border)] bg-[var(--k-surface)] transition-transform lg:static lg:translate-x-0"
      :class="mobileOpen ? 'translate-x-0' : '-translate-x-full'"
    >
      <div class="flex h-16 items-center justify-between border-b border-[var(--k-border)] px-5">
        <RouterLink to="/" class="flex items-center gap-2.5" @click="mobileOpen = false">
          <div
            class="flex h-8 w-8 items-center justify-center rounded-lg bg-[var(--k-primary)] font-mono text-sm font-bold text-white"
          >
            K
          </div>
          <div>
            <p class="text-sm font-bold leading-none tracking-tight">Keshier</p>
            <p class="mt-0.5 text-[11px] text-[var(--k-text-muted)]">Billing Admin</p>
          </div>
        </RouterLink>
        <button
          type="button"
          class="rounded-lg p-1 text-[var(--k-text-muted)] lg:hidden"
          @click="mobileOpen = false"
        >
          <X class="h-5 w-5" />
        </button>
      </div>

      <nav class="flex-1 space-y-6 overflow-y-auto px-3 py-5">
        <div>
          <p class="mb-2 px-3 text-[11px] font-semibold uppercase tracking-wider text-[var(--k-text-muted)]">
            Operations
          </p>
          <div class="space-y-1">
            <RouterLink
              v-for="item in operationLinks"
              :key="item.name"
              :to="item.to"
              class="flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors"
              :class="
                isActive(item.name)
                  ? 'bg-[var(--k-primary)] text-white shadow-sm shadow-[#412ad5]/30'
                  : 'text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-hover)] hover:text-[var(--k-text)]'
              "
              @click="mobileOpen = false"
            >
              <component :is="item.icon" class="h-4 w-4" />
              {{ item.label }}
            </RouterLink>
          </div>
        </div>

        <div>
          <p class="mb-2 px-3 text-[11px] font-semibold uppercase tracking-wider text-[var(--k-text-muted)]">
            Catalog & Setup
          </p>
          <div class="space-y-1">
            <RouterLink
              v-for="item in catalogLinks"
              :key="item.name"
              :to="item.to"
              class="flex items-center gap-2.5 rounded-lg px-3 py-2 text-sm font-medium transition-colors"
              :class="
                isActive(item.name)
                  ? 'bg-[var(--k-primary)] text-white shadow-sm shadow-[#412ad5]/30'
                  : 'text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-hover)] hover:text-[var(--k-text)]'
              "
              @click="mobileOpen = false"
            >
              <component :is="item.icon" class="h-4 w-4" />
              {{ item.label }}
            </RouterLink>
          </div>
        </div>
      </nav>

      <div class="border-t border-[var(--k-border)] p-4">
        <div class="flex items-center justify-between gap-2">
          <div class="min-w-0">
            <p class="truncate text-xs font-medium">{{ authStore.user?.email }}</p>
            <p class="text-[11px] uppercase tracking-wider text-[var(--k-text-muted)]">
              {{ authStore.user?.role }}
            </p>
          </div>
          <button
            type="button"
            class="rounded-lg p-1.5 text-[var(--k-text-muted)] hover:bg-[var(--k-surface-hover)] hover:text-rose-400 cursor-pointer"
            title="Sign out"
            @click="handleLogout"
          >
            <LogOut class="h-4 w-4" />
          </button>
        </div>
      </div>
    </aside>

    <!-- Main area -->
    <div class="flex min-w-0 flex-1 flex-col">
      <header
        class="sticky top-0 z-20 flex h-16 items-center justify-between border-b border-[var(--k-border)] px-4 backdrop-blur-md lg:px-8"
        style="background-color: var(--k-glass)"
      >
        <div class="flex items-center gap-3">
          <button
            type="button"
            class="rounded-lg p-1.5 text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-hover)] lg:hidden"
            @click="mobileOpen = true"
          >
            <Menu class="h-5 w-5" />
          </button>
          <span class="text-sm font-medium text-[var(--k-text-secondary)]">
            {{ route.meta.title || 'Dashboard' }}
          </span>
        </div>

        <div class="flex items-center gap-2">
          <button
            type="button"
            class="rounded-lg border border-[var(--k-border)] p-2 text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-hover)] hover:text-[var(--k-text)] cursor-pointer"
            :title="themeStore.isDark ? 'Switch to light mode' : 'Switch to dark mode'"
            @click="themeStore.toggle()"
          >
            <Sun v-if="themeStore.isDark" class="h-4 w-4" />
            <Moon v-else class="h-4 w-4" />
          </button>
        </div>
      </header>

      <main class="mx-auto w-full max-w-7xl flex-1 px-4 py-6 lg:px-8">
        <slot />
      </main>
    </div>
  </div>
</template>
