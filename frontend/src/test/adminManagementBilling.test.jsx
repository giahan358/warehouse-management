import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import invoiceApi from '../api/invoiceApi';
import paymentApi from '../api/paymentApi';
import servicePlanApi from '../api/servicePlanApi';
import metaApi from '../api/metaApi';
import userApi from '../api/userApi';
import UserCreateModal from '../components/forms/UserCreateModal';
import CustomerListPage from '../pages/customers/CustomerListPage';
import InvoiceListPage from '../pages/invoices/InvoiceListPage';

const customerApiMock = vi.hoisted(() => ({
  getAll: vi.fn(),
  create: vi.fn(),
}));

vi.mock('../api/customerApi', () => ({
  default: customerApiMock,
}));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  vi.clearAllMocks();
});

describe('Admin customer management and billing', () => {
  it('creates a Customer account and business profile together from account management', async () => {
    const user = userEvent.setup();
    vi.spyOn(servicePlanApi, 'getAll').mockResolvedValue([
      { code: 'STANDARD', capacityM3: 100 },
      { code: 'PRO', capacityM3: 500 },
      { code: 'ENTERPRISE', capacityM3: 1000 },
    ]);
    vi.spyOn(metaApi, 'getOptions').mockResolvedValue({ servicePackages: ['STANDARD', 'PRO', 'ENTERPRISE'] });
    const account = { id: 5, email: 'customer@example.com', role: 'CUSTOMER', org: 'Công ty thử' };
    const createAccount = vi.spyOn(userApi, 'create').mockResolvedValue(account);
    const onCreated = vi.fn();
    render(<UserCreateModal open onClose={vi.fn()} onCreated={onCreated} />);
    const dialog = await screen.findByRole('dialog');
    for (const [label, value] of [
      ['Người đại diện liên hệ', 'Nguyen Van A'],
      ['Email đăng nhập', 'customer@example.com'],
      ['Mật khẩu khởi tạo', 'Customer123'],
      ['Tên doanh nghiệp / Đơn vị', 'Công ty thử'],
      ['Mã số thuế (MST)', '0312345678'],
      ['Số điện thoại Hotline', '0900000000'],
      ['Địa chỉ trụ sở / Xuất hóa đơn VAT', 'Hà Nội'],
    ]) {
      await user.click(within(dialog).getByLabelText(label));
      await user.paste(value);
    }
    await user.click(within(dialog).getByLabelText('Gói dịch vụ hợp đồng'));
    await user.click(await screen.findByText('STANDARD', { selector: '.ant-select-item-option-content' }));
    await user.click(within(dialog).getByRole('button', { name: /Tạo tài khoản & hồ sơ/ }));
    await waitFor(() => expect(createAccount).toHaveBeenCalledWith(expect.objectContaining({
      role: 'CUSTOMER', email: 'customer@example.com', fullName: 'Nguyen Van A',
      password: 'Customer123', businessName: 'Công ty thử', taxCode: '0312345678',
      phone: '0900000000', address: 'Hà Nội', servicePackage: 'STANDARD',
    })));
    await waitFor(() => expect(onCreated).toHaveBeenCalledWith(account));
    expect(customerApiMock.create).not.toHaveBeenCalled();
  }, 20000);

  it('shows customer profiles without a separate creation action', async () => {
    customerApiMock.getAll.mockResolvedValue([{ id: 5, code: 'CUST-5', name: 'Công ty thử',
      plan: 'STANDARD', capacity: 100, sku: 0, units: 0, account: 'ACTIVE', fee: 'PAID' }]);
    render(<MemoryRouter><CustomerListPage /></MemoryRouter>);
    expect(await screen.findByText('CUST-5')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Tạo hồ sơ khách hàng' })).not.toBeInTheDocument();
  });
  it('shows invoice payment statuses returned by the API', async () => {
    vi.spyOn(invoiceApi, 'getAll').mockResolvedValue([
      { id: 'INV-PAID-1', customer: 'Công ty đã trả', tax: '0311111111', total: 100000, status: 'PAID' },
      { id: 'INV-OVERDUE-1', customer: 'Công ty quá hạn', tax: '0322222222', total: 200000, status: 'OVERDUE' },
    ]);
    vi.spyOn(invoiceApi, 'getSummary').mockResolvedValue({});
    vi.spyOn(paymentApi, 'getPayments').mockResolvedValue({ items: [] });

    render(<MemoryRouter><InvoiceListPage /></MemoryRouter>);

    const paidRow = await screen.findByText('INV-PAID-1');
    const overdueRow = screen.getByText('INV-OVERDUE-1');
    expect(within(paidRow.closest('tr')).getByText('Đã thanh toán')).toBeInTheDocument();
    expect(within(overdueRow.closest('tr')).getByText('Quá hạn thanh toán')).toBeInTheDocument();
  });
});
