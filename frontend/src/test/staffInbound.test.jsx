import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import inboundApi from '../api/inboundApi';
import vehicleApi from '../api/vehicleApi';
import StaffInboundSchedulePage from '../pages/inbound/StaffInboundSchedulePage';
import { normalizeReceipt } from '../api/inboundApi';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Staff inbound check-in', () => {
  it.each([
    [99, 0, 'Thực đếm: 99 kiện', 'Thiếu: 1 kiện'],
    [97, 2, 'Thực đếm: 99 kiện', 'Thiếu: 1 kiện'],
    [105, 0, 'Thực đếm: 105 kiện', 'Dư: 5 kiện'],
    [100, 0, 'Thực đếm: 100 kiện', 'Đủ số lượng'],
    [null, 0, 'Chưa kiểm đếm', null],
  ])('distinguishes declared, counted and damaged quantities (%s good, %s damaged)', async (good, damaged, countedText, differenceText) => {
    const receipt = normalizeReceipt({
      id: 42, receiptCode: 'NK-QUANTITY', customerName: 'An Phát', declaredTotal: '100.000',
      actualTotal: good == null ? null : String(good), damagedTotal: String(damaged),
      status: good == null ? 'SCHEDULED' : 'CONFIRMED', itemCount: 1,
    });
    if (damaged > 0) expect(receipt.progress).toBe(99);
    vi.spyOn(inboundApi, 'getSchedule').mockResolvedValue([receipt]);
    vi.spyOn(inboundApi, 'getStatusCounts').mockResolvedValue({ all: 1 });
    vi.spyOn(vehicleApi, 'getVehicles').mockResolvedValue([]);
    render(<MemoryRouter><StaffInboundSchedulePage /></MemoryRouter>);
    const row = await screen.findByRole('row', { name: /NK-QUANTITY/ });
    expect(row).toHaveTextContent('Khai báo: 100 kiện');
    expect(row).toHaveTextContent(countedText);
    if (differenceText) expect(row).toHaveTextContent(differenceText);
    if (damaged > 0) {
      expect(row).toHaveTextContent('Hỏng: 2 kiện');
      expect(row).toHaveTextContent('Nhập kho khả dụng: 97 kiện');
    } else expect(within(row).queryByText(/Hỏng:/)).not.toBeInTheDocument();
  });

  it('sends the selected Dock when checking in a scheduled receipt', async () => {
    const user = userEvent.setup();
    vi.spyOn(inboundApi, 'getSchedule').mockResolvedValue([{
      id: 'ASN-41',
      receiptId: 41,
      customer: 'Khách hàng thử',
      truck: '—',
      qty: 5,
      qtyLabel: '5 kiện',
      skuCount: 1,
      unloaded: 0,
      status: 'SCHEDULED',
      phase: 'WAITING',
      timeLabel: 'Hẹn: 09:00',
    }]);
    vi.spyOn(inboundApi, 'getStatusCounts').mockResolvedValue({ all: 1, scheduled: 1, receiving: 0, confirmed: 0 });
    vi.spyOn(vehicleApi, 'getVehicles').mockResolvedValue([]);
    const startReceipt = vi.spyOn(inboundApi, 'startReceipt').mockResolvedValue({ dockCode: 'D-02' });

    render(<MemoryRouter><StaffInboundSchedulePage /></MemoryRouter>);
    await user.click(await screen.findByRole('button', { name: 'Check-in vào Dock' }));
    const dialog = await screen.findByRole('dialog');
    const dockSelect = within(dialog).getAllByRole('combobox')[0];
    await user.click(dockSelect);
    await user.click(await screen.findByText('Dock D-02 · Điện tử'));
    await user.click(within(dialog).getByRole('button', { name: 'Xác nhận' }));

    await waitFor(() => expect(startReceipt).toHaveBeenCalledWith(41, 'D-02', null));
    const receiptRow = await screen.findByRole('row', { name: /ASN-41/ });
    expect(await within(receiptRow).findByText('Đang tiếp nhận')).toBeInTheDocument();
    expect(within(receiptRow).getByText(/D-02/)).toBeInTheDocument();
  });
});
