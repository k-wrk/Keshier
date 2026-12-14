<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { Eye, RotateCcw, RefreshCw } from 'lucide-vue-next'
import {
  fetchWebhookDetail,
  fetchWebhooks,
  retryWebhook,
  type AdminWebhookDetail,
  type AdminWebhookSummary,
} from '../services/webhookService'
import { formatDateTime } from '@/shared/utils/formatters'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import BaseModal from '@/shared/components/BaseModal.vue'
import CopyButton from '@/shared/components/CopyButton.vue'

const webhooks = ref<AdminWebhookSummary[]>([])
const total = ref(0)
const offset = ref(0)
const limit = 25
const selectedStatus = ref('')
const isLoading = ref(false)
const error = ref<string | null>(null)

const detailModalOpen = ref(false)
const detail = ref<AdminWebhookDetail | null>(null)
const retryingId = ref<number | null>(null)

const statuses = ['received', 'processed', 'failed', 'ignored']

const formattedPayload = computed(() => {
  if (!detail.value?.payloadJson) return 'Payload purged by LGPD retention policy.'
  try {
    return JSON.stringify(JSON.parse(detail.value.payloadJson), null, 2)
  } catch {
    return detail.value.payloadJson
  }
})

async function load(resetOffset = false) {
  if (resetOffset) offset.value = 0
  isLoading.value = true
  error.value = null
  try {
    const res = await fetchWebhooks({
      status: selectedStatus.value || undefined,
      limit,
      offset: offset.value,
    })
    webhooks.value = res.webhooks
    total.value = res.total
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load webhooks'
  } finally {
    isLoading.value = false
  }
}

async function openDetail(id: number) {
  detail.value = null
  detailModalOpen.value = true
  try {
    detail.value = await fetchWebhookDetail(id)
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load webhook payload'
    detailModalOpen.value = false
  }
}

async function handleRetry(id: number) {
  retryingId.value = id
  try {
    await retryWebhook(id)
    await load()
    if (detail.value?.id === id) {
      detail.value = await fetchWebhookDetail(id)
    }
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to requeue webhook'
  } finally {
    retryingId.value = null
  }
}

