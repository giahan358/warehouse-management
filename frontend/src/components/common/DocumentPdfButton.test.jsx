import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { message } from 'antd'
import AsnDetailModal from './AsnDetailModal'
import OrderDetailModal from './OrderDetailModal'
import inboundApi from '../../api/inboundApi'
import { downloadDocumentPdf } from '../../api/documentReportApi'
import { enumLabel } from '../../utils/enumLabels'

vi.mock('../../api/documentReportApi', () => ({ downloadDocumentPdf: vi.fn() }))
vi.mock('../../api/inboundApi', () => ({ default: { getAsnDetail: vi.fn() } }))

afterEach(() => { cleanup(); vi.restoreAllMocks(); vi.clearAllMocks() })

describe('inbound/outbound document download controls', () => {
  it('shows saved picking quantities without manual inputs or shortage reporting', () => {
    render(<OrderDetailModal order={{ id: 'OUT-1', orderId: 1, status: 'PICKING', items: [
      { itemId: 1, sku: 'SKU-1', name: 'Hộp giấy', qty: 27, actual: 27, avail: 0, unit: 'hộp', bin: 'ZA-R01-S01-B01' },
    ] }} onClose={vi.fn()} />)
    expect(screen.getAllByText('27 hộp')).toHaveLength(2)
    expect(screen.getByText(/Số lượng đã soạn: ĐỦ HÀNG/)).toBeInTheDocument()
    expect(screen.queryByRole('spinbutton')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Lưu' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Báo thiếu hàng thực tế' })).not.toBeInTheDocument()
    expect(screen.queryByPlaceholderText('Ghi chú')).not.toBeInTheDocument()
  })
  it('downloads an inbound receipt without a parent callback and translates CONFIRMED', async () => {
    vi.mocked(inboundApi.getAsnDetail).mockResolvedValue({
      id: 'NK-TEST', receiptId: 3, status: 'CONFIRMED', dockLabel: 'CONFIRMED',
      customer: 'An Phát', customerCode: 'CUST-1', lines: [], totalPackages: 0,
    })
    render(<AsnDetailModal open receiptId={3} readOnly onClose={vi.fn()} />)
    expect(await screen.findByText('Đã xác nhận')).toBeInTheDocument()
    expect(screen.queryByText('CONFIRMED')).not.toBeInTheDocument()
    await userEvent.click(await screen.findByRole('button', { name: 'Tải phiếu PDF' }))
    expect(downloadDocumentPdf).toHaveBeenCalledWith('/inbound-receipts/3/pdf', 'phieu-nhap-NK-TEST.pdf')
  })

  it('uses numeric outbound ID rather than the displayed order code', async () => {
    render(<OrderDetailModal order={{ id: 'OUT-2026-0002', orderId: 2, status: 'PACKED', items: [] }} onClose={vi.fn()} />)
    await userEvent.click(screen.getByRole('button', { name: 'Tải phiếu PDF' }))
    expect(downloadDocumentPdf).toHaveBeenCalledWith('/outbound-orders/2/pdf', 'phieu-xuat-OUT-2026-0002.pdf')
  })

  it('shows the backend error for a failed download', async () => {
    vi.mocked(downloadDocumentPdf).mockRejectedValueOnce({ response: { data: { error: { message: 'Không tìm thấy phiếu xuất.' } } } })
    const errorMessage = vi.spyOn(message, 'error').mockImplementation(() => {})
    render(<OrderDetailModal order={{ id: 'OUT-1', orderId: 1, status: 'PACKED', items: [] }} onClose={vi.fn()} />)
    await userEvent.click(screen.getByRole('button', { name: 'Tải phiếu PDF' }))
    expect(errorMessage).toHaveBeenCalledWith('Không tìm thấy phiếu xuất.')
  })

  it.each(['STANDARD', 'PRO', 'ENTERPRISE'])('keeps package name %s unchanged', (name) => {
    expect(enumLabel(name)).toBe(name)
  })
})
