<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowLeft } from 'lucide-vue-next'
import { fetchCustomerDetail, type AdminCustomerDetail } from '../services/customerService'
import { formatAmount, formatDateTime, formatInterval } from '@/shared/utils/formatters'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import CopyButton from '@/shared/components/CopyButton.vue'

const route = useRoute()
const customer = ref<AdminCustomerDetail | null>(null)
const isLoading = ref(false)
const error = ref<string | null>(null)

onMounted(async () => {
  isLoading.value = true
  try {
    customer.value = await fetchCustomerDetail(String(route.params.customerId))
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load customer'
  } finally {
    isLoading.value = false
  }
})
</script>

<template>
  <div class="space-y-6">
    <div>
      <RouterLink
        to="/customers"
        class="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--k-text-muted)] hover:text-[var(--k-text)]"
      >
        <ArrowLeft class="h-3.5 w-3.5" />
        Back to Customers
      </RouterLink>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div v-if="isLoading" class="k-card p-8 text-center text-sm text-[var(--k-text-muted)]">
      Loading customer…
    </div>

    <template v-else-if="customer">
      <div class="k-card p-6">
        <div class="flex flex-wrap items-start justify-between gap-4">
          <div>
            <h1 class="text-xl font-bold">{{ customer.name || customer.email }}</h1>
            <p class="mt-1 text-sm text-[var(--k-text-secondary)]">{{ customer.email }}</p>
            <div class="mt-2 flex items-center gap-1 font-mono text-xs text-[var(--k-accent)]">
              <span>{{ customer.id }}</span>
              <CopyButton :value="customer.id" />
            </div>
          </div>
          <div class="text-right text-xs text-[var(--k-text-muted)] space-y-1">
            <p>Country: <span class="font-mono text-[var(--k-text)]">{{ customer.country || '—' }}</span></p>
            <p>Tax ID: <span class="font-mono text-[var(--k-text)]">{{ customer.taxId || '—' }}</span></p>
            <p>Created: {{ formatDateTime(customer.createdAt) }}</p>
          </div>
        </div>
      </div>

      <div class="k-card p-5">
        <h2 class="mb-3 text-sm font-semibold">Provider Customer References</h2>
        <div v-if="customer.providerRefs.length === 0" class="text-sm text-[var(--k-text-muted)]">
          No external provider references linked yet.
        </div>
        <div v-else class="space-y-2">
          <div
            v-for="refItem in customer.providerRefs"
            :key="`${refItem.providerAccountId}-${refItem.providerCustomerId}`"
            class="flex flex-wrap items-center justify-between gap-2 rounded-lg bg-[var(--k-code-bg)] px-3 py-2 text-xs"
          >
            <span class="font-medium capitalize">
              {{ refItem.provider }} / <code class="font-mono">{{ refItem.providerAccountKey }}</code>
            </span>
            <div class="flex items-center gap-1 font-mono text-[var(--k-accent)]">
              <span>{{ refItem.providerCustomerId }}</span>
              <CopyButton :value="refItem.providerCustomerId" />
            </div>
          </div>
        </div>
      </div>

      <div class="k-card overflow-hidden">
        <div class="border-b border-[var(--k-border)] px-5 py-3.5">
          <h2 class="text-sm font-semibold">Subscriptions ({{ customer.subscriptions.length }})</h2>
        </div>
        <div class="overflow-x-auto">
          <table class="w-full text-left text-sm">
            <thead class="bg-[var(--k-surface-elevated)] text-xs uppercase tracking-wider text-[var(--k-text-muted)]">
              <tr>
                <th class="px-4 py-2.5">Product / Plan</th>
                <th class="px-4 py-2.5">Status</th>
                <th class="px-4 py-2.5">Price</th>
                <th class="px-4 py-2.5">Period End</th>
                <th class="px-4 py-2.5">Provider Ref</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[var(--k-border)]">
              <tr v-if="customer.subscriptions.length === 0">
                <td colspan="5" class="px-4 py-6 text-center text-[var(--k-text-muted)]">
                  No subscriptions for this customer.
                </td>
              </tr>
              <tr v-for="sub in customer.subscriptions" :key="sub.id">
                <td class="px-4 py-3">
                  <p class="font-medium">{{ sub.planName }}</p>
                  <p class="font-mono text-xs text-[var(--k-text-muted)]">{{ sub.productKey }} / {{ sub.planKey }}</p>
                </td>
                <td class="px-4 py-3">
                  <StatusBadge :status="sub.status" />
                  <span v-if="sub.cancelAtPeriodEnd" class="ml-1.5 text-[11px] text-amber-400">
                    cancels at end
                  </span>
                </td>
                <td class="px-4 py-3 font-mono text-xs">
                  {{ formatAmount(sub.amountMinor, sub.currency) }} {{ formatInterval(sub.interval, sub.intervalCount) }}
                  <span v-if="sub.quantity > 1"> × {{ sub.quantity }}</span>
                </td>
                <td class="px-4 py-3 text-xs text-[var(--k-text-secondary)]">
                  {{ formatDateTime(sub.currentPeriodEnd) }}
                </td>
                <td class="px-4 py-3 font-mono text-xs text-[var(--k-text-muted)]">
                  {{ sub.providerRef }}
                  <CopyButton :value="sub.providerRef" />
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </template>
  </div>
</template>
