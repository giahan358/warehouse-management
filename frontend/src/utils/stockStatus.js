export const LOW_STOCK_THRESHOLD = 100

export const getAvailable = (r) => r.available == null
  ? Number(r.onHand ?? 0) - Number(r.allocated ?? 0) : Number(r.available)

// Prefer the backend classification, shared by Admin, Staff and Customer.
export function getStockStatus(r) {
  const status = r.stockStatus ?? r.status
  if (status === 'OUT_OF_STOCK') return 'OUT'
  if (status === 'NEAR_EXPIRY') return 'EXPIRING'
  if (['OUT', 'LOW', 'SAFE', 'EXPIRING'].includes(status)) return status
  const available = getAvailable(r)
  if (available <= 0) return 'OUT'
  if (r.expiryDate) {
    const expiry = new Date(`${String(r.expiryDate).slice(0, 10)}T00:00:00`)
    const threshold = new Date()
    threshold.setHours(0, 0, 0, 0)
    threshold.setDate(threshold.getDate() + 20)
    if (!Number.isNaN(expiry.getTime()) && expiry <= threshold) return 'EXPIRING'
  }
  return available <= LOW_STOCK_THRESHOLD ? 'LOW' : 'SAFE'
}
