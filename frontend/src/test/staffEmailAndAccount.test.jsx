import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import UserCreateModal from '../components/forms/UserCreateModal';
import StaffOutboundPage from '../pages/outbound/StaffOutboundPage';
import userApi from '../api/userApi';
import metaApi from '../api/metaApi';
import servicePlanApi from '../api/servicePlanApi';
import outboundApi from '../api/outboundApi';
import * as internalApi from '../api/internalApi';

afterEach(() => { cleanup(); vi.restoreAllMocks(); });

it('creates a staff account with an email outside the old company domain', async () => {
  vi.spyOn(metaApi, 'getOptions').mockResolvedValue({ servicePackages: [] });
  vi.spyOn(servicePlanApi, 'getAll').mockResolvedValue([]);
  const create = vi.spyOn(userApi, 'create').mockResolvedValue({ email: 'staff1@example.com' });
  render(<UserCreateModal open onClose={vi.fn()} />);
  fireEvent.click(screen.getByRole('button', { name: /Nhân viên kho Vận hành kho/ }));
  const dialog = screen.getByRole('dialog');
  await within(dialog).findByLabelText('Họ và tên nhân sự');
  for (const [label, value] of [
    ['Họ và tên nhân sự', 'Nhân viên Test'], ['Email nhân sự', 'staff1@example.com'],
    ['Mật khẩu khởi tạo', 'Password123!'], ['Xác nhận mật khẩu', 'Password123!'],
  ]) fireEvent.change(within(dialog).getByLabelText(label), { target: { value } });
  fireEvent.click(within(dialog).getByRole('button', { name: /Xác nhận tạo tài khoản/ }));
  await waitFor(() => expect(create).toHaveBeenCalledWith(expect.objectContaining({
    email: 'staff1@example.com', role: 'STAFF',
  })));
});

it('lets staff send an email from the delivery tracking table', async () => {
  vi.spyOn(metaApi, 'getOptions').mockResolvedValue({ carriers: [] });
  vi.spyOn(outboundApi, 'getFulfillment').mockResolvedValue({
    orders: [{ id: 'OUT-21', orderId: 21, status: 'IN_DELIVERY', customer: 'Khách hàng' }],
    summary: { pending: 0, preparing: 0, ready: 0, delivering: 1 },
  });
  const send = vi.spyOn(internalApi, 'sendOutbound').mockResolvedValue({ status: 'SENT' });
  render(<StaffOutboundPage />);
  await screen.findAllByText('OUT-21');
  const tables = screen.getAllByRole('table');
  fireEvent.click(within(tables.at(-1)).getByRole('button', { name: 'Gửi lại email' }));
  await waitFor(() => expect(send).toHaveBeenCalledWith(21));
});
