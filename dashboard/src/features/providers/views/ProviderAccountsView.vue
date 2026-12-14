<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'
import { Plus, Pencil } from 'lucide-vue-next'
import { useProviderAccounts } from '../composables/useProviderAccounts'
import type { ProviderAccount } from '../services/providerService'
import StatusBadge from '@/shared/components/StatusBadge.vue'
import BaseModal from '@/shared/components/BaseModal.vue'
import { COUNTRY_OPTIONS } from '@/shared/utils/countries'

const { accounts, supportedProviders, isLoading, error, load, create, update } = useProviderAccounts()

const modalOpen = ref(false)
const editing = ref<ProviderAccount | null>(null)
const formError = ref<string | null>(null)
const saving = ref(false)

const form = reactive({
  provider: 'stripe',
  key: '',
  displayName: '',
  country: '',
  secretRef: '',
  active: true,
})

onMounted(() => load())

function openCreate() {
  editing.value = null
  form.provider = supportedProviders.value[0]?.key ?? ''
  form.key = ''
  form.displayName = ''
  form.country = ''
  form.secretRef = ''
  form.active = true
  formError.value = null
  modalOpen.value = true
}

function openEdit(account: ProviderAccount) {
  editing.value = account
  form.provider = account.provider
  form.key = account.key
  form.displayName = account.displayName
  form.country = account.country ?? ''
  form.secretRef = account.secretRef
  form.active = account.active
  formError.value = null
  modalOpen.value = true
}

async function handleSave() {
  saving.value = true
  formError.value = null
  try {
    if (editing.value) {
      await update(editing.value.id, {
        displayName: form.displayName,
        country: form.country || null,
        secretRef: form.secretRef,
        active: form.active,
      })
    } else {
      await create({
        provider: form.provider,
        key: form.key,
        displayName: form.displayName,
        country: form.country || null,
        secretRef: form.secretRef,
      })
    }
    modalOpen.value = false
  } catch (err: unknown) {
    formError.value = err instanceof Error ? err.message : 'Failed to save provider account'
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <div class="space-y-6">
    <div class="flex flex-wrap items-center justify-between gap-4">
      <div>
        <h1 class="text-2xl font-bold tracking-tight">Provider Accounts</h1>
        <p class="mt-1 text-sm text-[var(--k-text-secondary)]">
          Payment gateway accounts linked to environment secret references.
        </p>
      </div>
      <button type="button" class="k-btn-primary inline-flex items-center gap-2" @click="openCreate">
        <Plus class="h-4 w-4" />
        New Provider Account
      </button>
    </div>

    <p v-if="error" class="rounded-xl border border-rose-500/30 bg-rose-500/10 p-4 text-sm text-rose-400">
      {{ error }}
    </p>

    <div class="k-card overflow-hidden">
      <div class="overflow-x-auto">
        <table class="w-full text-left text-sm">
          <thead class="border-b border-[var(--k-border)] bg-[var(--k-surface-elevated)] text-xs uppercase tracking-wider text-[var(--k-text-muted)]">
            <tr>
              <th class="px-4 py-3">Provider</th>
              <th class="px-4 py-3">Key</th>
              <th class="px-4 py-3">Display Name</th>
              <th class="px-4 py-3">Secret Ref</th>
              <th class="px-4 py-3">Country</th>
              <th class="px-4 py-3">Status</th>
              <th class="px-4 py-3 text-right">Actions</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-[var(--k-border)]">
            <tr v-if="isLoading">
              <td colspan="7" class="px-4 py-8 text-center text-[var(--k-text-muted)]">Loading provider accounts…</td>
            </tr>
            <tr v-else-if="accounts.length === 0">
              <td colspan="7" class="px-4 py-8 text-center text-[var(--k-text-muted)]">
                No provider accounts configured yet.
              </td>
            </tr>
            <tr
              v-for="account in accounts"
              :key="account.id"
              class="hover:bg-[var(--k-surface-hover)]"
            >
              <td class="px-4 py-3 font-medium capitalize">{{ account.provider }}</td>
              <td class="px-4 py-3 font-mono text-xs">{{ account.key }}</td>
              <td class="px-4 py-3">{{ account.displayName }}</td>
              <td class="px-4 py-3 font-mono text-xs text-[var(--k-accent)]">{{ account.secretRef }}</td>
              <td class="px-4 py-3 font-mono text-xs">{{ account.country || '—' }}</td>
              <td class="px-4 py-3">
                <StatusBadge :status="String(account.active)" />
              </td>
              <td class="px-4 py-3 text-right">
                <button
                  type="button"
                  class="inline-flex items-center gap-1 rounded-lg px-2.5 py-1 text-xs font-medium text-[var(--k-text-secondary)] hover:bg-[var(--k-surface-elevated)] hover:text-[var(--k-text)] cursor-pointer"
                  @click="openEdit(account)"
                >
                  <Pencil class="h-3.5 w-3.5" />
                  Edit
                </button>
              </td>
            </tr>
          </tbody>
        </table>
      </div>
    </div>

    <BaseModal
      :open="modalOpen"
      :title="editing ? `Edit ${editing.provider}/${editing.key}` : 'New Provider Account'"
      @close="modalOpen = false"
    >
      <form class="space-y-4" @submit.prevent="handleSave">
        <div v-if="!editing" class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Provider</label>
            <select v-model="form.provider" required class="k-input w-full capitalize">
              <option v-for="p in supportedProviders" :key="p.key" :value="p.key">
                {{ p.key }}
              </option>
            </select>
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Account Key</label>
            <input v-model="form.key" required placeholder="main" class="k-input w-full font-mono" />
          </div>
        </div>

        <div>
          <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Display Name</label>
          <input v-model="form.displayName" required placeholder="Stripe Main (US)" class="k-input w-full" />
        </div>

        <div class="grid grid-cols-2 gap-3">
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Secret Ref</label>
            <input v-model="form.secretRef" required placeholder="STRIPE_MAIN" class="k-input w-full font-mono" />
          </div>
          <div>
            <label class="mb-1 block text-xs font-medium text-[var(--k-text-secondary)]">Country (ISO-2)</label>
            <select v-model="form.country" class="k-input w-full">
              <option value="">— Optional —</option>
              <option v-for="c in COUNTRY_OPTIONS" :key="c.code" :value="c.code">
                {{ c.code }} — {{ c.name }}
              </option>
            </select>
          </div>
        </div>

        <label v-if="editing" class="flex items-center gap-2 text-sm">
          <input v-model="form.active" type="checkbox" class="h-4 w-4 rounded accent-[var(--k-primary)]" />
          Account active
        </label>

        <p v-if="formError" class="rounded-lg border border-rose-500/30 bg-rose-500/10 px-3 py-2 text-xs text-rose-400">
          {{ formError }}
        </p>

        <div class="flex justify-end gap-2 pt-2">
          <button type="button" class="k-btn-secondary" @click="modalOpen = false">Cancel</button>
          <button type="submit" class="k-btn-primary" :disabled="saving">
            {{ saving ? 'Saving…' : 'Save' }}
          </button>
        </div>
      </form>
    </BaseModal>
  </div>
</template>
