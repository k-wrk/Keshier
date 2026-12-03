<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { Search } from 'lucide-vue-next'
import { fetchCustomers, type AdminCustomerSummary } from '../services/customerService'
import { formatDateTime } from '@/shared/utils/formatters'
import CopyButton from '@/shared/components/CopyButton.vue'

const query = ref('')
const customers = ref<AdminCustomerSummary[]>([])
const total = ref(0)
const offset = ref(0)
const limit = 25
const isLoading = ref(false)
const error = ref<string | null>(null)

async function load(resetOffset = false) {
  if (resetOffset) offset.value = 0
  isLoading.value = true
  error.value = null
  try {
    const res = await fetchCustomers({ q: query.value, limit, offset: offset.value })
    customers.value = res.customers
    total.value = res.total
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load customers'
  } finally {
    isLoading.value = false
  }
}

onMounted(() => load())

function prevPage() {
  offset.value = Math.max(0, offset.value - limit)
  load()
}

function nextPage() {
  if (offset.value + limit < total.value) {
    offset.value += limit
    load()
  }
}
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Customers</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Canonical customer identities (ULID) shared across all products.
        </p>
      </div>
      <form class="flex items-center gap-2" @submit.prevent="load(true)">
        <div class="relative">
          <Search class="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-[var(--k-text-muted)]" />
          <input
            v-model="query"
            type="search"
            placeholder="Search email, name or ULID…"
            class="k-input w-64 pl-9"
          />
        </div>
        <button type="submit" class="k-btn-secondary">Search</button>
      </form>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div class="k-card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b border-[var(--k-border)] bg-[var(--k-surface-elevated)] text-xs uppercase tracking-wider text-[var(--k-text-muted)]">
            <tr>
              <th class="px-4 py-3">Customer ULID</th>
              <th class="px-4 py-3">Email</th>
              <th class="px-4 py-3">Name</th>
              <th class="px-4 py-3">Country</th>
              <th class="px-4 py-3">Live Subs</th>
              <th class="px-4 py-3">Created</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[var(--k-border)]">
            <tr v-if="isLoading">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">Loading customers…</td>
            </tr>
            <tr v-else-if="customers.length === 0">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">No customers found.</td>
            </tr>
            <tr v-for="c in customers" :key="c.id" class="hover:bg-[var(--k-surface-hover)]">
              <td class="px-4 py-3 font-mono text-xs">
                <RouterLink
                  :to="{ name: 'customer-detail', params: { customerId: c.id } }"
                  class="text-[var(--k-accent)] hover:underline"
                >
                  {{ c.id }}
                </RouterLink>
                <CopyButton :value="c.id" />
              </td>
              <td class="px-4 py-3 font-medium">{{ c.email }}</td>
              <td class="px-4 py-3 text-[var(--k-text-secondary)]">{{ c.name || '—' }}</td>
              <td class="px-4 py-3 font-mono text-xs">{{ c.country || '—' }}</td>
              <td class="px-4 py-3 font-mono text-xs font-semibold">{{ c.activeSubscriptions }}</td>
              <td class="px-4 py-3 text-xs text-[var(--k-text-secondary)]">{{ formatDateTime(c.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="flex items-center justify-between border-t border-[var(--k-border)] px-4 py-3 text-xs text-[var(--k-text-muted)]">
        <span>Showing {{ customers.length }} of {{ total }}</span>
        <div class="flex gap-2">
          <button type="button" class="k-btn-secondary py-1 text-xs" :disabled="offset === 0" @click="prevPage">
            Previous
          </button>
          <button
            type="button"
            class="k-btn-secondary py-1 text-xs"
            :disabled="offset + limit >= total"
            @click="nextPage"
          >
            Next
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
