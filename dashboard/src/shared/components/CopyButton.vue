<script setup lang="ts">
import { ref } from 'vue'
import { Check, Copy } from 'lucide-vue-next'

const props = defineProps<{
  value: string
  label?: string
}>()

const copied = ref(false)

async function copy() {
  try {
    await navigator.clipboard.writeText(props.value)
    copied.value = true
    setTimeout(() => {
      copied.value = false
    }, 1500)
  } catch {
    // clipboard unavailable
  }
}
</script>

<template>
  <button
    type="button"
    class="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-xs transition-colors hover:bg-[var(--k-surface-hover)] text-[var(--k-text-muted)] hover:text-[var(--k-text)] cursor-pointer"
    :title="copied ? 'Copied!' : 'Copy to clipboard'"
    @click.stop="copy"
  >
    <Check v-if="copied" class="h-3.5 w-3.5 text-emerald-400" />
    <Copy v-else class="h-3.5 w-3.5" />
    <span v-if="label">{{ copied ? 'Copied' : label }}</span>
  </button>
</template>
