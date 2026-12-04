import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import CustomerProfileCompletionPage from './CustomerProfileCompletionPage'
import { customerApi } from '../../api/customerPortalApi'
import servicePlanApi from '../../api/servicePlanApi'
import { beforeEach } from 'vitest'

const plans = ['STANDARD', 'PRO', 'ENTERPRISE'].map((code, i) => ({ code, capacityM3: [100, 500, 1500][i],
  contractMonths: 12, monthlyFee: null, inboundFee: null, outboundFee: null }))
vi.mock('../../api/servicePlanApi', () => ({ default: { getAll: vi.fn() } }))
beforeEach(() => { servicePlanApi.getAll.mockResolvedValue(plans) })

vi.mock('react-router-dom', () => ({
  useNavigate: () => vi.fn(),
  useOutletContext: () => ({ user: { email: 'customer@example.com', fullName: 'Khách hàng' } }),
}))
vi.mock('../../api/customerPortalApi', () => ({
  customerApi: { profile: { create: vi.fn() } },
  getApiErrorMessage: (error) => error.message,
}))
afterEach(() => { cleanup(); vi.clearAllMocks() })

it('blocks whitespace tax code then submits the trimmed tax code after completion', async () => {
  vi.mocked(customerApi.profile.create).mockResolvedValue({})
  const user = userEvent.setup()
  render(<CustomerProfileCompletionPage />)
  expect(screen.queryByLabelText('Ngân hàng')).not.toBeInTheDocument()
  expect(screen.queryByLabelText('Số tài khoản')).not.toBeInTheDocument()
  expect(screen.queryByLabelText('Chủ tài khoản')).not.toBeInTheDocument()
  for (const [label, value] of [['Tên doanh nghiệp', 'Cửa hàng An Phát'], ['Số điện thoại doanh nghiệp', '0900000000'], ['Địa chỉ doanh nghiệp', 'TP Hồ Chí Minh']]) {
    await user.click(screen.getByLabelText(label)); await user.paste(value)
  }
  const taxCode = screen.getByLabelText('Mã số thuế')
  await user.type(taxCode, '   ')
  await user.click(screen.getByRole('button', { name: /Lưu hồ sơ và tiếp tục/ }))
  expect(await screen.findByText('Vui lòng nhập mã số thuế.')).toBeInTheDocument()
  expect(customerApi.profile.create).not.toHaveBeenCalled()
  await user.clear(taxCode)
  await user.type(taxCode, ' 0314892019 ')
  await user.click(screen.getByRole('button', { name: /Lưu hồ sơ và tiếp tục/ }))
  await waitFor(() => expect(customerApi.profile.create).toHaveBeenCalledWith(expect.objectContaining({ taxCode: '0314892019', servicePackage: 'STANDARD' })))
  for (const key of ['bankName', 'bankAccountNumber', 'bankAccountHolder']) {
    expect(customerApi.profile.create.mock.calls[0][0]).not.toHaveProperty(key)
  }
}, 10000)

it('shows the selected package and submits its code without browser supplied price or capacity', async () => {
  customerApi.profile.create.mockResolvedValue({})
  const user = userEvent.setup()
  render(<CustomerProfileCompletionPage />)
  await screen.findByRole('heading', { name: 'Thông tin gói STANDARD' })
  await user.click(screen.getByRole('combobox', { name: 'Gói dịch vụ' }))
  await user.click(await screen.findByText('PRO', { selector: '.ant-select-item-option-content' }))
  expect(await screen.findByRole('heading', { name: 'Thông tin gói PRO' })).toBeInTheDocument()
  expect(screen.getByText('500 m³')).toBeInTheDocument()
  expect(screen.getAllByText('Chưa cấu hình giá')).toHaveLength(3)
  for (const [label, value] of [['Tên doanh nghiệp', 'Business'], ['Số điện thoại doanh nghiệp', '0900000000'], ['Địa chỉ doanh nghiệp', 'Address'], ['Mã số thuế', '0314892019']]) {
    await user.click(screen.getByLabelText(label)); await user.paste(value)
  }
  await user.click(screen.getByRole('button', { name: /Lưu hồ sơ và tiếp tục/ }))
  await waitFor(() => expect(customerApi.profile.create).toHaveBeenCalledWith(expect.objectContaining({ servicePackage: 'PRO' })))
  expect(customerApi.profile.create.mock.calls[0][0]).not.toHaveProperty('capacityM3')
  expect(customerApi.profile.create.mock.calls[0][0]).not.toHaveProperty('unitPrice')
}, 10000)
