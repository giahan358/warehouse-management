import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import CustomerProductsPage from './CustomerProductsPage'
import { customerApi } from '../../api/customerPortalApi'
import metaApi from '../../api/metaApi'

vi.mock('../../api/customerPortalApi', () => ({
  customerApi: { products: { getList: vi.fn(), create: vi.fn() } },
  getApiErrorMessage: (error) => error.message,
}))
vi.mock('../../api/metaApi', () => ({ default: { getOptions: vi.fn() } }))
afterEach(() => { cleanup(); vi.clearAllMocks() })

it('locks all three dimensions for products with stock or active operations while leaving the name editable', async () => {
  customerApi.products.getList.mockResolvedValue({ items: [{ id: 1, sku: 'SKU-1', name: 'Hàng đang lưu', unit: 'chai',
    lengthCm: 10, widthCm: 10, heightCm: 10, status: 'ACTIVE', dimensionsLocked: true }], meta: { totalElements: 1 } })
  metaApi.getOptions.mockResolvedValue({ units: ['chai'] })
  const user = userEvent.setup()
  render(<CustomerProductsPage />)
  await user.click(await screen.findByRole('button', { name: 'Sửa sản phẩm' }))
  for (const label of ['Chiều dài (cm)', 'Chiều rộng (cm)', 'Chiều cao (cm)']) {
    expect(screen.getByLabelText(label)).toBeDisabled()
  }
  expect(screen.getByLabelText('Tên sản phẩm')).toBeEnabled()
}, 20000)

it('selects stock units from metadata and lets the backend generate SKU on creation', async () => {
  vi.mocked(customerApi.products.getList).mockResolvedValue({ items: [], meta: { totalElements: 0 } })
  vi.mocked(customerApi.products.create).mockResolvedValue({ sku: 'SKU-1-GENERATED' })
  vi.mocked(metaApi.getOptions).mockResolvedValue({ units: ['chai', 'hộp', 'thùng', 'kiện'] })
  const user = userEvent.setup()
  render(<CustomerProductsPage />)
  await user.click(screen.getByRole('button', { name: /Thêm sản phẩm mới/ }))
  expect(screen.getByLabelText('Mã SKU')).toBeDisabled()
  await user.type(screen.getByLabelText('Tên sản phẩm'), 'Thùng giấy')
  await waitFor(() => expect(metaApi.getOptions).toHaveBeenCalled())
  await user.click(screen.getByLabelText('Đơn vị tính'))
  await user.click(await screen.findByText('thùng', { selector: '.ant-select-item-option-content' }))
  expect(screen.queryByText('chuyến', { selector: '.ant-select-item-option-content' })).not.toBeInTheDocument()
  for (const label of ['Chiều dài (cm)', 'Chiều rộng (cm)', 'Chiều cao (cm)']) {
    await user.type(screen.getByLabelText(label), '10')
  }
  await user.click(screen.getByRole('button', { name: 'Tạo sản phẩm' }))
  await waitFor(() => expect(customerApi.products.create).toHaveBeenCalled())
  const payload = vi.mocked(customerApi.products.create).mock.calls[0][0]
  expect(payload).toMatchObject({ name: 'Thùng giấy', unit: 'thùng', lengthCm: 10, widthCm: 10, heightCm: 10 })
  expect(payload).not.toHaveProperty('sku')
}, 15000)
