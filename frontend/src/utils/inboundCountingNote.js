import { APPEARANCE_OPTIONS } from '../constants/statuses'

export function isDamageAppearance(appearance) {
  return APPEARANCE_OPTIONS.some(option => option.value !== 'OK' && option.value === appearance)
}

// Older receipts stored enum codes in the note. Read both those codes and the
// displayed labels while keeping the editable note separate from appearance.
export function parseCountingNote(value) {
  let note = value ?? ''
  let appearance = 'OK'
  let first = true
  while (note.startsWith('Tình trạng:')) {
    const match = note.match(/^Tình trạng:\s*(.*?)(?:\s+—\s*|$)/)
    if (!match) break
    const option = APPEARANCE_OPTIONS.find(row => row.value === match[1].trim() || row.label === match[1].trim())
    if (!option) break
    if (first) appearance = option.value
    first = false
    note = note.slice(match[0].length)
  }
  return { appearance, note }
}

export function formatCountingNote(appearance, note) {
  const text = parseCountingNote(note).note.trim()
  const label = APPEARANCE_OPTIONS.find(row => row.value === appearance)?.label
  return [appearance !== 'OK' && label ? `Tình trạng: ${label}` : '', text].filter(Boolean).join(' — ') || undefined
}
