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
    [99, 0, '100 / 99 đơn vị', 'Thiếu: 1 đơn vị'],
    [97, 2, '100 / 99 đơn vị', 'Thiếu: 1 đơn vị'],
    [105, 0, '100 / 105 đơn vị', 'Dư: 5 đơn vị'],
    [100, 1, '100 / 101 đơn vị', 'Dư: 1 đơn vị'],
    [100, 0, '100 / 100 đơn vị', 'Thiếu: 0 đơn vị'],
    [null, 0, '100 / — đơn vị', null],
  ])('distinguishes declared, counted and damaged quantities (%s good, %s damaged)', async (good, damaged, countedText, differenceText) => {
    const receipt = normalizeReceipt({
      id: 42, receiptCode: 'NK-QUANTITY', customerName: 'An Phát', declaredTotal: '100.000',
      actualTotal: good == null ? null : String(good), damagedTotal: String(damaged),
      status: good == null ? 'SCHEDULED' : 'CONFIRMED', itemCount: 1,
    });
    if (damaged > 0) expect(receipt.actual).toBe(good + damaged);
    vi.spyOn(inboundApi, 'getSchedule').mockResolvedValue([receipt]);
    vi.spyOn(inboundApi, 'getStatusCounts').mockResolvedValue({ all: 1 });
    vi.spyOn(vehicleApi, 'getVehicles').mockResolvedValue([]);
    render(<MemoryRouter><StaffInboundSchedulePage /></MemoryRouter>);
    const row = await screen.findByRole('row', { name: /NK-QUANTITY/ });
    expect(row).toHaveTextContent(countedText);
    if (differenceText) expect(row).toHaveTextContent(differenceText);
    if (damaged > 0) {
      expect(row).toHaveTextContent(`Hỏng: ${damaged} đơn vị`);
      expect(row).toHaveTextContent(`Nhập kho khả dụng: ${good} đơn vị`);
    } else expect(row).toHaveTextContent(`Hỏng: ${good == null ? '—' : '0'} đơn vị`);
    expect(within(row).getByRole('button', { name: 'Mở phiếu' })).toBeInTheDocument();
    expect(within(row).queryByRole('button', { name: /^(Mở|Xem) phiếu kiểm đếm$/ })).not.toBeInTheDocument();
  });

  it('sends the selected Dock when checking in a scheduled receipt', async () => {
    const user = userEvent.setup();
    const scheduled = {
      id: 'ASN-41',
      receiptId: 41,
      customer: 'Khách hàng thử',
      truck: '—',
      qty: 5,
      qtyLabel: '5 đơn vị',
      declared: 5,
      actual: null,
      skuCount: 1,
      unloaded: 0,
      status: 'SCHEDULED',
      phase: 'WAITING',
      timeLabel: 'Hẹn: 09:00',
    };
    vi.spyOn(inboundApi, 'getSchedule').mockResolvedValueOnce([scheduled])
      .mockResolvedValue([{ ...scheduled, status: 'RECEIVING', phase: 'AT_DOCK', dock: 'D-02' }]);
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
