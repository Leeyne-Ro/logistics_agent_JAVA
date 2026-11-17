<script setup lang="ts">
import { t } from '@/i18n'
import { computed, ref, type HTMLAttributes } from 'vue'
import { DialogClose, DialogContent, DialogPortal, useForwardPropsEmits } from 'reka-ui'
import type { DialogContentEmits, DialogContentProps } from 'reka-ui'
import { Button } from '@/components/ui/button'
import { XIcon } from '@/icons/layout'
import { cn } from '@/utils/cn'
import { focusFirstFieldOnOpen } from '@/utils/focusOnOpen'
import DialogOverlay from './DialogOverlay.vue'

const props = withDefaults(
  defineProps<
    DialogContentProps & {
      class?: HTMLAttributes['class']
      showCloseButton?: boolean
      fullScreen?: boolean
      placement?: 'center' | 'right'
    }
  >(),
  {
    showCloseButton: true,
    fullScreen: false,
    placement: 'center',
  },
)
const emits = defineEmits<DialogContentEmits>()

const delegated = computed(() => {
  const {
    class: _class,
    showCloseButton: _show,
    fullScreen: _full,
    placement: _placement,
    ...rest
  } = props
  return rest
})
const forwarded = useForwardPropsEmits(delegated, emits)
const content = ref<{ $el: HTMLElement } | null>(null)

const onOpenAutoFocus = (event: Event) => focusFirstFieldOnOpen(event, content.value?.$el)
</script>

<template>
  <DialogPortal>
    <DialogOverlay />
    <DialogContent
      ref="content"
      data-slot="dialog-content"
      v-bind="forwarded"
      @open-auto-focus="onOpenAutoFocus"
      :class="
        cn(
          fullScreen
            ? `fixed inset-0 z-101 flex flex-col justify-between w-screen h-dvh max-w-none rounded-none border-none bg-white p-6 sm:p-10 text-sm text-gray-700 shadow-none duration-100 outline-none overflow-y-auto data-closed:animate-out data-closed:fade-out-0 data-open:animate-in data-open:fade-in-0 dark:bg-[#1E2635] dark:text-gray-300`
            : placement === 'right'
              ? `fixed end-0 top-0 z-101 flex h-dvh w-full max-w-4xl flex-col gap-4 overflow-y-auto border-s border-gray-200 bg-white p-6 text-sm text-gray-700 shadow-theme-lg outline-none motion-safe:duration-300 motion-safe:data-open:animate-in motion-safe:data-open:slide-in-from-right motion-safe:data-closed:animate-out motion-safe:data-closed:slide-out-to-right motion-safe:rtl:data-open:slide-in-from-left motion-safe:rtl:data-closed:slide-out-to-left dark:border-gray-800 dark:bg-[#1E2635] dark:text-gray-300`
              : `fixed start-1/2 top-1/2 z-101 grid w-full max-w-[calc(100%-2rem)] -translate-x-1/2 -translate-y-1/2 gap-4 rounded-2xl border border-gray-200 bg-white p-6 text-sm text-gray-700 shadow-theme-lg duration-100 outline-none data-closed:animate-out data-closed:fade-out-0 data-closed:zoom-out-95 data-open:animate-in data-open:fade-in-0 data-open:zoom-in-95 sm:max-w-lg rtl:translate-x-1/2 dark:border-gray-800 dark:bg-[#1E2635] dark:text-gray-300`,
          props.class,
        )
      "
    >
      <slot />
      <DialogClose v-if="showCloseButton" data-slot="dialog-close" as-child>
        <Button
          variant="ghost"
          :class="
            cn(
              'rounded-full text-gray-400 hover:text-gray-700 dark:text-gray-400 dark:hover:text-white',
              fullScreen
                ? 'absolute end-4 top-4 size-11 bg-gray-100 hover:bg-gray-200 sm:end-6 sm:top-6 dark:bg-gray-800 dark:hover:bg-gray-700'
                : 'absolute end-3 top-3',
            )
          "
          :size="fullScreen ? 'icon-lg' : 'icon-sm'"
        >
          <XIcon :class="fullScreen ? 'size-6' : undefined" />
          <span class="sr-only">{{ t('关闭') }}</span>
        </Button>
      </DialogClose>
    </DialogContent>
  </DialogPortal>
</template>
