import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import InternalRecordModal from './InternalRecordModal'
import { getRecord, saveRecord } from '../../api/internalApi'
import metaApi from '../../api/metaApi'
import warehouseZoneApi from '../../api/warehouseZoneApi'

vi.mock('../../api/internalApi', () => ({ getRecord: vi.fn(), saveRecord: vi.fn(), internalError: (error) => error.message }))
vi.mock('../../api/metaApi', () => ({ default: { getOptions: vi.fn() } }))
vi.mock('../../api/warehouseZoneApi', () => ({ default: { getZones: vi.fn() } }))
afterEach(() => { cleanup(); vi.clearAllMocks() })

const product = { sku: 'SKU-TEST', name: 'Thùng giấy', unit: 'thùng', lengthCm: 10, widthCm: 10, heightCm: 10,
  fragile: false, trackExpiry: true, expiryWarningDays: 30 }

it.each([[false, 'Không'], [true, 'Có']])('displays fragile=%s as %s and hides expiry configuration', async (fragile, label) => {
  vi.mocked(getRecord).mockResolvedValue({ ...product, fragile })
  render(<InternalRecordModal target={{ kind: 'product', path: '/products/1', title: 'Chi tiết sản phẩm' }} onClose={vi.fn()} />)
  const row = (await screen.findByText('Hàng dễ vỡ')).closest('tr')
  expect(within(row).getByText(label)).toBeInTheDocument()
  expect(screen.queryByText('Theo dõi hạn sử dụng')).not.toBeInTheDocument()
  expect(screen.queryByText('Cảnh báo trước (ngày)')).not.toBeInTheDocument()
})

it('saves the fragile choice without resetting hidden expiry configuration', async () => {
  vi.mocked(getRecord).mockResolvedValue(product)
  vi.mocked(metaApi.getOptions).mockResolvedValue({ units: ['thùng'], categories: [] })
  vi.mocked(warehouseZoneApi.getZones).mockResolvedValue([])
  vi.mocked(saveRecord).mockResolvedValue({})
  render(<InternalRecordModal target={{ kind: 'product', path: '/products/1', title: 'Sửa sản phẩm', edit: true }} onClose={vi.fn()} />)
  const checkbox = await screen.findByRole('checkbox', { name: 'Hàng dễ vỡ' })
  expect(screen.queryByLabelText('Theo dõi hạn sử dụng')).not.toBeInTheDocument()
  await userEvent.click(checkbox)
  await userEvent.click(screen.getByRole('button', { name: 'Lưu thay đổi' }))
  await waitFor(() => expect(saveRecord).toHaveBeenCalledWith('/products/1', expect.objectContaining({
    fragile: true, trackExpiry: true, expiryWarningDays: 30,
  })))
}, 15000)
