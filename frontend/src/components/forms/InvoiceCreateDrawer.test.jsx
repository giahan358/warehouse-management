import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import InvoiceCreateDrawer from './InvoiceCreateDrawer'
import customerApi from '../../api/customerApi'
import rentalApi from '../../api/rentalApi'
vi.mock('../../api/customerApi', () => ({ default: { getAll: vi.fn() } }))
vi.mock('../../api/rentalApi', () => ({ default: { preview: vi.fn(), issue: vi.fn() } }))
beforeEach(() => {
  customerApi.getAll.mockResolvedValue([{ id: 1, name: 'Doanh nghiệp mẫu', debt: 100 }])
  rentalApi.preview.mockResolvedValue({ servicePackage: 'STANDARD', capacityM3: 100, periodStart: '2027-01-20', periodEnd: '2027-02-19', monthlyFee: 5000000, vatRate: 8 })
  rentalApi.issue.mockResolvedValue(42)
})
afterEach(() => { cleanup(); vi.clearAllMocks() })
it('uses the next contract period and server-calculated rental without editable handling fees', async () => {
  const user = userEvent.setup()
  render(<InvoiceCreateDrawer open defaultCustomerId={1} onClose={vi.fn()} />)
  expect(await screen.findByText('2027-01-20 — 2027-02-19')).toBeInTheDocument()
  expect(screen.getByText('5.400.000 ₫')).toBeInTheDocument()
  expect(screen.queryByRole('spinbutton')).not.toBeInTheDocument()
  expect(screen.queryByText('Xử lý nhập hàng:')).not.toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Phát hành hóa đơn' }))
  await waitFor(() => expect(rentalApi.issue).toHaveBeenCalledWith(1, '2027-01-20'))
}, 10000)
