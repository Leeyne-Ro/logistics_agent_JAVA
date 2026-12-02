const FOCUSABLE =
  'input:not([type=hidden]):not([disabled]), textarea:not([disabled]), select:not([disabled]), button:not([disabled]), [href], [tabindex]:not([tabindex="-1"])'

// 覆盖 Reka 默认的全选行为，打开表单时将光标放到已有内容末尾。
export function focusFirstFieldOnOpen(event: Event, root?: HTMLElement | null) {
  // 外层已接管焦点时，不再重复处理。
  if (event.defaultPrevented) return
  event.preventDefault()

  const el = root?.querySelector<HTMLElement>(FOCUSABLE) ?? root
  el?.focus({ preventScroll: true })

  if (el instanceof HTMLInputElement || el instanceof HTMLTextAreaElement) {
    try {
      const end = el.value.length
      el.setSelectionRange(end, end)
    } catch {
      // number、email 等输入类型不支持设置选区，保留焦点即可。
    }
  }
}
