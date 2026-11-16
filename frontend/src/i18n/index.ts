import { readonly, ref, watch } from 'vue'
import { english } from './en'

export type Locale = 'zh-CN' | 'en'

const storageKey = 'logistics.locale'
function savedLocale(): Locale {
  try {
    return window.localStorage.getItem(storageKey) === 'en' ? 'en' : 'zh-CN'
  } catch {
    return 'zh-CN'
  }
}

const selectedLocale = ref<Locale>(savedLocale())
export const locale = readonly(selectedLocale)

export function setLocale(value: Locale) {
  selectedLocale.value = value
  try {
    window.localStorage.setItem(storageKey, value)
  } catch {
    // The current tab can still use the selected language.
  }
}

watch(
  selectedLocale,
  (value) => {
    if (typeof document !== 'undefined') document.documentElement.lang = value
  },
  { immediate: true },
)

export function t(source: string | TemplateStringsArray, ...values: unknown[]): string {
  const key =
    typeof source === 'string'
      ? source
      : source.reduce(
          (message, part, index) => (index === 0 ? part : message + '{' + (index - 1) + '}' + part),
          '',
        )
  const message = selectedLocale.value === 'en' ? (english[key] ?? key) : key
  if (typeof source === 'string') return message
  return message.replace(/\{(\d+)\}/g, (_, index: string) => String(values[Number(index)] ?? ''))
}
