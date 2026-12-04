import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { message } from 'antd';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';
import UserCreateModal from '../components/forms/UserCreateModal';
import StaffOutboundPage from '../pages/outbound/StaffOutboundPage';
import userApi from '../api/userApi';
import metaApi from '../api/metaApi';
import servicePlanApi from '../api/servicePlanApi';
import outboundApi from '../api/outboundApi';
import * as internalApi from '../api/internalApi';

beforeEach(() => {
  // These tests assert notifications without mounting Ant Design's detached roots.
  vi.spyOn(message, 'success').mockImplementation(() => {});
  vi.spyOn(message, 'error').mockImplementation(() => {});
});

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

it('creates a staff account with an email outside the old company domain', async () => {
  const user = userEvent.setup();
  vi.spyOn(metaApi, 'getOptions').mockResolvedValue({ servicePackages: [] });
  vi.spyOn(servicePlanApi, 'getAll').mockResolvedValue([]);
  const createdAccount = { email: 'staff1@example.com' };
  const create = vi.spyOn(userApi, 'create').mockResolvedValue(createdAccount);
  const onCreated = vi.fn();
  const onClose = vi.fn();
  render(<UserCreateModal open onClose={onClose} onCreated={onCreated} />);
  await user.click(screen.getByRole('button', { name: /Nhân viên kho Vận hành kho/ }));
  const dialog = screen.getByRole('dialog');
  await within(dialog).findByLabelText('Họ và tên nhân sự');
  for (const [label, value] of [
    ['Họ và tên nhân sự', 'Nhân viên Test'], ['Email nhân sự', 'staff1@example.com'],
    ['Mật khẩu khởi tạo', 'Password123!'], ['Xác nhận mật khẩu', 'Password123!'],
  ]) fireEvent.change(within(dialog).getByLabelText(label), { target: { value } });
  const submit = within(dialog).getByRole('button', { name: /Xác nhận tạo tài khoản/ });
  await user.click(submit);
  await waitFor(() => {
    expect(create).toHaveBeenCalledWith(expect.objectContaining({
      email: 'staff1@example.com', role: 'STAFF',
    }));
    expect(onCreated).toHaveBeenCalledWith(createdAccount);
    expect(onClose).toHaveBeenCalledTimes(1);
    expect(message.success).toHaveBeenCalledWith('Đã tạo tài khoản nhân viên kho staff1@example.com');
    expect(submit).not.toHaveClass('ant-btn-loading');
  });
  expect(message.error).not.toHaveBeenCalled();
});

it('lets staff send an email from the delivery tracking table', async () => {
  const user = userEvent.setup();
  vi.spyOn(metaApi, 'getOptions').mockResolvedValue({ carriers: [] });
  const loadOrders = vi.spyOn(outboundApi, 'getFulfillment').mockResolvedValue({
    orders: [{ id: 'OUT-21', orderId: 21, status: 'IN_DELIVERY', customer: 'Khách hàng' }],
    summary: { pending: 0, preparing: 0, ready: 0, delivering: 1 },
  });
  let resolveSend;
  const pendingSend = new Promise((resolve) => { resolveSend = resolve; });
  const send = vi.spyOn(internalApi, 'sendOutbound').mockReturnValue(pendingSend);
  render(<StaffOutboundPage />);
  await screen.findAllByText('OUT-21');
  const tables = screen.getAllByRole('table');
  const sendButton = within(tables.at(-1)).getByRole('button', { name: 'Gửi lại email' });
  await user.click(sendButton);
  await waitFor(() => {
    expect(send).toHaveBeenCalledWith(21);
    expect(sendButton).toHaveClass('ant-btn-loading');
  });
  expect(message.success).not.toHaveBeenCalled();

  // Finish the API, notification, list reload and loading-state update before cleanup.
  await act(async () => { resolveSend({ status: 'SENT' }); });
  await waitFor(() => {
    expect(message.success).toHaveBeenCalledWith('Đã xử lý gửi email');
    expect(loadOrders).toHaveBeenCalledTimes(2);
    expect(sendButton).not.toHaveClass('ant-btn-loading');
  });
  expect(message.error).not.toHaveBeenCalled();
});
