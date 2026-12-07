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
  it.each([
    ['09:30', 'MORNING', 100],
    ['14:30', 'AFTERNOON', 5.25],
  ])('derives the delivery slot from %s and preserves quantity without padding zeros', async (time, timeSlot, quantity) => {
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
    expect(within(dialog).queryByLabelText('Ca giao xe')).not.toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText('Ngày giờ dự kiến'), {
      target: { value: `2026-12-10T${time}` },
    });

    const productSelect = within(dialog).getAllByRole('combobox').find((input) => input.id.endsWith('productId'));
    await user.click(productSelect);
    await user.click(await screen.findByText('SKU-7 · Hàng mẫu'));
    const quantityInput = within(dialog).getByPlaceholderText('Số lượng khai báo');
    await user.type(quantityInput, String(quantity));
    await user.tab();
    expect(quantityInput).toHaveDisplayValue(String(quantity));
    await user.click(within(dialog).getByRole('button', { name: 'Gửi đăng ký' }));

    await waitFor(() => expect(createReceipt).toHaveBeenCalledWith(expect.objectContaining({
      expectedAt: `2026-12-10T${time}:00`,
      timeSlot,
      items: [{ productId: 7, expectedQuantity: quantity }],
    })));
    expect(await screen.findByText('Đã gửi đăng ký lịch nhập kho.')).toBeInTheDocument();
  });
});
