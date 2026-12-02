import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import CustomerProfileCompletionPage from './CustomerProfileCompletionPage'
import { customerApi } from '../../api/customerPortalApi'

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
  await user.type(screen.getByLabelText('Tên doanh nghiệp'), 'Cửa hàng An Phát')
  await user.type(screen.getByLabelText('Số điện thoại doanh nghiệp'), '0900000000')
  await user.type(screen.getByLabelText('Địa chỉ doanh nghiệp'), 'TP Hồ Chí Minh')
  const taxCode = screen.getByLabelText('Mã số thuế')
  await user.type(taxCode, '   ')
  await user.click(screen.getByRole('button', { name: /Lưu hồ sơ và tiếp tục/ }))
  expect(await screen.findByText('Vui lòng nhập mã số thuế.')).toBeInTheDocument()
  expect(customerApi.profile.create).not.toHaveBeenCalled()
  await user.clear(taxCode)
  await user.type(taxCode, ' 0314892019 ')
  await user.click(screen.getByRole('button', { name: /Lưu hồ sơ và tiếp tục/ }))
  await waitFor(() => expect(customerApi.profile.create).toHaveBeenCalledWith(expect.objectContaining({ taxCode: '0314892019' })))
})
