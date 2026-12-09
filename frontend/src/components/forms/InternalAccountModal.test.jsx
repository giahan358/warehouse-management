import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import InternalAccountModal from './InternalAccountModal'
import { changePassword } from '../../api/internalApi'

vi.mock('../../api/internalApi', () => ({ changePassword: vi.fn(), internalError: error => error.message }))
afterEach(() => { cleanup(); vi.clearAllMocks() })

it.each(['abcdefgh', '12345678', '!!!!!!!!'])('blocks a new password without both letters and numbers: %s', async password => {
  render(<InternalAccountModal mode="password" onClose={vi.fn()} />)
  fireEvent.change(screen.getByLabelText('Mật khẩu hiện tại'), { target: { value: 'old-password' } })
  fireEvent.change(screen.getByLabelText('Mật khẩu mới', { exact: true }), { target: { value: password } })
  fireEvent.change(screen.getByLabelText('Nhập lại mật khẩu mới'), { target: { value: password } })
  await userEvent.click(screen.getByRole('button', { name: 'Xác nhận' }))
  expect(await screen.findByText('Mật khẩu phải có ít nhất một chữ và một số.')).toBeInTheDocument()
  expect(changePassword).not.toHaveBeenCalled()
})

it('submits a valid new password with special characters while allowing an older current password', async () => {
  vi.mocked(changePassword).mockResolvedValue({})
  const onClose=vi.fn()
  render(<InternalAccountModal mode="password" onClose={onClose} />)
  fireEvent.change(screen.getByLabelText('Mật khẩu hiện tại'), { target: { value: 'old-password' } })
  fireEvent.change(screen.getByLabelText('Mật khẩu mới', { exact: true }), { target: { value: 'Abc123!@' } })
  fireEvent.change(screen.getByLabelText('Nhập lại mật khẩu mới'), { target: { value: 'Abc123!@' } })
  await userEvent.click(screen.getByRole('button', { name: 'Xác nhận' }))
  await waitFor(() => expect(changePassword).toHaveBeenCalledWith({ currentPassword: 'old-password', newPassword: 'Abc123!@' }))
  await waitFor(() => expect(onClose).toHaveBeenCalled())
})
