<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { RouterLink } from 'vue-router'
import { Plus, ArrowRight } from 'lucide-vue-next'
import { useProducts } from '../composables/useProducts'
import { formatDateTime } from '@/shared/utils/formatters'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import BaseModal from '@/shared/components/BaseModal.vue'

const { products, isLoading, error, load, create, toggleActive } = useProducts()

const modalOpen = ref(false)
const saving = ref(false)
const formError = ref<string | null>(null)
const form = reactive({ key: '', name: '' })

onMounted(() => load())

function openCreate() {
  form.key = ''
  form.name = ''
  formError.value = null
  modalOpen.value = true
}

async function handleCreate() {
  saving.value = true
  formError.value = null
  try {
    await create(form.key, form.name)
    modalOpen.value = false
  } catch (err: unknown) {
    formError.value = err instanceof Error ? err.message : 'Failed to create product'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Products & Plans</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Manage integrated applications, their API keys, plans, entitlements, and prices.
        </p>
      </div>
      <button type="button" class="k-btn-primary inline-flex items-center gap-2" @click="openCreate">
        <Plus class="h-4 w-4" />
        New Product
      </button>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div v-if="isLoading" class="k-card p-8 text-center text-sm text-[var(--k-text-muted)]">
      Loading products…
    </div>
    <div v-else-if="products.length === 0" class="k-card p-8 text-center text-sm text-[var(--k-text-muted)]">
      No products created yet. Create your first product to issue API keys and plans.
    </div>
    <div v-else class="grid gap-4 md:grid-cols-2 lg:grid-cols-3">
      <div
        v-for="product in products"
        :key="product.id"
        class="k-card flex flex-col justify-between p-5 transition hover:border-[var(--k-primary)]"
      >
        <div>
          <div class="flex items-start justify-between gap-2">
            <div>
              <h2 class="text-base font-semibold">{{ product.name }}</h2>
              <p class="mt-0.5 font-mono text-xs text-[var(--k-accent)]">{{ product.key }}</p>
            </div>
            <StatusBadge :status="String(product.active)" />
          </div>
          <p class="mt-3 text-xs text-[var(--k-text-muted)]">
            Created {{ formatDateTime(product.createdAt) }}
          </p>
        </div>

        <div class="mt-5 flex items-center justify-between border-t border-[var(--k-border)] pt-3">
          <button
            type="button"
            class="text-xs font-medium text-[var(--k-text-secondary)] hover:text-[var(--k-text)] cursor-pointer"
            @click="toggleActive(product)"
          >
            {{ product.active ? 'Deactivate' : 'Activate' }}
          </button>
          <RouterLink
            :to="{ name: 'product-detail', params: { productKey: product.key } }"
            class="inline-flex items-center gap-1 text-xs font-semibold text-[var(--k-accent)] hover:underline"
          >
            Manage catalog
            <ArrowRight class="h-3.5 w-3.5" />
          </RouterLink>
        </div>
      </div>
    </div>

    <BaseModal :open="modalOpen" title="New Product" @close="modalOpen = false">
      <form class="space-y-4" @submit.prevent="handleCreate">
        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Product Key</label>
          <input
            v-model="form.key"
            required
            pattern="^[a-z0-9][a-z0-9_-]*$"
            placeholder="acme-app"
            class="k-input w-full font-mono"
          />
          <p class="mt-1 text-[11px] text-[var(--k-text-muted)]">
            Lowercase alphanumeric, hyphens or underscores.
          </p>
        </div>
        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Display Name</label>
          <input v-model="form.name" required placeholder="Acme App" class="k-input w-full" />
        </div>
        <p v-if="formError" class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400">
          {{ formError }}
        </p>
        <div class="flex justify-end gap-2 pt-2">
          <button type="button" class="k-btn-secondary" @click="modalOpen = false">Cancel</button>
          <button type="submit" class="k-btn-primary" :disabled="saving">
            {{ saving ? 'Creating…' : 'Create Product' }}
          </button>
        </div>
      </form>
    </BaseModal>
  </div>
</template>
