<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { fetchSubscriptions, type AdminSubscriptionItem } from '../services/subscriptionService'
import { fetchProducts, type Product } from '@/features/products/services/productService'
import { formatAmount, formatDateTime, formatInterval } from '@/shared/utils/formatters'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import CopyButton from '@/shared/components/CopyButton.vue'

const subscriptions = ref<AdminSubscriptionItem[]>([])
const products = ref<Product[]>([])
const total = ref(0)
const offset = ref(0)
const limit = 25

const selectedProduct = ref('')
const selectedStatus = ref('')
const isLoading = ref(false)
const error = ref<string | null>(null)

const statuses = ['active', 'trialing', 'past_due', 'paused', 'incomplete', 'canceled', 'expired']

async function load(resetOffset = false) {
  if (resetOffset) offset.value = 0
  isLoading.value = true
  error.value = null
  try {
    const res = await fetchSubscriptions({
      productKey: selectedProduct.value || undefined,
      status: selectedStatus.value || undefined,
      limit,
      offset: offset.value,
    })
    subscriptions.value = res.subscriptions
    total.value = res.total
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load subscriptions'
  } finally {
    isLoading.value = false
  }
}

onMounted(async () => {
  try {
    products.value = await fetchProducts()
  } catch {
    // ignore filter list failure
  }
  await load()
})
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Subscriptions</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Synced subscription states across all products and payment providers.
        </p>
      </div>
      <div class="flex flex-wrap items-center gap-2">
        <select v-model="selectedProduct" class="k-input" @change="load(true)">
          <option value="">All products</option>
          <option v-for="p in products" :key="p.id" :value="p.key">{{ p.name }} ({{ p.key }})</option>
        </select>
        <select v-model="selectedStatus" class="k-input" @change="load(true)">
          <option value="">All statuses</option>
          <option v-for="st in statuses" :key="st" :value="st">{{ st }}</option>
        </select>
      </div>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div class="k-card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b border-[var(--k-border)] bg-[var(--k-surface-elevated)] text-xs uppercase tracking-wider text-[var(--k-text-muted)]">
            <tr>
              <th class="px-4 py-3">Customer</th>
              <th class="px-4 py-3">Product / Plan</th>
              <th class="px-4 py-3">Status</th>
              <th class="px-4 py-3">Billing</th>
              <th class="px-4 py-3">Period End</th>
              <th class="px-4 py-3">Provider Ref</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[var(--k-border)]">
            <tr v-if="isLoading">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">Loading subscriptions…</td>
            </tr>
            <tr v-else-if="subscriptions.length === 0">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">No subscriptions found.</td>
            </tr>
            <tr v-for="sub in subscriptions" :key="sub.id" class="hover:bg-[var(--k-surface-hover)]">
              <td class="px-4 py-3">
                <RouterLink
                  :to="{ name: 'customer-detail', params: { customerId: sub.customerId } }"
                  class="font-medium text-[var(--k-accent)] hover:underline"
                >
                  {{ sub.customerEmail }}
                </RouterLink>
                <p class="font-mono text-[11px] text-[var(--k-text-muted)]">{{ sub.customerId }}</p>
              </td>
              <td class="px-4 py-3">
                <p class="font-medium">{{ sub.planName }}</p>
                <p class="font-mono text-xs text-[var(--k-text-muted)]">{{ sub.productKey }} / {{ sub.planKey }}</p>
              </td>
              <td class="px-4 py-3">
                <StatusBadge :status="sub.status" />
                <p v-if="sub.cancelAtPeriodEnd" class="mt-1 text-[11px] text-amber-400">Cancels at period end</p>
              </td>
              <td class="px-4 py-3 font-mono text-xs">
                {{ formatAmount(sub.amountMinor, sub.currency) }} {{ formatInterval(sub.interval, sub.intervalCount) }}
                <span v-if="sub.quantity > 1"> × {{ sub.quantity }}</span>
              </td>
              <td class="px-4 py-3 text-xs text-[var(--k-text-secondary)]">
                {{ formatDateTime(sub.currentPeriodEnd) }}
              </td>
              <td class="px-4 py-3 font-mono text-xs text-[var(--k-text-muted)]">
                {{ sub.provider }} · {{ sub.providerRef }}
                <CopyButton :value="sub.providerRef" />
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="flex items-center justify-between border-t border-[var(--k-border)] px-4 py-3 text-xs text-[var(--k-text-muted)]">
        <span>Showing {{ subscriptions.length }} of {{ total }}</span>
        <div class="flex gap-2">
          <button
            type="button"
            class="k-btn-secondary py-1 text-xs"
            :disabled="offset === 0"
            @click="offset = Math.max(0, offset - limit); load()"
          >
            Previous
          </button>
          <button
            type="button"
            class="k-btn-secondary py-1 text-xs"
            :disabled="offset + limit >= total"
            @click="offset += limit; load()"
          >
            Next
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
