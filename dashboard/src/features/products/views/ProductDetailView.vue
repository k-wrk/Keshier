<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { RouterLink, useRoute } from 'vue-router'
import { ArrowLeft, KeyRound, Pencil, Plus, Trash2, Tag, AlertTriangle } from 'lucide-vue-next'
import {
  createApiClient,
  createPlan,
  createPlanPrice,
  deletePlanPrice,
  fetchApiClients,
  fetchPlanPrices,
  fetchPlans,
  revokeApiClient,
  updatePlan,
  updatePlanPrice,
  type AdminPlan,
  type AdminPlanPrice,
  type ApiClientSummary,
  type CreatedApiClient,
  type PlanFeatures,
} from '../services/productService'
import { fetchProviderAccounts, type ProviderAccount } from '@/features/providers/services/providerService'
import { formatAmount, formatDateTime, formatInterval } from '@/shared/utils/formatters'
import { CURRENCY_OPTIONS } from '@/shared/utils/currencies'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import CopyButton from '@/shared/components/CopyButton.vue'
import BaseModal from '@/shared/components/BaseModal.vue'

const route = useRoute()
const productKey = computed(() => String(route.params.productKey))

const activeTab = ref<'plans' | 'clients'>('plans')
const isLoading = ref(false)
const error = ref<string | null>(null)

const plans = ref<AdminPlan[]>([])
const pricesByPlan = ref<Record<string, AdminPlanPrice[]>>({})
const apiClients = ref<ApiClientSummary[]>([])
const providerAccounts = ref<ProviderAccount[]>([])

// Create API Client state
const clientModalOpen = ref(false)
const newClientName = ref('')
const revealedClient = ref<CreatedApiClient | null>(null)

// Create/Edit Plan state
const planModalOpen = ref(false)
const editingPlan = ref<AdminPlan | null>(null)
const planFormError = ref<string | null>(null)
const planForm = reactive({
  key: '',
  name: '',
  segment: 'B2C' as 'B2C' | 'B2B',
  billingModel: 'flat' as 'flat' | 'per_seat',
  groupKey: '',
  pastDueGraceDays: 0,
  active: true,
  featuresJson: '{\n  "flags": {},\n  "limits": {}\n}',
})

// Create/Edit Price state
const priceModalOpen = ref(false)
const editingPrice = ref<AdminPlanPrice | null>(null)
const priceTargetPlanKey = ref('')
const priceFormError = ref<string | null>(null)
const priceForm = reactive({
  providerAccountKey: '',
  providerPriceId: '',
  currency: 'USD',
  interval: 'month',
  intervalCount: 1,
  amountMinor: 1990,
  active: true,
})

const availableCurrencyOptions = computed(() => {
  const current = priceForm.currency.trim().toUpperCase()
  if (!current || CURRENCY_OPTIONS.some((c) => c.code === current)) {
    return CURRENCY_OPTIONS
  }
  return [{ code: current, country: current, label: current }, ...CURRENCY_OPTIONS]
})

// Delete Price confirmation state
const deletingPrice = ref<{ planKey: string; price: AdminPlanPrice } | null>(null)
const deletePriceError = ref<string | null>(null)
const isDeletingPrice = ref(false)

async function loadAll() {
  isLoading.value = true
  error.value = null
  try {
    const [planList, clientList, providers] = await Promise.all([
      fetchPlans(productKey.value, true),
      fetchApiClients(productKey.value),
      fetchProviderAccounts(),
    ])
    plans.value = planList
    apiClients.value = clientList
    providerAccounts.value = providers.filter((p) => p.active)

    const entries = await Promise.all(
      planList.map(async (p) => [p.key, await fetchPlanPrices(productKey.value, p.key)] as const),
    )
    pricesByPlan.value = Object.fromEntries(entries)
  } catch (err: unknown) {
    error.value = err instanceof Error ? err.message : 'Failed to load product catalog'
  } finally {
    isLoading.value = false
  }
}

onMounted(() => loadAll())

async function handleCreateClient() {
  if (!newClientName.value.trim()) return
  const created = await createApiClient(productKey.value, newClientName.value.trim())
  apiClients.value = [created, ...apiClients.value]
  newClientName.value = ''
  clientModalOpen.value = false
  revealedClient.value = created
}

