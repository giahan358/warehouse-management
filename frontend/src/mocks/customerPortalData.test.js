import { describe, expect, it } from 'vitest'
import { makeCustomerMockPage } from './customerPortalData'

describe('customer mock list pagination', () => {
  it('orders before pagination and breaks creation timestamp ties by ID without mutating source rows', () => {
    const rows = [
      { id: 1, createdAt: '2026-12-08T10:00:00' },
      { id: 2, createdAt: '2026-12-08T11:00:00' },
      { id: 3, createdAt: '2026-12-08T11:00:00' },
    ]
    expect(makeCustomerMockPage(rows, { size: 1 }).items[0].id).toBe(3)
    expect(makeCustomerMockPage(rows, { page: 1, size: 1 }).items[0].id).toBe(2)
    expect(rows.map(row => row.id)).toEqual([1, 2, 3])
  })
})
