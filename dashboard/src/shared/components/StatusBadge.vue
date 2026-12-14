<script setup lang="ts">
import { computed } from 'vue'

const props = defineProps<{
  status: string
}>()

const badgeClasses = computed(() => {
  switch (props.status.toLowerCase()) {
    case 'active':
    case 'processed':
    case 'true':
      return 'bg-emerald-500/15 text-emerald-400 border-emerald-500/30 dark:text-emerald-300'
    case 'trialing':
    case 'received':
      return 'bg-indigo-500/15 text-indigo-600 border-indigo-500/30 dark:text-[#a1b1ff]'
    case 'past_due':
    case 'incomplete':
      return 'bg-amber-500/15 text-amber-600 border-amber-500/30 dark:text-amber-300'
    case 'failed':
    case 'canceled':
    case 'expired':
    case 'revoked':
    case 'false':
      return 'bg-rose-500/15 text-rose-600 border-rose-500/30 dark:text-rose-300'
    default:
      return 'bg-slate-500/15 text-slate-600 border-slate-500/30 dark:text-slate-300'
  }
})

const label = computed(() => {
  if (props.status === 'true') return 'active'
  if (props.status === 'false') return 'inactive'
  return props.status.replace(/_/g, ' ')
})
</script>

<template>
  <span
    class="inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium capitalize"
    :class="badgeClasses"
  >
    {{ label }}
  </span>
</template>
