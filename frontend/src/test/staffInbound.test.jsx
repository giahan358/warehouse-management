import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import inboundApi from '../api/inboundApi';
import vehicleApi from '../api/vehicleApi';
import StaffInboundSchedulePage from '../pages/inbound/StaffInboundSchedulePage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Staff inbound check-in', () => {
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
