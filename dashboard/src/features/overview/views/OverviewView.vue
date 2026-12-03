<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { RouterLink } from 'vue-router'
import {
  Boxes,
  CreditCard,
  RefreshCw,
  Users,
  Webhook,
  Plug,
  AlertTriangle,
  CheckCircle2,
} from 'lucide-vue-next'
import { useOverview } from '../composables/useOverview'
import { formatDurationSeconds } from '@/shared/utils/formatters'
import StatusBadge from '@/shared/components/StatusBadge.vue'

const {
  overview,
  isLoading,
  error,
  isReconciling,
  reconcileReport,
  reconcileError,
  load,
  runReconcile,
} = useOverview()

onMounted(() => {
  load()
})

const liveSubscriptions = computed(() => {
  const map = overview.value?.subscriptionsByStatus ?? {}
  return (map.active ?? 0) + (map.trialing ?? 0) + (map.past_due ?? 0)
})

const failedWebhooks = computed(() => overview.value?.webhooksByStatus?.failed ?? 0)
const pendingWebhooks = computed(() => overview.value?.webhooksByStatus?.received ?? 0)
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Overview</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Operational health, catalog totals, and billing sync across all products.
        </p>
      </div>
      <div class="flex items-center gap-2">
        <button type="button" class="k-btn-secondary inline-flex items-center gap-2" :disabled="isLoading" @click="load">
          <RefreshCw class="h-4 w-4" :class="{ 'animate-spin': isLoading }" />
          Refresh
        </button>
        <button
          type="button"
          class="k-btn-primary inline-flex items-center gap-2"
          :disabled="isReconciling"
          @click="runReconcile"
        >
          <RefreshCw class="h-4 w-4" :class="{ 'animate-spin': isReconciling }" />
          {{ isReconciling ? 'Reconciling…' : 'Run Reconcile' }}
        </button>
      </div>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div
      v-if="reconcileReport"
      class="flex items-start gap-3 rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-4 text-sm"
    >
      <CheckCircle2 class="mt-0.5 h-5 w-5 shrink-0 text-emerald-400" />
      <div class="space-y-1">
        <p class="font-semibold text-emerald-300">
          {{ reconcileReport.skippedDueToLock ? 'Reconciliation skipped (another replica holds the lock)' : 'Reconciliation completed' }}
        </p>
        <p class="font-mono text-xs text-[var(--k-text-secondary)]">
          accounts={{ reconcileReport.accountsChecked }} · scanned={{ reconcileReport.subscriptionsScanned }} ·
          divergences={{ reconcileReport.divergencesCorrected }} · orphans={{ reconcileReport.localOrphansDetected }}
        </p>
      </div>
    </div>

    <p v-if="reconcileError" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ reconcileError }}
    </p>

    <!-- KPI Cards -->
    <div v-if="overview" class="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
      <RouterLink to="/products" class="k-card p-5 transition hover:border-[var(--k-primary)]">
        <div class="flex items-center justify-between text-[var(--k-text-muted)]">
          <span class="text-xs font-medium uppercase tracking-wider">Products & Plans</span>
          <Boxes class="h-4 w-4 text-[var(--k-accent)]" />
        </div>
        <p class="mt-3 font-mono text-3xl font-bold">{{ overview.productsActive }}</p>
        <p class="mt-1 text-xs text-[var(--k-text-secondary)]">
          {{ overview.productsTotal }} total · {{ overview.plansActive }} active plans
        </p>
      </RouterLink>

      <RouterLink to="/customers" class="k-card p-5 transition hover:border-[var(--k-primary)]">
        <div class="flex items-center justify-between text-[var(--k-text-muted)]">
          <span class="text-xs font-medium uppercase tracking-wider">Customers</span>
          <Users class="h-4 w-4 text-[var(--k-accent)]" />
        </div>
        <p class="mt-3 font-mono text-3xl font-bold">{{ overview.customersTotal }}</p>
        <p class="mt-1 text-xs text-[var(--k-text-secondary)]">Canonical ULID records</p>
      </RouterLink>

      <RouterLink to="/subscriptions" class="k-card p-5 transition hover:border-[var(--k-primary)]">
        <div class="flex items-center justify-between text-[var(--k-text-muted)]">
          <span class="text-xs font-medium uppercase tracking-wider">Live Subscriptions</span>
          <CreditCard class="h-4 w-4 text-[var(--k-accent)]" />
        </div>
        <p class="mt-3 font-mono text-3xl font-bold">{{ liveSubscriptions }}</p>
        <p class="mt-1 text-xs text-[var(--k-text-secondary)]">
          Active, trialing & past due
        </p>
      </RouterLink>

      <RouterLink to="/webhooks" class="k-card p-5 transition hover:border-[var(--k-primary)]">
        <div class="flex items-center justify-between text-[var(--k-text-muted)]">
          <span class="text-xs font-medium uppercase tracking-wider">Webhook Queue</span>
          <AlertTriangle v-if="failedWebhooks > 0" class="h-4 w-4 text-rose-400" />
          <Webhook v-else class="h-4 w-4 text-[var(--k-accent)]" />
        </div>
        <p class="mt-3 font-mono text-3xl font-bold" :class="failedWebhooks > 0 ? 'text-rose-400' : ''">
          {{ failedWebhooks }}
        </p>
        <p class="mt-1 text-xs text-[var(--k-text-secondary)]">
          failed · {{ pendingWebhooks }} pending (oldest {{ formatDurationSeconds(overview.oldestPendingWebhookAgeSeconds) }})
        </p>
      </RouterLink>
    </div>

    <!-- Breakdown cards -->
    <div v-if="overview" class="grid gap-4 lg:grid-cols-2">
      <div class="k-card p-5">
        <div class="mb-4 flex items-center justify-between">
          <h2 class="text-sm font-semibold">Subscriptions by Status</h2>
          <RouterLink to="/subscriptions" class="text-xs text-[var(--k-accent)] hover:underline">
            View all →
          </RouterLink>
        </div>
        <div v-if="Object.keys(overview.subscriptionsByStatus).length === 0" class="text-sm text-[var(--k-text-muted)]">
          No subscriptions synced yet.
        </div>
        <div v-else class="space-y-2.5">
          <div
            v-for="(count, status) in overview.subscriptionsByStatus"
            :key="status"
            class="flex items-center justify-between rounded-lg bg-[var(--k-code-bg)] px-3 py-2"
          >
            <StatusBadge :status="String(status)" />
            <span class="font-mono text-sm font-semibold">{{ count }}</span>
          </div>
        </div>
      </div>

      <div class="k-card p-5">
        <div class="mb-4 flex items-center justify-between">
          <h2 class="text-sm font-semibold">Webhooks & Providers</h2>
          <RouterLink to="/providers" class="inline-flex items-center gap-1 text-xs text-[var(--k-accent)] hover:underline">
            <Plug class="h-3.5 w-3.5" />
            {{ overview.providerAccountsActive }} active providers
          </RouterLink>
        </div>
        <div v-if="Object.keys(overview.webhooksByStatus).length === 0" class="text-sm text-[var(--k-text-muted)]">
          No webhook events ingested yet.
        </div>
        <div v-else class="space-y-2.5">
          <div
            v-for="(count, status) in overview.webhooksByStatus"
            :key="status"
            class="flex items-center justify-between rounded-lg bg-[var(--k-code-bg)] px-3 py-2"
          >
            <StatusBadge :status="String(status)" />
            <span class="font-mono text-sm font-semibold">{{ count }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>
