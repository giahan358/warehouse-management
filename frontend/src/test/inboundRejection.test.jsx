import { cleanup, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import { MemoryRouter } from 'react-router-dom'
import inboundApi from '../api/inboundApi'
import vehicleApi from '../api/vehicleApi'
import InboundListPage from '../pages/inbound/InboundListPage'

vi.mock('../components/forms/AsnCreateModal', () => ({ default: () => null }))
vi.mock('../components/common/AsnDetailModal', () => ({ default: () => null }))

afterEach(() => { cleanup(); vi.restoreAllMocks() })

it('requires a rejection reason and submits it with the receipt ID without a quick approval action', async () => {
  const user = userEvent.setup()
  const receipt = {
    id: 'NK-TEST', receiptId: 42, customer: 'An Phát', status: 'RECEIVING', declared: 10, actual: 0,
  }
  vi.spyOn(inboundApi, 'getAll').mockResolvedValueOnce([receipt])
    .mockResolvedValue([{ ...receipt, status: 'CANCELLED' }])
  vi.spyOn(vehicleApi, 'getVehicles').mockResolvedValue([])
  const cancel = vi.spyOn(inboundApi, 'cancelReceipt').mockResolvedValue({})
  render(<MemoryRouter><InboundListPage /></MemoryRouter>)
  await user.click(await screen.findByRole('button', { name: 'Từ chối' }))
  expect(screen.queryByText('Duyệt', { exact: true })).not.toBeInTheDocument()
  const dialog = await screen.findByRole('dialog')
  const reason = within(dialog).getByRole('textbox', { name: 'Lý do từ chối' })
  await user.type(reason, '   ')
  await user.click(within(dialog).getByRole('button', { name: 'Từ chối' }))
  expect(await within(dialog).findByText('Vui lòng nhập lý do từ chối.')).toBeInTheDocument()
  expect(cancel).not.toHaveBeenCalled()
  await user.clear(reason)
  await user.type(reason, '  Hàng không đúng khai báo  ')
  await user.click(within(dialog).getByRole('button', { name: 'Từ chối' }))
  await waitFor(() => expect(cancel).toHaveBeenCalledWith(42, { reason: 'Hàng không đúng khai báo' }))
  await waitFor(() => expect(within(screen.getByRole('row', { name: /NK-TEST/ })).getByText('Đã hủy')).toBeInTheDocument())
})
