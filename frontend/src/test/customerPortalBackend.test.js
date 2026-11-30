import { afterEach, describe, expect, it, vi } from 'vitest'
import axiosClient, { USE_MOCK } from '../api/axiosClient'
import authApi from '../api/authApi'
import { customerApi } from '../api/customerPortalApi'

vi.mock('../api/axiosClient', async (importOriginal) => {
  const actual = await importOriginal()
  return { ...actual, USE_MOCK: false }
})

const response = (data) => ({ data: { success: true, data, meta: null, message: 'Thành công' } })

afterEach(() => {
  localStorage.clear()
  sessionStorage.clear()
  vi.restoreAllMocks()
})

describe('customer portal uses Backend APIs', () => {
  it('keeps mock mode disabled', () => {
    expect(USE_MOCK).toBe(false)
  })

  it('authenticates through the Backend and stores the access token', async () => {
    vi.spyOn(axiosClient, 'post').mockResolvedValue(response({
      accessToken: 'test-access-token',
      user: { id: 8, fullName: 'Khách hàng thử', email: 'customer@example.com', role: 'CUSTOMER' },
    }))

    await expect(authApi.login(' customer@example.com ', 'secret')).resolves.toMatchObject({
      id: 8,
      name: 'Khách hàng thử',
      email: 'customer@example.com',
      role: 'CUSTOMER',
    })
    expect(axiosClient.post).toHaveBeenCalledWith('/auth/login', { email: 'customer@example.com', password: 'secret' })
    expect(sessionStorage.getItem('warehouse_access_token')).toBe('test-access-token')
  })

  it('creates the signed-in customer’s business profile through its own endpoint', async () => {
    const payload = { businessName: 'Doanh nghiệp thử', phone: '0900000000', address: 'TP. Hồ Chí Minh' }
    vi.spyOn(axiosClient, 'post').mockResolvedValue(response({ customerCode: 'CUST-TEST', ...payload }))

    await expect(customerApi.profile.create(payload)).resolves.toMatchObject({ customerCode: 'CUST-TEST' })
    expect(axiosClient.post).toHaveBeenCalledWith('/customers/me', payload)
  })

  it('allows self-pickup outbound requests without address or payment fields', async () => {
    const payload = {
      recipientName: 'Khách tự nhận',
      recipientPhone: '0900000000',
      carrier: 'SELF_PICKUP',
      codAmount: 0,
      items: [{ productId: 7, quantityRequested: 1 }],
    }
    vi.spyOn(axiosClient, 'post').mockResolvedValue(response({ id: 12, carrier: 'SELF_PICKUP' }))

    await expect(customerApi.outbound.create(payload)).resolves.toMatchObject({ id: 12, carrier: 'SELF_PICKUP' })
    expect(axiosClient.post).toHaveBeenCalledWith('/outbound-orders', payload)
  })
})
