import { cleanup, render, screen } from '@testing-library/react';
import { createElement } from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import axiosClient, { USE_MOCK } from '../api/axiosClient';
import authApi from '../api/authApi';
import { customerApi } from '../api/customerPortalApi';
import { customerPortalMock, resetCustomerPortalMock } from '../mocks/customerPortalData';
import App from '../App';

afterEach(() => {
  cleanup();
  resetCustomerPortalMock();
  localStorage.clear();
  vi.restoreAllMocks();
});

describe('customer portal mock API', () => {
  it('accepts the updated demo email and password', async () => {
    await expect(authApi.login('customer@example.com', 'Customer@123')).resolves.toMatchObject({
      email: 'customer@example.com',
      role: 'CUSTOMER',
    });
    await expect(authApi.login('lan.nguyen@anphattech.vn', 'Customer@123')).rejects.toMatchObject({
      code: 'INVALID_CREDENTIALS',
    });
  });

  it('uses the logged-in customer for identity and does not call the backend', async () => {
    expect(USE_MOCK).toBe(true);
    const getSpy = vi.spyOn(axiosClient, 'get');
    localStorage.setItem('logistorage_user', JSON.stringify({
      id: 'USR-CUS-108', name: 'Nguyễn Hoàng Lan', email: 'customer@example.com', role: 'CUSTOMER', org: 'An Phát Tech Corp',
    }));

    await expect(customerApi.getIdentity()).resolves.toMatchObject({
      role: 'CUSTOMER', fullName: 'Nguyễn Hoàng Lan', customerCode: 'CUST-AP-0108',
    });
    expect(getSpy).not.toHaveBeenCalled();
  });

  it('renders the customer overview using mock identity, inventory, and operations', async () => {
    localStorage.setItem('logistorage_user', JSON.stringify({
      id: 'USR-CUS-108', name: 'Nguyễn Hoàng Lan', email: 'customer@example.com', role: 'CUSTOMER', org: 'An Phát Tech Corp',
    }));
    window.history.replaceState({}, '', '/customer/overview');

    render(createElement(App));

    expect(await screen.findByRole('heading', { name: 'Tổng quan & Tồn kho của tôi' })).toBeInTheDocument();
    expect(await screen.findByText('SKU-AP-9901')).toBeInTheDocument();
    expect(screen.getAllByText('CUST-AP-0108').length).toBeGreaterThan(0);
  });

  it('returns filtered page data and complete pagination metadata', async () => {
    const result = await customerApi.products.getList({ page: 0, size: 2, category: 'ELECTRONIC', keyword: 'SKU-AP' });

    expect(result.items).toHaveLength(2);
    expect(result.items.map((item) => item.sku)).toEqual(['SKU-AP-9901', 'SKU-AP-4412']);
    expect(result.meta).toEqual({ page: 0, size: 2, totalElements: 3, totalPages: 2 });
  });

  it('keeps inbound create, detail, update, and cancellation changes consistent', async () => {
    const receipt = await customerApi.inbound.create({
      expectedAt: '2026-11-25T09:30:00', timeSlot: 'MORNING', vehiclePlate: '51A-123.45',
      items: [{ productId: 501, expectedQuantity: 5 }],
    });
    await customerApi.inbound.update(receipt.id, { expectedAt: '2026-11-26T10:00:00', timeSlot: 'AFTERNOON', vehiclePlate: '51B-456.78' });
    const detail = await customerApi.inbound.getById(receipt.id);

    expect(detail).toMatchObject({ status: 'SCHEDULED', expectedAt: '2026-11-26T10:00:00', declaredTotal: 5 });
    await customerApi.inbound.cancel(receipt.id);
    await expect(customerApi.inbound.getById(receipt.id)).resolves.toMatchObject({ status: 'CANCELLED' });
    expect((await customerApi.inbound.getStatusCounts()).all).toBe(4);
  });

  it('updates available stock on outbound creation and restores it on cancellation', async () => {
    const availableBefore = customerPortalMock.products.find((product) => product.id === 501).available;
    const order = await customerApi.outbound.create({
      recipientName: 'Khách nhận hàng', recipientPhone: '0900000000', deliveryAddress: 'TP. Hồ Chí Minh',
      paymentMethod: 'COD', codAmount: 250000,
      items: [{ productId: 501, quantityRequested: 3 }],
    });
    expect(customerPortalMock.products.find((product) => product.id === 501)).toMatchObject({ available: availableBefore - 3, allocated: 1203 });
    await expect(customerApi.outbound.getMyCodOrders({ page: 0, size: 10 })).resolves.toMatchObject({
      items: expect.arrayContaining([expect.objectContaining({ orderId: order.id, offsetTotal: 0, remainingAmount: 250000 })]),
    });

    await customerApi.outbound.cancel(order.id);
    expect(customerPortalMock.products.find((product) => product.id === 501).available).toBe(availableBefore);
  });

  it('keeps product catalog and business profile edits in mock state', async () => {
    const product = await customerApi.products.create({
      sku: 'SKU-AP-NEW', name: 'Sản phẩm mới', category: 'OTHER', unit: 'Cái', lengthCm: 10, widthCm: 10, heightCm: 10,
    });
    await customerApi.products.updateStatus(product.id, 'HIDDEN');
    await customerApi.profile.update({ businessName: 'An Phát Tech cập nhật', phone: '0900000000' });

    await expect(customerApi.products.getById(product.id)).resolves.toMatchObject({ status: 'HIDDEN', volumeM3: 0.001 });
    await expect(customerApi.profile.get()).resolves.toMatchObject({ businessName: 'An Phát Tech cập nhật', phone: '0900000000' });
  });

  it('simulates invoice payment without returning an external redirect URL', async () => {
    const result = await customerApi.invoices.createVnpayPayment(901);

    expect(result).toMatchObject({ mock: true, invoice: { id: 901, status: 'PAID' } });
    expect(result.paymentUrl).toBeUndefined();
    await expect(customerApi.invoices.getCurrent()).resolves.toMatchObject({ invoice: null, amountDue: null });
  });
});
