<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { X } from 'lucide-vue-next'

const props = defineProps<{
  open: boolean
  title: string
  maxWidthClass?: string
}>()

const emit = defineEmits<{
  (e: 'close'): void
}>()

const dialogRef = ref<HTMLDialogElement | null>(null)

function syncDialog(isOpen: boolean) {
  const el = dialogRef.value
  if (!el) return
  if (isOpen && !el.open) {
    el.showModal()
  } else if (!isOpen && el.open) {
    el.close()
  }
}

onMounted(() => syncDialog(props.open))
watch(() => props.open, (val) => syncDialog(val))

function onBackdropClick(event: MouseEvent) {
  if (event.target === dialogRef.value) {
    emit('close')
  }
}
</script>

<template>
  <dialog
    ref="dialogRef"
    class="m-auto w-[calc(100%-2rem)] rounded-2xl border border-[var(--k-border)] bg-[var(--k-surface)] p-0 text-[var(--k-text)] shadow-2xl"
    :class="maxWidthClass || 'max-w-lg'"
    @cancel.prevent="emit('close')"
    @click="onBackdropClick"
  >
    <div class="flex items-center justify-between border-b border-[var(--k-border)] px-5 py-4">
      <h3 class="text-base font-semibold tracking-tight">{{ title }}</h3>
      <button
        type="button"
        class="rounded-lg p-1 text-[var(--k-text-muted)] hover:bg-[var(--k-surface-hover)] hover:text-[var(--k-text)] cursor-pointer"
        aria-label="Close modal"
        @click="emit('close')"
      >
        <X class="h-4 w-4" />
      </button>
    </div>
    <div class="max-h-[75vh] overflow-y-auto px-5 py-4">
      <slot />
    </div>
  </dialog>
</template>
