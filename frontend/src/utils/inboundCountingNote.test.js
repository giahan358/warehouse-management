import { expect, it } from 'vitest'
import { formatCountingNote, parseCountingNote } from './inboundCountingNote'

it('restores the appearance of older receipts without leaking enum codes into the note', () => {
  expect(parseCountingNote('Tình trạng: DENTED — dddddd')).toEqual({ appearance: 'DENTED', note: 'dddddd' })
})

it('round trips Vietnamese appearance labels without duplicating metadata after repeated saves', () => {
  const first = formatCountingNote('DENTED', 'Một chai móp')
  expect(first).toBe('Tình trạng: Móp bao bì — Một chai móp')
  const restored = parseCountingNote(first)
  expect(restored).toEqual({ appearance: 'DENTED', note: 'Một chai móp' })
  expect(formatCountingNote(restored.appearance, restored.note)).toBe(first)
  expect(formatCountingNote('DENTED', 'Tình trạng: DENTED — Tình trạng: DENTED — Một chai móp')).toBe(first)
})

it('keeps ordinary notes and does not infer damage from a shortage', () => {
  expect(parseCountingNote('Thiếu một chai')).toEqual({ appearance: 'OK', note: 'Thiếu một chai' })
  expect(formatCountingNote('OK', 'Thiếu một chai')).toBe('Thiếu một chai')
})
