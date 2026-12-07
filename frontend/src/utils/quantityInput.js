export function formatQuantityInput(value, info) {
  if (info?.userTyping) return info.input
  if (value == null || value === '') return ''
  const formatted = String(value)
  if (!formatted.includes('.')) return formatted
  return formatted.replace(/0+$/, '').replace(/\.$/, '')
}