async function handleRevokeClient(client: ApiClientSummary) {
  await revokeApiClient(productKey.value, client.id)
  apiClients.value = apiClients.value.map((c) => (c.id === client.id ? { ...c, active: false } : c))
}

function openCreatePlan() {
  editingPlan.value = null
  planForm.key = ''
  planForm.name = ''
  planForm.segment = 'B2C'
  planForm.billingModel = 'flat'
  planForm.groupKey = ''
  planForm.pastDueGraceDays = 0
  planForm.active = true
  planForm.featuresJson = JSON.stringify({ flags: {}, limits: {} }, null, 2)
  planFormError.value = null
  planModalOpen.value = true
}

function openEditPlan(plan: AdminPlan) {
  editingPlan.value = plan
  planForm.key = plan.key
  planForm.name = plan.name
  planForm.segment = plan.segment
  planForm.billingModel = plan.billingModel
  planForm.groupKey = plan.groupKey ?? ''
  planForm.pastDueGraceDays = plan.pastDueGraceDays
  planForm.active = plan.active
  planForm.featuresJson = JSON.stringify(plan.features, null, 2)
  planFormError.value = null
  planModalOpen.value = true
}

async function handleSavePlan() {
  planFormError.value = null
  let parsedFeatures: PlanFeatures
  try {
    parsedFeatures = JSON.parse(planForm.featuresJson) as PlanFeatures
  } catch {
    planFormError.value = 'Features must be valid JSON (e.g. {"flags": {}, "limits": {}})'
    return
  }

  try {
    if (editingPlan.value) {
      await updatePlan(productKey.value, editingPlan.value.key, {
        name: planForm.name,
        features: parsedFeatures,
        pastDueGraceDays: planForm.pastDueGraceDays,
        active: planForm.active,
      })
    } else {
      await createPlan(productKey.value, {
        key: planForm.key,
        name: planForm.name,
        segment: planForm.segment,
        billingModel: planForm.billingModel,
        groupKey: planForm.groupKey || null,
        features: parsedFeatures,
        pastDueGraceDays: planForm.pastDueGraceDays,
      })
    }
    planModalOpen.value = false
    await loadAll()
  } catch (err: unknown) {
    planFormError.value = err instanceof Error ? err.message : 'Failed to save plan'
  }
}

function openAddPrice(planKey: string) {
  editingPrice.value = null
  priceTargetPlanKey.value = planKey
  const firstProvider = providerAccounts.value[0]
  priceForm.providerAccountKey = firstProvider ? `${firstProvider.provider}:${firstProvider.key}` : ''
  priceForm.providerPriceId = ''
  priceForm.currency = 'USD'
  priceForm.interval = 'month'
  priceForm.intervalCount = 1
  priceForm.amountMinor = 1990
  priceForm.active = true
  priceFormError.value = null
  priceModalOpen.value = true
}

function openEditPrice(planKey: string, price: AdminPlanPrice) {
  editingPrice.value = price
  priceTargetPlanKey.value = planKey
  priceForm.providerAccountKey = ''
  priceForm.providerPriceId = price.providerPriceId
  priceForm.currency = price.currency.toUpperCase()
  priceForm.interval = price.interval
  priceForm.intervalCount = price.intervalCount
  priceForm.amountMinor = price.amountMinor
  priceForm.active = price.active
  priceFormError.value = null
  priceModalOpen.value = true
}

async function handleSavePrice() {
  priceFormError.value = null
  try {
    if (editingPrice.value) {
      await updatePlanPrice(productKey.value, priceTargetPlanKey.value, editingPrice.value.id, {
        providerPriceId: priceForm.providerPriceId.trim(),
        currency: priceForm.currency.toUpperCase(),
        interval: priceForm.interval,
        intervalCount: priceForm.intervalCount,
        amountMinor: priceForm.amountMinor,
        active: priceForm.active,
      })
    } else {
      const [provider, providerAccountKey] = priceForm.providerAccountKey.split(':')
      if (!provider || !providerAccountKey) {
        priceFormError.value = 'Select an active provider account first.'
        return
      }
      await createPlanPrice(productKey.value, priceTargetPlanKey.value, {
        provider,
        providerAccountKey,
        providerPriceId: priceForm.providerPriceId.trim(),
        currency: priceForm.currency.toUpperCase(),
        interval: priceForm.interval,
        intervalCount: priceForm.intervalCount,
        amountMinor: priceForm.amountMinor,
      })
    }
    priceModalOpen.value = false
    pricesByPlan.value[priceTargetPlanKey.value] = await fetchPlanPrices(
      productKey.value,
      priceTargetPlanKey.value,
    )
  } catch (err: unknown) {
    priceFormError.value = err instanceof Error ? err.message : 'Failed to save price'
  }
}

