<script setup lang="ts">
import { ref, watch } from 'vue'
import OperationNotice, { type OperationNoticeMessage } from './OperationNotice.vue'
import type { AlertVariant } from '@/components/ui/alert/variants'

const props = withDefaults(defineProps<{ message?: string; variant?: AlertVariant }>(), {
  variant: 'destructive',
})
const notice = ref<OperationNoticeMessage | null>(null)
watch(
  () => [props.message, props.variant],
  () => {
    notice.value = props.message ? { message: props.message, variant: props.variant } : null
  },
  { immediate: true },
)
</script>

<template><OperationNotice v-model="notice" /></template>
