import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { customerApi } from '../api/customerPortalApi';
import CustomerOutboundPage from '../pages/outbound/CustomerOutboundPage';

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('Customer outbound requests', () => {
  it('submits self-pickup without delivery address or payment details', async () => {
    const user = userEvent.setup();
    vi.spyOn(customerApi.outbound, 'getList').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
    vi.spyOn(customerApi.outbound, 'getStatusCounts').mockResolvedValue({});
    vi.spyOn(customerApi.outbound, 'getMyCodOrders').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
    vi.spyOn(customerApi.inventory, 'getList').mockResolvedValue({
      items: [{ productId: 7, sku: 'SKU-7', productName: 'Hàng mẫu', available: 10 }],
      meta: { totalElements: 1 },
    });
    const createOrder = vi.spyOn(customerApi.outbound, 'create').mockResolvedValue({ id: 52 });

    render(<CustomerOutboundPage />);
    await user.click(await screen.findByRole('button', { name: /Tạo đơn xuất kho/i }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByLabelText('Tên người nhận'));
    await user.paste('Nguyen Van A');
    await user.click(within(dialog).getByLabelText('Số điện thoại'));
    await user.paste('0900000000');

    const productSelect = within(dialog).getAllByRole('combobox').find((input) => input.id.endsWith('productId'));
    await user.click(productSelect);
    await user.click(await screen.findByText(/SKU-7 · Hàng mẫu/));
    await user.type(within(dialog).getByPlaceholderText('Số lượng xuất'), '2');

    const carrierSelect = within(dialog).getByRole('combobox', { name: 'Đơn vị vận chuyển' });
    await user.click(carrierSelect);
    await user.click(await screen.findByText('Nhận tại kho'));

    expect(within(dialog).getByLabelText('Địa chỉ giao hàng')).toBeDisabled();
    expect(within(dialog).getByLabelText('Phương thức thanh toán')).toBeDisabled();
    await user.click(within(dialog).getByRole('button', { name: 'Gửi yêu cầu' }));

    await waitFor(() => expect(createOrder).toHaveBeenCalledWith({
      recipientName: 'Nguyen Van A',
      recipientPhone: '0900000000',
      deliveryAddress: undefined,
      carrier: 'SELF_PICKUP',
      paymentMethod: undefined,
      codAmount: 0,
      note: undefined,
      items: [{ productId: 7, quantityRequested: 2 }],
    }));
    expect(await screen.findByText('Đã gửi yêu cầu xuất kho.')).toBeInTheDocument();
  }, 10000); // This full Ant Design form flow needs extra headroom on CI runners.
});
