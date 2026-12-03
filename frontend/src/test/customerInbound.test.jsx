import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { customerApi } from '../api/customerPortalApi';
import inboundDraftApi from '../api/inboundDraftApi';
import CustomerInboundPage from '../pages/inbound/CustomerInboundPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Customer inbound scheduling', () => {
  it('submits a valid inbound schedule with the expected API payload', async () => {
    const user = userEvent.setup();
    vi.spyOn(customerApi.inbound, 'getList').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
    vi.spyOn(customerApi.inbound, 'getStatusCounts').mockResolvedValue({});
    vi.spyOn(customerApi.products, 'getList').mockResolvedValue({
      items: [{ id: 7, sku: 'SKU-7', name: 'Hàng mẫu' }],
      meta: { totalElements: 1 },
    });
    vi.spyOn(inboundDraftApi, 'getAll').mockResolvedValue([]);
    const createReceipt = vi.spyOn(customerApi.inbound, 'create').mockResolvedValue({ id: 41 });

    render(<CustomerInboundPage />);
    await user.click(await screen.findByRole('button', { name: /Tạo phiếu nhập/i }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Ngày giờ dự kiến'), {
      target: { value: '2026-12-10T09:30' },
    });

    const productSelect = within(dialog).getAllByRole('combobox').find((input) => input.id.endsWith('productId'));
    await user.click(productSelect);
    await user.click(await screen.findByText('SKU-7 · Hàng mẫu'));
    await user.type(within(dialog).getByPlaceholderText('Số lượng khai báo'), '5');
    await user.click(within(dialog).getByRole('button', { name: 'Gửi đăng ký' }));

    await waitFor(() => expect(createReceipt).toHaveBeenCalledWith(expect.objectContaining({
      expectedAt: '2026-12-10T09:30:00',
      timeSlot: 'MORNING',
      items: [{ productId: 7, expectedQuantity: 5 }],
    })));
    expect(await screen.findByText('Đã gửi đăng ký lịch nhập kho.')).toBeInTheDocument();
  });
});
