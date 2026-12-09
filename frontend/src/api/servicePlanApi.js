import client, { USE_MOCK, mockResolve } from './axiosClient'
import { unwrapApi } from './apiResponse'
import { customerPortalMock } from '../mocks/customerPortalData'

const mockPlans = [
  { code: 'STANDARD', capacityM3: 100 },
  { code: 'PRO', capacityM3: 500 },
  { code: 'ENTERPRISE', capacityM3: 1000 },
].map(plan => ({ ...plan, contractMonths: 12,
  monthlyFee: { tariffId: null, name: `Thuê kho ${plan.code}`, unit: 'tháng', unitPrice: plan.capacityM3 * 50000 },
  inboundFee: null, outboundFee: null,
  description: 'Thuê dung tích theo gói, trả trước từng kỳ; đã bao gồm xử lý nhập/xuất tiêu chuẩn. Chưa gồm VAT và vận chuyển.' }))

export const getAll = async () => USE_MOCK ? mockResolve(mockPlans) : unwrapApi(await client.get('/service-plans'))
export const getMine = async () => USE_MOCK
  ? mockResolve({ plan: mockPlans.find(plan => plan.code === customerPortalMock.profile.servicePackage),
    startDate: customerPortalMock.profile.contractStartDate ?? null, endDate: customerPortalMock.profile.contractEndDate ?? null })
  : unwrapApi(await client.get('/service-plans/me'))

export const forBilling = async (customerId, date) => unwrapApi(await client.get(`/service-plans/billing/${customerId}`, { params: { date } }))

export default { getAll, getMine, forBilling }
