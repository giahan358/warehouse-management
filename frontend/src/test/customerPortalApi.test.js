import { afterEach, describe, expect, it, vi } from 'vitest';
import axiosClient from '../api/axiosClient';
import { customerApi } from '../api/customerPortalApi';
import { toApiDateTime } from '../utils/customerDateTime';

vi.mock('../api/axiosClient', async (importOriginal) => {
  const actual = await importOriginal();
  return { ...actual, USE_MOCK: false };
});

const pageResponse = (content = [], page = 0, size = 10) => ({
  data: {
    success: true,
    data: { content, page, size, totalElements: content.length, totalPages: content.length ? 1 : 0 },
    meta: null,
    message: 'Thành công',
  },
});

const successResponse = (data = {}) => ({ data: { success: true, data, meta: null, message: 'Thành công' } });

afterEach(() => {
  vi.restoreAllMocks();
});

describe('customer portal API contract', () => {
  it('uses the customer auth, dashboard, and inventory endpoints', async () => {
    const get = vi.spyOn(axiosClient, 'get').mockResolvedValue(pageResponse());

    await customerApi.getIdentity();
    await customerApi.dashboard.getSummary();
    await customerApi.dashboard.getOperations({ page: 0, size: 5 });
    await customerApi.inventory.getSummary();
    await customerApi.inventory.getList({ page: 0, size: 5 });

    expect(get).toHaveBeenNthCalledWith(1, '/auth/me');
    expect(get).toHaveBeenNthCalledWith(2, '/dashboard/customer');
    expect(get).toHaveBeenNthCalledWith(3, '/dashboard/customer/operations', { params: { page: 0, size: 5 } });
    expect(get).toHaveBeenNthCalledWith(4, '/inventory/me/summary');
    expect(get).toHaveBeenNthCalledWith(5, '/inventory/me', { params: { page: 0, size: 5 } });
  });

  it('maps the backend PageResponse envelope to table data and pagination metadata', async () => {
    const records = [{ id: 21, sku: 'SKU-21' }];
    vi.spyOn(axiosClient, 'get').mockResolvedValue(pageResponse(records, 2, 10));

    await expect(customerApi.products.getList({ page: 2, size: 10 })).resolves.toEqual({
      items: records,
      meta: { page: 2, size: 10, totalElements: 1, totalPages: 1 },
    });
    expect(axiosClient.get).toHaveBeenCalledWith('/products', { params: { page: 2, size: 10 } });
  });

  it('rejects list responses that do not match the backend page structure', async () => {
    vi.spyOn(axiosClient, 'get').mockResolvedValue(successResponse([]));

    await expect(customerApi.inbound.getList({ page: 0, size: 10 }))
      .rejects.toThrow('Dữ liệu phân trang trả về không đúng định dạng.');
  });

  it('uses inbound receipt routes, mutation methods, and request DTO fields', async () => {
    const get = vi.spyOn(axiosClient, 'get').mockResolvedValue(pageResponse());
    const post = vi.spyOn(axiosClient, 'post').mockResolvedValue(successResponse());
    const put = vi.spyOn(axiosClient, 'put').mockResolvedValue(successResponse());
    const patch = vi.spyOn(axiosClient, 'patch').mockResolvedValue(successResponse());
    const remove = vi.spyOn(axiosClient, 'delete').mockResolvedValue(successResponse(null));
    const update = { expectedAt: '2026-11-22T09:30:00', timeSlot: 'MORNING' };
    const item = { productId: 7, expectedQuantity: 2 };

    await customerApi.inbound.getList({ page: 0, size: 10, keyword: 'ASN' });
    await customerApi.inbound.getStatusCounts();
    await customerApi.inbound.getById(4);
    await customerApi.inbound.create({ ...update, items: [item] });
    await customerApi.inbound.update(4, update);
    await customerApi.inbound.addItem(4, item);
    await customerApi.inbound.updateItem(4, 9, { expectedQuantity: 3 });
    await customerApi.inbound.removeItem(4, 9);
    await customerApi.inbound.cancel(4);
    await customerApi.inbound.getDiscrepancyReport(4);

    expect(get).toHaveBeenNthCalledWith(1, '/inbound-receipts', { params: { page: 0, size: 10, keyword: 'ASN' } });
    expect(get).toHaveBeenNthCalledWith(2, '/inbound-receipts/status-counts', { params: undefined });
    expect(get).toHaveBeenNthCalledWith(3, '/inbound-receipts/4');
    expect(get).toHaveBeenNthCalledWith(4, '/inbound-receipts/4/discrepancy-report');
    expect(post).toHaveBeenNthCalledWith(1, '/inbound-receipts', { ...update, items: [item] });
    expect(post).toHaveBeenNthCalledWith(2, '/inbound-receipts/4/items', item);
    expect(put).toHaveBeenNthCalledWith(1, '/inbound-receipts/4', update);
    expect(put).toHaveBeenNthCalledWith(2, '/inbound-receipts/4/items/9', { expectedQuantity: 3 });
    expect(remove).toHaveBeenCalledWith('/inbound-receipts/4/items/9');
    expect(patch).toHaveBeenCalledWith('/inbound-receipts/4/cancel', {});
  });

  it('sends outbound orders using backend DTO field names', async () => {
    const payload = {
      recipientName: 'Nguyen Van A',
      recipientPhone: '0900000000',
      deliveryAddress: 'Ha Noi',
      paymentMethod: 'COD',
      codAmount: 250000,
      items: [{ productId: 7, quantityRequested: 2 }],
    };
    vi.spyOn(axiosClient, 'post').mockResolvedValue(successResponse({ id: 8 }));

    await customerApi.outbound.create(payload);

    expect(axiosClient.post).toHaveBeenCalledWith('/outbound-orders', payload);
  });

  it('uses outbound, COD, and product update routes with backend field names', async () => {
    const get = vi.spyOn(axiosClient, 'get').mockResolvedValue(pageResponse());
    const put = vi.spyOn(axiosClient, 'put').mockResolvedValue(successResponse());
    const patch = vi.spyOn(axiosClient, 'patch').mockResolvedValue(successResponse());
    const productUpdate = { sku: 'SKU-21', name: 'Sản phẩm', unit: 'cái', lengthCm: 1, widthCm: 2, heightCm: 3 };

    await customerApi.outbound.getList({ page: 0, size: 10 });
    await customerApi.outbound.getStatusCounts();
    await customerApi.outbound.getById(8);
    await customerApi.outbound.cancel(8);
    await customerApi.outbound.getMyCodOrders({ page: 0, size: 10 });
    await customerApi.products.getById(21);
    await customerApi.products.update(21, productUpdate);
    await customerApi.products.updateStatus(21, 'HIDDEN');

    expect(get).toHaveBeenNthCalledWith(1, '/outbound-orders', { params: { page: 0, size: 10 } });
    expect(get).toHaveBeenNthCalledWith(2, '/outbound-orders/status-counts', { params: undefined });
    expect(get).toHaveBeenNthCalledWith(3, '/outbound-orders/8');
    expect(get).toHaveBeenNthCalledWith(4, '/cod/me', { params: { page: 0, size: 10 } });
    expect(get).toHaveBeenNthCalledWith(5, '/products/21');
    expect(put).toHaveBeenCalledWith('/products/21', productUpdate);
    expect(patch).toHaveBeenNthCalledWith(1, '/outbound-orders/8/cancel', {});
    expect(patch).toHaveBeenNthCalledWith(2, '/products/21/status', { status: 'HIDDEN' });
  });

  it('sends product dimensions to the product creation endpoint', async () => {
    const payload = {
      sku: 'SKU-21',
      name: 'Sản phẩm',
      unit: 'cái',
      lengthCm: 1,
      widthCm: 2,
      heightCm: 3,
    };
    vi.spyOn(axiosClient, 'post').mockResolvedValue(successResponse({ id: 21 }));

    await customerApi.products.create(payload);

    expect(axiosClient.post).toHaveBeenCalledWith('/products', payload);
  });

  it('uses customer invoice and profile endpoints', async () => {
    const get = vi.spyOn(axiosClient, 'get').mockResolvedValue(pageResponse());
    const post = vi.spyOn(axiosClient, 'post').mockResolvedValue(successResponse());
    const put = vi.spyOn(axiosClient, 'put').mockResolvedValue(successResponse());
    const profile = { businessName: 'Doanh nghiệp', phone: '0900000000', address: 'Hà Nội' };

    await customerApi.invoices.getList({ page: 0, size: 10, status: 'UNPAID' });
    await customerApi.invoices.getCurrent();
    await customerApi.invoices.getById(12);
    await customerApi.invoices.createVnpayPayment(12);
    await customerApi.profile.get();
    await customerApi.profile.update(profile);

    expect(get).toHaveBeenNthCalledWith(1, '/invoices/me', { params: { page: 0, size: 10, status: 'UNPAID' } });
    expect(get).toHaveBeenNthCalledWith(2, '/invoices/me/current');
    expect(get).toHaveBeenNthCalledWith(3, '/invoices/12');
    expect(get).toHaveBeenNthCalledWith(4, '/customers/me');
    expect(post).toHaveBeenCalledWith('/invoices/12/payments/vnpay');
    expect(put).toHaveBeenCalledWith('/customers/me', profile);
  });

  it('serializes datetime-local values as LocalDateTime without a timezone suffix', () => {
    expect(toApiDateTime('2026-11-22T09:30')).toBe('2026-11-22T09:30:00');
    expect(toApiDateTime('')).toBeUndefined();
    expect(toApiDateTime('invalid')).toBeUndefined();
  });
});
