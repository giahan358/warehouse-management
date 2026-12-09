import { expect, it, vi } from 'vitest'
import servicePlanApi from './servicePlanApi'

vi.mock('./axiosClient', async (importOriginal) => ({
  ...await importOriginal(), USE_MOCK: true, mockResolve: async value => value,
}))

it('uses 50,000 VND per cubic metre for the monthly package prices in preview mode', async () => {
  const plans = await servicePlanApi.getAll()
  expect(plans.map(plan => plan.capacityM3)).toEqual([100, 500, 1000])
  expect(plans.map(plan => plan.monthlyFee.unitPrice)).toEqual([5000000, 25000000, 50000000])
  for (const plan of plans) {
    expect(plan.monthlyFee.unitPrice / plan.capacityM3).toBe(50000)
    expect(plan.monthlyFee.unit).toBe('tháng')
  }
})
