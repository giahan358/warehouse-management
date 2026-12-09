import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'
import inboundApi from '../../api/inboundApi'
import AsnDetailModal from './AsnDetailModal'

vi.mock('./DocumentPdfButton', () => ({ default: () => null }))

afterEach(() => { cleanup(); vi.restoreAllMocks() })

const receipt = { id: 'NK-TEST', receiptId: 41, customer: 'Doanh nghiệp thử', customerCode: 'CUS-1', totalPackages: 100, lines: [] }
const countButton = () => screen.getByRole('button', { name: /Vào màn hình Kiểm đếm/ })

it.each([null, 'D-01'])('requires a successful check-in even when the scheduled receipt already has a Dock (%s)', async (dock) => {
  vi.spyOn(inboundApi, 'getAsnDetail').mockResolvedValue({ ...receipt, status: 'SCHEDULED', dock })
  const onCount = vi.fn()
  const onCheckin = vi.fn()
  render(<AsnDetailModal open receiptId={41} onCount={onCount} onCheckin={onCheckin} onClose={vi.fn()} />)
  const checkinButton = await screen.findByRole('button', { name: 'Check-in vào Dock' })
  expect(countButton()).toBeDisabled()
  fireEvent.click(countButton())
  expect(onCount).not.toHaveBeenCalled()
  fireEvent.click(checkinButton)
  expect(onCheckin).toHaveBeenCalledOnce()
})

it('keeps counting disabled for an old receiving receipt without a Dock', async () => {
  vi.spyOn(inboundApi, 'getAsnDetail').mockResolvedValue({ ...receipt, status: 'RECEIVING', dock: '—' })
  render(<AsnDetailModal open receiptId={41} onCount={vi.fn()} onClose={vi.fn()} />)
  await screen.findByText(/Khách hàng:\s*Doanh nghiệp thử \(CUS-1\)/)
  expect(countButton()).toBeDisabled()
  expect(screen.getByText(/Cần chọn Dock và xác nhận check-in thành công/)).toBeInTheDocument()
})

it('opens counting after check-in without calling startReceipt again', async () => {
  vi.spyOn(inboundApi, 'getAsnDetail').mockResolvedValue({ ...receipt, status: 'RECEIVING', dock: 'D-02' })
  const startReceipt = vi.spyOn(inboundApi, 'startReceipt')
  const onCount = vi.fn()
  render(<AsnDetailModal open receiptId={41} onCount={onCount} onClose={vi.fn()} />)
  await waitFor(() => expect(countButton()).toBeEnabled())
  fireEvent.click(countButton())
  expect(onCount).toHaveBeenCalledOnce()
  expect(startReceipt).not.toHaveBeenCalled()
})
