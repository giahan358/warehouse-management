import { act, cleanup, render, screen, waitFor } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import axiosClient from '../api/axiosClient';
import App from '../App';
import { markSignedOut } from '../api/authToken';

vi.mock('../api/axiosClient', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, USE_MOCK: false };
});

const profile = {
  businessName: 'Doanh nghiệp',
  customerCode: 'CUST-TEST',
  servicePackage: 'STANDARD',
  usedM3: 0,
  capacityM3: 0,
  usedPercent: 0,
};

function response(data, meta = null) {
  return { data: { success: true, data, meta, message: 'Thành công' } };
}

function mockCustomerApi(role = 'CUSTOMER') {
  vi.spyOn(axiosClient, 'get').mockImplementation(async (path) => {
    if (path === '/rentals/me') return response({ status: 'ACTIVE', billing_mode: 'LEGACY', operational: true });
    if (path === '/auth/me') return response({ role, fullName: 'Tài khoản', email: 'customer@example.com', customerCode: 'CUST-TEST' });
    if (path === '/customers/me') return response(profile);
    if (path === '/service-plans/me') return response({ plan: { code: 'STANDARD', capacityM3: 100, contractMonths: 12 }, startDate: null, endDate: null });
    if (path === '/dashboard/customer') return response({
      usedM3: 0,
      capacityM3: 0,
      usedPercent: 0,
      totalOnHand: 0,
      totalAvailable: 0,
      totalAllocated: 0,
      skuCount: 0,
      activeInboundCount: 0,
      provisionalFeeThisPeriod: 0,
      unpaidInvoiceCount: 0,
    });
    if (path === '/dashboard/customer/operations' || path === '/inventory/me'
      || path === '/inbound-receipts' || path === '/outbound-orders'
      || path === '/products' || path === '/invoices/me' || path === '/cod/me') {
      return response({ content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 });
    }
    if (path === '/inbound-receipts/status-counts') return response({ all: 0, scheduled: 0, receiving: 0, confirmed: 0, cancelled: 0 });
    if (path === '/outbound-orders/status-counts') return response({ pending: 0, preparing: 0, packed: 0, inDelivery: 0, delivered: 0, returned: 0, cancelled: 0 });
    if (path === '/invoices/me/current') return response({ invoice: null, daysLeft: null, amountDue: null });
    throw new Error(`Unexpected API request: ${path}`);
  });
}

afterEach(() => {
  cleanup();
  sessionStorage.clear();
  localStorage.clear();
  vi.restoreAllMocks();
});

describe('customer portal routes', () => {
  it('removes the customer screen immediately when this browser signs out', async () => {
    mockCustomerApi();
    window.history.replaceState({}, '', '/customer/products');
    render(<App />);
    expect(await screen.findByRole('heading', { name: 'Danh mục & Thông tin sản phẩm' })).toBeInTheDocument();
    act(() => markSignedOut());
    await waitFor(() => expect(window.location.pathname).toBe('/customer/login'));
    expect(screen.queryByRole('heading', { name: 'Danh mục & Thông tin sản phẩm' })).not.toBeInTheDocument();
  });

  it.each([500, undefined])('redirects a browser without a token when identity fails with %s', async (status) => {
    vi.spyOn(axiosClient, 'get').mockImplementation(async path => {
      if (path === '/service-plans') return response([]);
      throw { response: status ? { status } : undefined, message: 'An unexpected error occurred' };
    });
    const post = vi.spyOn(axiosClient, 'post');
    window.history.replaceState({}, '', '/customer/invoices');
    render(<App />);
    await waitFor(() => expect(window.location.pathname).toBe('/'));
    expect(post).not.toHaveBeenCalled();
  });

  it('keeps the retry screen and token when identity has a server error in an existing session', async () => {
    sessionStorage.setItem('warehouse_access_token', 'existing-session');
    vi.spyOn(axiosClient, 'get').mockRejectedValue({ response: { status: 500 }, message: 'Server error' });
    window.history.replaceState({}, '', '/customer/invoices');
    render(<App />);
    expect(await screen.findByText('Không thể xác thực tài khoản')).toBeInTheDocument();
    expect(window.location.pathname).toBe('/customer/invoices');
    expect(sessionStorage.getItem('warehouse_access_token')).toBe('existing-session');
  });

  it('redirects an unauthenticated copied Customer URL to the landing page without revoking sessions', async () => {
    vi.spyOn(axiosClient, 'get').mockImplementation(async path => {
      if (path === '/service-plans') return response([]);
      throw { response: { status: 401, data: { error: { message: 'Chưa đăng nhập' } } } };
    });
    const post = vi.spyOn(axiosClient, 'post');
    window.history.replaceState({}, '', '/customer/inbound');
    render(<App />);
    await waitFor(() => expect(window.location.pathname).toBe('/'));
    expect(await screen.findByRole('heading', { name: 'Chọn không gian phù hợp với bạn' })).toBeInTheDocument();
    expect(post).not.toHaveBeenCalled();
  });

  it.each([
    ['/customer/overview', 'Tổng quan & Tồn kho của tôi'],
    ['/customer/inbound', 'Đăng ký & Lịch nhập kho'],
    ['/customer/outbound', 'Yêu cầu xuất kho & Giao hàng'],
    ['/customer/products', 'Danh mục & Thông tin sản phẩm'],
    ['/customer/invoices', 'Hóa đơn dịch vụ kho'],
    ['/customer/profile', 'Hồ sơ Doanh nghiệp & Tài khoản'],
  ])('renders %s with API-backed data', async (path, title) => {
    mockCustomerApi();
    window.history.replaceState({}, '', path);

    render(<App />);

    expect(await screen.findByRole('heading', { name: title })).toBeInTheDocument();
    expect(axiosClient.get).toHaveBeenCalledWith('/auth/me');
    await waitFor(() => expect(axiosClient.get).toHaveBeenCalledWith('/customers/me'));
    expect(screen.getAllByText('CUST-TEST').length).toBeGreaterThan(0);
  });

  it('blocks non-customer roles from customer pages', async () => {
    mockCustomerApi('WAREHOUSE_STAFF');
    window.history.replaceState({}, '', '/customer/overview');

    render(<App />);

    expect(await screen.findByText('Không có quyền truy cập')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Tổng quan & Tồn kho của tôi' })).not.toBeInTheDocument();
  });

  it('renders the internal login page at /login, separate from the customer portal', async () => {
    window.history.replaceState({}, '', '/login');

    render(<App />);

    expect(await screen.findByRole('heading', { name: 'Cổng Đăng Nhập Nội Bộ' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Tổng quan & Tồn kho của tôi' })).not.toBeInTheDocument();
  });
});
