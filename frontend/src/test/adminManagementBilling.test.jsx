import { cleanup, render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter } from 'react-router-dom';
import invoiceApi from '../api/invoiceApi';
import paymentApi from '../api/paymentApi';
import servicePlanApi from '../api/servicePlanApi';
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
});

describe('Admin customer management and billing', () => {
  it('creates a customer profile and displays the returned customer', async () => {
    const user = userEvent.setup();
    vi.spyOn(servicePlanApi, 'getAll').mockResolvedValue([
      { code: 'STANDARD', capacityM3: 100 },
      { code: 'PRO', capacityM3: 500 },
      { code: 'ENTERPRISE', capacityM3: 1500 },
    ]);
    customerApiMock.getAll.mockResolvedValue([]);
    const createCustomer = customerApiMock.create.mockResolvedValue({
      id: 5,
      code: 'CUST-5',
      name: 'Công ty thử',
      plan: 'STANDARD',
      tax: '0312345678',
      location: 'Hà Nội',
      rep: 'Nguyen Van A',
      phone: '0900000000',
      capacity: 100,
      sku: 0,
      units: 0,
      fee: 'PAID',
      account: 'ACTIVE',
    });

    render(<MemoryRouter><CustomerListPage /></MemoryRouter>);
    await user.click(screen.getAllByText('Tạo hồ sơ khách hàng')[0]);
    const dialog = await screen.findByRole('dialog');
    for (const [label, value] of [
      ['Mã Số Thuế (MST) Doanh Nghiệp', '0312345678'],
      ['Tên Doanh Nghiệp', 'Công ty thử'],
      ['Họ Tên Người Đại Diện Pháp Lý', 'Nguyen Van A'],
      ['Số Điện Thoại Trực Vận Hành', '0900000000'],
      ['Email tài khoản Customer / nhận hóa đơn', 'customer@example.com'],
      ['Địa chỉ doanh nghiệp', 'Hà Nội'],
    ]) {
      await user.click(within(dialog).getByLabelText(label));
      await user.paste(value);
    }
    await user.click(within(dialog).getByText(/Lưu & Tạo Hồ Sơ Khách Hàng/));

    await waitFor(() => expect(createCustomer).toHaveBeenCalledWith(expect.objectContaining({
      taxCode: '0312345678',
      name: 'Công ty thử',
      representative: 'Nguyen Van A',
      phone: '0900000000',
      email: 'customer@example.com',
      plan: 'STANDARD',
      capacity: 100,
      address: 'Hà Nội',
    })));
    expect(await screen.findByText('CUST-5')).toBeInTheDocument();
  }, 10000);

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