onMounted(() => load())
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Webhooks</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Inbound payment provider events, processing errors, and manual requeue.
        </p>
      </div>
      <div class="flex items-center gap-2">
        <select v-model="selectedStatus" class="k-input" @change="load(true)">
          <option value="">All statuses</option>
          <option v-for="st in statuses" :key="st" :value="st">{{ st }}</option>
        </select>
        <button type="button" class="k-btn-secondary inline-flex items-center gap-1.5" @click="load()">
          <RefreshCw class="h-4 w-4" :class="{ 'animate-spin': isLoading }" />
          Refresh
        </button>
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
              <th class="px-4 py-3">Event</th>
              <th class="px-4 py-3">Provider</th>
              <th class="px-4 py-3">Status</th>
              <th class="px-4 py-3">Attempts</th>
              <th class="px-4 py-3">Received</th>
              <th class="px-4 py-3 text-right">Actions</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[var(--k-border)]">
            <tr v-if="isLoading">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">Loading webhooks…</td>
            </tr>
            <tr v-else-if="webhooks.length === 0">
              <td colspan="6" class="px-4 py-8 text-center text-[var(--k-text-muted)]">No webhook events found.</td>
            </tr>
            <tr v-for="wh in webhooks" :key="wh.id" class="hover:bg-[var(--k-surface-hover)]">
              <td class="px-4 py-3">
                <p class="font-mono text-xs font-semibold">{{ wh.eventType }}</p>
                <p class="font-mono text-[11px] text-[var(--k-text-muted)]">{{ wh.eventId }}</p>
                <p v-if="wh.lastError" class="mt-1 max-w-md truncate text-xs text-rose-400">
                  {{ wh.lastError }}
                </p>
              </td>
              <td class="px-4 py-3 text-xs capitalize">
                {{ wh.provider }} / <code class="font-mono">{{ wh.providerAccountKey }}</code>
              </td>
              <td class="px-4 py-3">
                <StatusBadge :status="wh.status" />
              </td>
              <td class="px-4 py-3 font-mono text-xs">{{ wh.attempts }}</td>
              <td class="px-4 py-3 text-xs text-[var(--k-text-secondary)]">
                {{ formatDateTime(wh.receivedAt) }}
              </td>
              <td class="px-4 py-3 text-right">
                <div class="inline-flex items-center gap-1">
                  <button
                    type="button"
                    class="inline-flex items-center gap-1 rounded-lg px-2 py-1 text-xs font-medium text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-elevated)] hover:text-[var(--k-text)] cursor-pointer"
                    @click="openDetail(wh.id)"
                  >
                    <Eye class="h-3.5 w-3.5" />
                    Inspect
                  </button>
                  <button
                    v-if="wh.status === 'failed' || wh.status === 'ignored'"
                    type="button"
                    class="inline-flex items-center gap-1 rounded-lg px-2 py-1 text-xs font-medium text-[var(--k-accent)] hover:bg-[var(--k-surface-elevated)] cursor-pointer"
                    :disabled="retryingId === wh.id"
                    @click="handleRetry(wh.id)"
                  >
                    <RotateCcw class="h-3.5 w-3.5" />
                    Retry
                  </button>
                </div>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <div class="flex items-center justify-between border-t border-[var(--k-border)] px-4 py-3 text-xs text-[var(--k-text-muted)]">
        <span>Showing {{ webhooks.length }} of {{ total }}</span>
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

    <BaseModal
      :open="detailModalOpen"
      :title="detail ? `Webhook #${detail.id} — ${detail.eventType}` : 'Webhook Detail'"
      max-width-class="max-w-2xl"
      @close="detailModalOpen = false"
    >
      <div v-if="!detail" class="py-8 text-center text-sm text-[var(--k-text-muted)]">Loading payload…</div>
      <div v-else class="space-y-4">
        <div class="grid grid-cols-2 gap-3 rounded-lg bg-[var(--k-code-bg)] p-3 text-xs">
          <div>
            <span class="text-[var(--k-text-muted)]">Event ID:</span>
            <span class="ml-1 font-mono">{{ detail.eventId }}</span>
            <CopyButton :value="detail.eventId" />
          </div>
          <div>
            <span class="text-[var(--k-text-muted)]">Status:</span>
            <StatusBadge :status="detail.status" class="ml-1" />
          </div>
          <div>
            <span class="text-[var(--k-text-muted)]">Kind:</span>
            <span class="ml-1 font-mono">{{ detail.kind }}</span>
          </div>
          <div>
            <span class="text-[var(--k-text-muted)]">Resource Ref:</span>
            <span class="ml-1 font-mono">{{ detail.resourceRef || '—' }}</span>
          </div>
        </div>

        <div
          v-if="detail.lastError"
          class="rounded-lg border border-rose-500/30 bg-rose-500/10 p-3 font-mono text-xs text-rose-300"
        >
          {{ detail.lastError }}
        </div>

        <div>
          <div class="mb-1.5 flex items-center justify-between">
            <span class="text-xs font-medium text-[var(--k-text-secondary)]">Payload JSON</span>
            <CopyButton v-if="detail.payloadJson" :value="formattedPayload" label="Copy JSON" />
          </div>
          <pre
            class="max-h-80 overflow-auto rounded-lg border border-[var(--k-border)] bg-[var(--k-code-bg)] p-3 font-mono text-xs text-[var(--k-text)]"
          >{{ formattedPayload }}</pre>
        </div>

        <div v-if="detail.status === 'failed' || detail.status === 'ignored'" class="flex justify-end">
          <button
            type="button"
            class="k-btn-primary inline-flex items-center gap-1.5"
            :disabled="retryingId === detail.id"
            @click="handleRetry(detail.id)"
          >
            <RotateCcw class="h-4 w-4" />
            Requeue Event
          </button>
        </div>
      </div>
    </BaseModal>
  </div>
</template>