function openDeletePrice(planKey: string, price: AdminPlanPrice) {
  deletingPrice.value = { planKey, price }
  deletePriceError.value = null
}

async function handleConfirmDeletePrice() {
  if (!deletingPrice.value) return
  const { planKey, price } = deletingPrice.value
  isDeletingPrice.value = true
  deletePriceError.value = null
  try {
    await deletePlanPrice(productKey.value, planKey, price.id)
    deletingPrice.value = null
    pricesByPlan.value[planKey] = await fetchPlanPrices(productKey.value, planKey)
  } catch (err: unknown) {
    deletePriceError.value = err instanceof Error ? err.message : 'Failed to delete price'
  } finally {
    isDeletingPrice.value = false
  }
}

async function handleTogglePrice(planKey: string, price: AdminPlanPrice) {
  await updatePlanPrice(productKey.value, planKey, price.id, { active: !price.active })
  pricesByPlan.value[planKey] = await fetchPlanPrices(productKey.value, planKey)
}
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <RouterLink
          to="/products"
          class="inline-flex items-center gap-1.5 text-xs font-medium text-[var(--k-text-muted)] hover:text-[var(--k-text)]"
        >
          <ArrowLeft class="h-3.5 w-3.5" />
          Back to Products
        </RouterLink>
        <h1 class="mt-2 font-mono text-2xl font-bold tracking-tight">{{ productKey }}</h1>
      </div>

      <div class="flex items-center gap-2">
        <button
          v-if="activeTab === 'plans'"
          type="button"
          class="k-btn-primary inline-flex items-center gap-2"
          @click="openCreatePlan"
        >
          <Plus class="h-4 w-4" />
          New Plan
        </button>
        <button
          v-else
          type="button"
          class="k-btn-primary inline-flex items-center gap-2"
          @click="clientModalOpen = true"
        >
          <KeyRound class="h-4 w-4" />
          Issue API Key
        </button>
      </div>
    </div>

    <!-- Tabs -->
    <div class="flex gap-1 border-b border-[var(--k-border)]">
      <button
        type="button"
        class="border-b-2 px-4 py-2.5 text-sm font-medium transition-colors cursor-pointer"
        :class="
          activeTab === 'plans'
            ? 'border-[var(--k-primary)] text-[var(--k-text)]'
            : 'border-transparent text-[var(--k-text-muted)] hover:text-[var(--k-text)]'
        "
        @click="activeTab = 'plans'"
      >
        Plans & Prices ({{ plans.length }})
      </button>
      <button
        type="button"
        class="border-b-2 px-4 py-2.5 text-sm font-medium transition-colors cursor-pointer"
        :class="
          activeTab === 'clients'
            ? 'border-[var(--k-primary)] text-[var(--k-text)]'
            : 'border-transparent text-[var(--k-text-muted)] hover:text-[var(--k-text)]'
        "
        @click="activeTab = 'clients'"
      >
        API Clients ({{ apiClients.length }})
      </button>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div v-if="isLoading" class="k-card p-8 text-center text-sm text-[var(--k-text-muted)]">
      Loading product details…
    </div>

    <!-- Plans & Prices Tab -->
    <div v-else-if="activeTab === 'plans'" class="space-y-4">
      <div v-if="plans.length === 0" class="k-card p-8 text-center text-sm text-[var(--k-text-muted)]">
        No plans yet for <code class="font-mono">{{ productKey }}</code>.
      </div>

      <div v-for="plan in plans" :key="plan.id" class="k-card p-5 space-y-4">
        <div class="flex flex-wrap items-start justify-between gap-3">
          <div>
            <div class="flex items-center gap-2.5">
              <h2 class="text-base font-semibold">{{ plan.name }}</h2>
              <span class="rounded bg-[var(--k-code-bg)] px-2 py-0.5 font-mono text-xs text-[var(--k-accent)]">
                {{ plan.key }}
              </span>
              <StatusBadge :status="String(plan.active)" />
            </div>
            <p class="mt-1 text-xs text-[var(--k-text-secondary)]">
              {{ plan.segment }} · {{ plan.billingModel }} · grace {{ plan.pastDueGraceDays }}d
              <span v-if="plan.groupKey"> · group <code class="font-mono">{{ plan.groupKey }}</code></span>
            </p>
          </div>
          <div class="flex items-center gap-2">
            <button type="button" class="k-btn-secondary text-xs" @click="openEditPlan(plan)">
              Edit Plan
            </button>
            <button
              type="button"
              class="k-btn-secondary inline-flex items-center gap-1 text-xs"
              @click="openAddPrice(plan.key)"
            >
              <Tag class="h-3.5 w-3.5" />
              Add Price
            </button>
          </div>
        </div>

        <!-- Prices table -->
        <div class="overflow-x-auto rounded-lg border border-[var(--k-border)]">
          <table class="w-full text-left text-xs">
            <thead class="bg-[var(--k-surface-elevated)] uppercase tracking-wider text-[var(--k-text-muted)]">
              <tr>
                <th class="px-3 py-2">Provider</th>
                <th class="px-3 py-2">Provider Price ID</th>
                <th class="px-3 py-2">Amount</th>
                <th class="px-3 py-2">Status</th>
                <th class="px-3 py-2 text-right">Action</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-[var(--k-border)]">
              <tr v-if="(pricesByPlan[plan.key] ?? []).length === 0">
                <td colspan="5" class="px-3 py-4 text-center text-[var(--k-text-muted)]">
                  No prices configured for this plan.
                </td>
              </tr>
              <tr v-for="price in pricesByPlan[plan.key] ?? []" :key="price.id">
                <td class="px-3 py-2 capitalize">{{ price.provider }}</td>
                <td class="px-3 py-2 font-mono">
                  {{ price.providerPriceId }}
                  <CopyButton :value="price.providerPriceId" />
                </td>
                <td class="px-3 py-2 font-mono font-semibold">
                  {{ formatAmount(price.amountMinor, price.currency) }}
                  <span class="font-normal text-[var(--k-text-muted)]">
                    {{ formatInterval(price.interval, price.intervalCount) }}
                  </span>
                </td>
                <td class="px-3 py-2">
                  <StatusBadge :status="String(price.active)" />
                </td>
                <td class="px-3 py-2 text-right">
                  <div class="inline-flex items-center justify-end gap-3">
                    <button
                      type="button"
                      class="inline-flex items-center gap-1 text-xs font-medium text-[var(--k-text-secondary)] hover:text-[var(--k-text)] cursor-pointer"
                      @click="openEditPrice(plan.key, price)"
                    >
                      <Pencil class="h-3.5 w-3.5" />
                      Edit
                    </button>
                    <button
                      type="button"
                      class="text-xs font-medium text-[var(--k-accent)] hover:underline cursor-pointer"
                      @click="handleTogglePrice(plan.key, price)"
                    >
                      {{ price.active ? 'Deactivate' : 'Activate' }}
                    </button>
                    <button
                      type="button"
                      class="inline-flex items-center gap-1 text-xs font-medium text-rose-400 hover:underline cursor-pointer"
                      @click="openDeletePrice(plan.key, price)"
                    >
                      <Trash2 class="h-3.5 w-3.5" />
                      Delete
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </div>
    </div>

    <!-- API Clients Tab -->
    <div v-else class="k-card overflow-hidden">
      <table class="w-full text-left text-sm">
        <thead class="border-b border-[var(--k-border)] bg-[var(--k-surface-elevated)] text-xs uppercase tracking-wider text-[var(--k-text-muted)]">
          <tr>
            <th class="px-4 py-3">Name</th>
            <th class="px-4 py-3">Key Prefix</th>
            <th class="px-4 py-3">Status</th>
            <th class="px-4 py-3">Created</th>
            <th class="px-4 py-3 text-right">Action</th>
          </tr>
        </thead>
        <tbody class="divide-y divide-[var(--k-border)]">
          <tr v-if="apiClients.length === 0">
            <td colspan="5" class="px-4 py-8 text-center text-[var(--k-text-muted)]">
              No API clients issued for this product yet.
            </td>
          </tr>
          <tr v-for="client in apiClients" :key="client.id" class="hover:bg-[var(--k-surface-hover)]">
            <td class="px-4 py-3 font-medium">{{ client.name }}</td>
            <td class="px-4 py-3 font-mono text-xs text-[var(--k-accent)]">{{ client.keyPrefix }}…</td>
            <td class="px-4 py-3">
              <StatusBadge :status="client.active ? 'active' : 'revoked'" />
            </td>
            <td class="px-4 py-3 text-xs text-[var(--k-text-secondary)]">
              {{ formatDateTime(client.createdAt) }}
            </td>
            <td class="px-4 py-3 text-right">
              <button
                v-if="client.active"
                type="button"
                class="inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-xs font-medium text-rose-400 hover:bg-rose-500/10 cursor-pointer"
                @click="handleRevokeClient(client)"
              >
                <Trash2 class="h-3.5 w-3.5" />
                Revoke
              </button>
            </td>
          </tr>
        </tbody>
      </table>
    </div>

    <!-- Create API Client Modal -->
    <BaseModal :open="clientModalOpen" title="Issue API Key" @close="clientModalOpen = false">
      <form class="space-y-4" @submit.prevent="handleCreateClient">
        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Client Name</label>
          <input v-model="newClientName" required placeholder="Backend Production" class="k-input w-full" />
        </div>
        <div class="flex justify-end gap-2">
          <button type="button" class="k-btn-secondary" @click="clientModalOpen = false">Cancel</button>
          <button type="submit" class="k-btn-primary">Generate Key</button>
        </div>
      </form>
    </BaseModal>

    <!-- One-time API Key Reveal Modal -->
    <BaseModal :open="revealedClient !== null" title="Save Your New API Key" @close="revealedClient = null">
      <div v-if="revealedClient" class="space-y-4">
        <div class="flex items-start gap-2.5 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-xs text-amber-300">
          <AlertTriangle class="mt-0.5 h-4 w-4 shrink-0" />
          <p>
            This API key will only be displayed <strong>once</strong>. Copy and store it securely before closing.
          </p>
        </div>
        <div class="flex items-center justify-between gap-2 rounded-lg border border-[var(--k-border)] bg-[var(--k-code-bg)] p-3">
          <code class="break-all font-mono text-xs text-[var(--k-accent)]">{{ revealedClient.apiKey }}</code>
          <CopyButton :value="revealedClient.apiKey" label="Copy" />
        </div>
        <div class="flex justify-end">
          <button type="button" class="k-btn-primary" @click="revealedClient = null">I have saved this key</button>
        </div>
      </div>
    </BaseModal>

    <!-- Create/Edit Plan Modal -->
    <BaseModal
      :open="planModalOpen"
      :title="editingPlan ? `Edit Plan: ${editingPlan.key}` : 'New Plan'"
      max-width-class="max-w-xl"
      @close="planModalOpen = false"
    >
      <form class="space-y-4" @submit.prevent="handleSavePlan">
        <div class="grid grid-cols-2 gap-3">
          <div v-if="!editingPlan">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Plan Key</label>
            <input v-model="planForm.key" required placeholder="pro" class="k-input w-full font-mono" />
          </div>
          <div :class="editingPlan ? 'col-span-2' : ''">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Plan Name</label>
            <input v-model="planForm.name" required placeholder="Pro Plan" class="k-input w-full" />
          </div>
        </div>

        <div v-if="!editingPlan" class="grid grid-cols-3 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Segment</label>
            <select v-model="planForm.segment" class="k-input w-full">
              <option value="B2C">B2C</option>
              <option value="B2B">B2B</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Billing Model</label>
            <select v-model="planForm.billingModel" class="k-input w-full">
              <option value="flat">flat</option>
              <option value="per_seat">per_seat</option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Group Key</label>
            <input v-model="planForm.groupKey" placeholder="optional" class="k-input w-full font-mono" />
          </div>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Past Due Grace Days</label>
            <input v-model.number="planForm.pastDueGraceDays" type="number" min="0" class="k-input w-full font-mono" />
          </div>
          <div v-if="editingPlan" class="flex items-end pb-2">
            <label class="flex items-center gap-2 text-sm">
              <input v-model="planForm.active" type="checkbox" class="h-4 w-4 rounded accent-[var(--k-primary)]" />
              Plan active
            </label>
          </div>
        </div>

        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">
            Entitlements / Features (JSON)
          </label>
          <textarea
            v-model="planForm.featuresJson"
            rows="6"
            class="k-input w-full font-mono text-xs"
          />
        </div>

        <p v-if="planFormError" class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400">
          {{ planFormError }}
        </p>

        <div class="flex justify-end gap-2">
          <button type="button" class="k-btn-secondary" @click="planModalOpen = false">Cancel</button>
          <button type="submit" class="k-btn-primary">Save Plan</button>
        </div>
      </form>
    </BaseModal>

    <!-- Add/Edit Price Modal -->
    <BaseModal
      :open="priceModalOpen"
      :title="editingPrice ? `Edit Price (${priceTargetPlanKey})` : `Add Price to ${priceTargetPlanKey}`"
      @close="priceModalOpen = false"
    >
      <form class="space-y-4" @submit.prevent="handleSavePrice">
        <div v-if="!editingPrice">
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Provider Account</label>
          <select v-model="priceForm.providerAccountKey" required class="k-input w-full">
            <option
              v-for="pa in providerAccounts"
              :key="pa.id"
              :value="`${pa.provider}:${pa.key}`"
            >
              {{ pa.displayName }} ({{ pa.provider }}/{{ pa.key }})
            </option>
          </select>
        </div>

        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Provider Price ID</label>
          <input v-model="priceForm.providerPriceId" required placeholder="price_123..." class="k-input w-full font-mono" />
        </div>

        <div class="grid grid-cols-12 gap-3">
          <div class="col-span-6">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Currency</label>
            <select v-model="priceForm.currency" required class="k-input w-full">
              <option v-for="c in availableCurrencyOptions" :key="c.code" :value="c.code">
                {{ c.label }}
              </option>
            </select>
          </div>
          <div class="col-span-3">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Interval</label>
            <select v-model="priceForm.interval" class="k-input w-full">
              <option value="day">day</option>
              <option value="week">week</option>
              <option value="month">month</option>
              <option value="year">year</option>
            </select>
          </div>
          <div class="col-span-3">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Count</label>
            <input v-model.number="priceForm.intervalCount" type="number" min="1" class="k-input w-full font-mono" />
          </div>
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div :class="editingPrice ? '' : 'col-span-2'">
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">
              Amount (minor units, e.g. 1990 = 19.90)
            </label>
            <input v-model.number="priceForm.amountMinor" type="number" min="0" required class="k-input w-full font-mono" />
          </div>
          <div v-if="editingPrice" class="flex items-end pb-2">
            <label class="flex items-center gap-2 text-sm">
              <input v-model="priceForm.active" type="checkbox" class="h-4 w-4 rounded accent-[var(--k-primary)]" />
              Price active
            </label>
          </div>
        </div>

        <p v-if="priceFormError" class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400">
          {{ priceFormError }}
        </p>

        <div class="flex justify-end gap-2">
          <button type="button" class="k-btn-secondary" @click="priceModalOpen = false">Cancel</button>
          <button type="submit" class="k-btn-primary">{{ editingPrice ? 'Save Price' : 'Add Price' }}</button>
        </div>
      </form>
    </BaseModal>

    <!-- Delete Price Confirmation Modal -->
    <BaseModal :open="deletingPrice !== null" title="Delete Price" @close="deletingPrice = null">
      <div v-if="deletingPrice" class="space-y-4">
        <p class="text-sm text-[var(--k-text-secondary)]">
          Are you sure you want to permanently delete price
          <code class="font-mono text-[var(--k-accent)]">{{ deletingPrice.price.providerPriceId }}</code>
          ({{ formatAmount(deletingPrice.price.amountMinor, deletingPrice.price.currency) }}
          {{ formatInterval(deletingPrice.price.interval, deletingPrice.price.intervalCount) }})?
        </p>
        <p class="text-xs text-[var(--k-text-muted)]">
          Prices already linked to existing subscriptions cannot be deleted and must be deactivated instead.
        </p>

        <p v-if="deletePriceError" class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400">
          {{ deletePriceError }}
        </p>

        <div class="flex justify-end gap-2">
          <button type="button" class="k-btn-secondary" :disabled="isDeletingPrice" @click="deletingPrice = null">
            Cancel
          </button>
          <button
            type="button"
            class="rounded-lg bg-rose-600 px-4 py-2 text-sm font-medium text-white hover:bg-rose-500 disabled:opacity-50 cursor-pointer"
            :disabled="isDeletingPrice"
            @click="handleConfirmDeletePrice"
          >
            {{ isDeletingPrice ? 'Deleting…' : 'Delete Price' }}
          </button>
        </div>
      </div>
    </BaseModal>
  </div>
</template>
