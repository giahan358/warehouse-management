import { expect, it } from 'vitest'
import { displayEmailContent } from './emailContent'

it.each([['UNPAID', 'Chưa thanh toán'], ['PAID', 'Đã thanh toán'], ['OVERDUE', 'Quá hạn'], ['CANCELLED', 'Đã hủy']])(
  'translates the status line of older %s invoice emails', (status, label) => {
    expect(displayEmailContent(`Hóa đơn: INV-1\nTrạng thái: ${status}\n`)).toBe(`Hóa đơn: INV-1\nTrạng thái: ${label}\n`)
  })
it('preserves other content and already localized statuses', () => {
  expect(displayEmailContent('Ghi chú: UNPAID\nTrạng thái: Chưa thanh toán')).toBe('Ghi chú: UNPAID\nTrạng thái: Chưa thanh toán')
})
