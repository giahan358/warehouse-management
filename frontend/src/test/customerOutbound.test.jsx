import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { message, Modal } from 'antd';
import { customerApi } from '../api/customerPortalApi';
import CustomerOutboundPage from '../pages/outbound/CustomerOutboundPage';

afterEach(async () => {
  // Ant Design's static messages/modals own React roots outside the rendered page.
  // Dispose them and finish queued React work before Vitest tears down jsdom.
  await act(async () => {
    cleanup();
    message.destroy();
    Modal.destroyAll();
    await new Promise(resolve => setTimeout(resolve, 0));
  });
  vi.restoreAllMocks();
});

describe('Customer outbound requests', () => {
  it('submits self-pickup without delivery address or payment details', async () => {
    const user = userEvent.setup();
    vi.spyOn(customerApi.profile, 'get').mockResolvedValue(null);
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
    fireEvent.change(within(dialog).getByPlaceholderText('Số lượng xuất'), { target: { value: '2' } });

    const carrierSelect = within(dialog).getByRole('combobox', { name: 'Đơn vị vận chuyển' });
    await user.click(carrierSelect);
    await user.click(await screen.findByText('Nhận tại kho', { selector: '.ant-select-item-option-content' }));

    expect(within(dialog).queryByLabelText('Địa chỉ giao hàng')).not.toBeInTheDocument();
    expect(within(dialog).queryByLabelText('Thu tiền hàng')).not.toBeInTheDocument();
    await waitFor(() => expect(within(dialog).getByRole('button', { name: /Gửi yêu cầu/ })).toBeEnabled());
    await user.click(within(dialog).getByRole('button', { name: /Gửi yêu cầu/ }));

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
  }, 20000); // Match the other complete Ant Design form flows under parallel CI load.

  it('prefills recipient details from the current profile and permits edits for another recipient', async () => {
    mockEmptyOutboundPage();
    vi.spyOn(customerApi.profile, 'get').mockResolvedValue({
      legalRepresentative: 'Nguyễn Văn An', businessName: 'Cửa hàng An Phát',
      phone: '0901111222', address: '10 Nguyễn Trãi, TP.HCM',
    });
    const user = userEvent.setup();
    render(<CustomerOutboundPage />);
    await user.click(screen.getByRole('button', { name: /Tạo đơn xuất kho/i }));
    const dialog = within(await screen.findByRole('dialog'));
    await waitFor(() => expect(dialog.getByLabelText('Tên người nhận')).toHaveValue('Nguyễn Văn An'));
    expect(dialog.getByLabelText('Số điện thoại')).toHaveValue('0901111222');
    expect(dialog.getByLabelText('Địa chỉ giao hàng')).toHaveValue('10 Nguyễn Trãi, TP.HCM');
    await user.clear(dialog.getByLabelText('Tên người nhận'));
    await user.click(dialog.getByLabelText('Tên người nhận'));
    await user.paste('Người nhận khác');
    expect(dialog.getByLabelText('Tên người nhận')).toHaveValue('Người nhận khác');
  }, 20000);

  it('does not overwrite a typed recipient when the profile arrives late', async () => {
    mockEmptyOutboundPage();
    let resolveProfile;
    vi.spyOn(customerApi.profile, 'get').mockImplementation(() => new Promise(resolve => { resolveProfile = resolve; }));
    const user = userEvent.setup();
    render(<CustomerOutboundPage />);
    await user.click(screen.getByRole('button', { name: /Tạo đơn xuất kho/i }));
    const dialog = within(await screen.findByRole('dialog'));
    await user.click(dialog.getByLabelText('Tên người nhận'));
    await user.paste('Người nhận riêng');
    await act(async () => {
      resolveProfile({ legalRepresentative: 'Tên trong hồ sơ', phone: '0901111222', address: 'Địa chỉ hồ sơ' });
    });
    await waitFor(() => expect(dialog.getByLabelText('Số điện thoại')).toHaveValue('0901111222'));
    expect(dialog.getByLabelText('Tên người nhận')).toHaveValue('Người nhận riêng');
  }, 20000);
});

function mockEmptyOutboundPage() {
  vi.spyOn(customerApi.outbound, 'getList').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
  vi.spyOn(customerApi.outbound, 'getStatusCounts').mockResolvedValue({});
  vi.spyOn(customerApi.outbound, 'getMyCodOrders').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
  vi.spyOn(customerApi.inventory, 'getList').mockResolvedValue({ items: [], meta: { totalElements: 0 } });
}
