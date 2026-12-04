import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import InvoiceCreateDrawer from './InvoiceCreateDrawer'
import customerApi from '../../api/customerApi'
import invoiceApi from '../../api/invoiceApi'
import tariffApi from '../../api/tariffApi'
import servicePlanApi from '../../api/servicePlanApi'

vi.mock('../../api/customerApi', () => ({ default: { getAll: vi.fn() } }))
vi.mock('../../api/invoiceApi', () => ({ default: { create: vi.fn() } }))
vi.mock('../../api/tariffApi', () => ({ default: { getAll: vi.fn() } }))
vi.mock('../../api/servicePlanApi', () => ({ default: { getAll: vi.fn(), forBilling: vi.fn() } }))

beforeEach(() => {
  servicePlanApi.forBilling.mockImplementation(async id => ({ code: id === 2 ? 'PRO' : 'STANDARD', monthlyFee: { tariffId: id === 2 ? 22 : 11, unitPrice: id === 2 ? 200 : 100, unit: 'tháng' } }))
  customerApi.getAll.mockResolvedValue([
    { id: 1, name: 'Standard customer', plan: 'STANDARD', capacity: 100 },
    { id: 2, name: 'Pro customer', plan: 'PRO', capacity: 500 },
  ])
  tariffApi.getAll.mockResolvedValue([
    { id: 11, code: 'STD-MONTH', service_type: 'STORAGE', service_package: 'STANDARD', unit: 'tháng', unit_price: 100 },
    { id: 22, code: 'PRO-MONTH', service_type: 'STORAGE', service_package: 'PRO', unit: 'tháng', unit_price: 200 },
  ])
  servicePlanApi.getAll.mockResolvedValue([
    { code: 'STANDARD', monthlyFee: { tariffId: 11, unitPrice: 100, unit: 'tháng' } },
    { code: 'PRO', monthlyFee: { tariffId: 22, unitPrice: 200, unit: 'tháng' } },
  ])
  invoiceApi.create.mockResolvedValue({ id: 'INV-TEST' })
})
afterEach(() => { cleanup(); vi.clearAllMocks() })

it('replaces the suggested monthly fee when changing customer and submits the matching tariff', async () => {
  const user = userEvent.setup()
  render(<InvoiceCreateDrawer open defaultCustomerId={1} onClose={vi.fn()} />)
  await waitFor(() => expect(screen.getAllByPlaceholderText('Đơn giá')[0]).toHaveValue('100'))
  expect(screen.getByPlaceholderText('1 tháng')).toHaveValue('1')
  await user.click(screen.getByRole('combobox', { name: /Khách Hàng Doanh Nghiệp/ }))
  await user.click(await screen.findByText('Pro customer (2)'))
  await waitFor(() => expect(screen.getAllByPlaceholderText('Đơn giá')[0]).toHaveValue('200'))
  await user.click(screen.getByRole('button', { name: 'Phát hành Hóa đơn' }))
  await waitFor(() => expect(invoiceApi.create).toHaveBeenCalledWith(expect.objectContaining({
    customerId: 2,
    items: [expect.objectContaining({ unit: 'tháng', quantity: 1, unitPrice: 200, tariffId: 22 })],
  })))
}, 10000)
