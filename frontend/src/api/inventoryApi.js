import axiosClient from './internalClient'



import { unwrapApi, unwrapPage, toNumber } from './apiResponse'

const normalizeInventory = (row) => ({
  ...row,
  id: row.inventoryId,
  productId: row.productId,
  sku: row.sku ?? '—',
  name: row.productName ?? '—',
  owner: row.customerName ?? '—',
  ownerId: row.customerId,
  tag: row.category ?? '—',
  zone: row.zone ?? row.locationCode?.match(/^Z?([A-Z])/i)?.[1] ?? '—',
  bin: row.locationCode ?? '—',
  onHand: toNumber(row.onHand),
  allocated: toNumber(row.allocated),
  available: toNumber(row.available),
  unit: row.unit ?? '—',
  status: row.stockStatus === 'OUT_OF_STOCK' ? 'OUT' : row.stockStatus === 'NEAR_EXPIRY' ? 'EXPIRING' : row.stockStatus ?? (toNumber(row.onHand) === 0 ? 'OUT' : 'SAFE'),
  received: row.lastInboundAt ? new Date(row.lastInboundAt).toLocaleDateString('vi-VN') : '—',
  note: row.expiryDate ? `Hạn sử dụng: ${new Date(`${row.expiryDate}T00:00:00`).toLocaleDateString('vi-VN')}` : '',
  occupiedVolumeM3: row.occupiedVolumeM3 == null ? null : toNumber(row.occupiedVolumeM3),
})

async function getLiveInventory(params) {
  return unwrapPage(await axiosClient.get('/inventory', { params }))
}

export const getAll = async (params) => {
  
  const [productsResponse, inventoryResponse, customersResponse] = await Promise.all([
    axiosClient.get('/products', { params: { page: 0, size: 100, ...params } }),
    axiosClient.get('/inventory', { params: { page: 0, size: 100, ...params } }),
    axiosClient.get('/customers', { params: { page: 0, size: 100 } }),
  ])
  const products = unwrapPage(productsResponse).items
  const inventory = unwrapPage(inventoryResponse).items.map(normalizeInventory)
  const customers = unwrapPage(customersResponse).items
  const inventoryByProduct = new Map(inventory.map((row) => [row.productId, row]))
  const customerNames = new Map(customers.map((row) => [row.id, row.businessName]))
  return products.map((product) => {
    const stock = inventoryByProduct.get(product.id)
    const status = product.stockStatus === 'OUT_OF_STOCK' ? 'OUT' : product.stockStatus === 'NEAR_EXPIRY' ? 'EXPIRING' : product.stockStatus
    return {
      ...stock,
      id: stock?.id ?? product.id,
      inventoryId: stock?.inventoryId,
      productId: product.id,
      productStatus: product.status,
      sku: product.sku,
      name: product.name,
      tag: product.category ?? '—',
      owner: stock?.owner ?? customerNames.get(product.customerId) ?? '—',
      ownerId: product.customerId,
      bin: stock?.bin ?? '—',
      zone: stock?.zone ?? '—',
      onHand: toNumber(product.onHand),
      allocated: toNumber(product.allocated),
      available: toNumber(product.available),
      unit: product.unit ?? '—',
      status,
      received: stock?.received ?? '—',
      note: stock?.note ?? '',
      volume: toNumber(product.volumeM3),
    }
  })
}

export const getStaffInventory = async (params) => {
  
  return (await getLiveInventory(params)).items.map(normalizeInventory)
}

export const getSummary = async (params) => {
  
  return unwrapApi(await axiosClient.get('/inventory/summary', { params }))
}

// BE exposes a product's current stock, not a movement history endpoint.
export const getStockHistory = async (productId) => {
  const page = unwrapApi(await axiosClient.get(`/inventory/${productId}/movements`, { params: { page: 0, size: 50 } }))
  return (page?.content ?? []).map((row) => ({
    ...row, type: row.type ?? row.movementType, title: row.type ?? row.movementType,
    delta: Number(row.delta ?? row.quantityDelta), before: Number(row.before ?? row.quantityBefore), after: Number(row.after ?? row.quantityAfter),
    note: row.note ?? '', time: row.time || row.occurredAt ? new Date(row.time ?? row.occurredAt).toLocaleString('vi-VN') : '—', by: row.by ?? row.actorName ?? 'Hệ thống',
    route: row.referenceType && row.referenceId ? `${row.referenceType} #${row.referenceId}` : null,
  }))
}

export const createSku = async (payload) => {
  
  const dimensions = String(payload.dimensions ?? '').split(/[x×]/i).map((value) => Number(value.trim()))
  if (dimensions.length !== 3 || dimensions.some((value) => !Number.isFinite(value) || value <= 0)) {
    throw new Error('Kích thước sản phẩm cần đủ Dài × Rộng × Cao (cm).')
  }
  const request = {
    customerId: Number(payload.tenantId),
    name: payload.name, category: payload.category, unit: payload.uom,
    lengthCm: dimensions[0], widthCm: dimensions[1], heightCm: dimensions[2],
    weightKg: payload.weight == null ? null : Number(payload.weight),
    unitsPerPallet: payload.unitsPerPallet == null ? null : Number(payload.unitsPerPallet),
    palletTiers: payload.palletTiers == null ? null : Number(payload.palletTiers),
    masterCartonDescription: payload.masterCarton || null,
    preferredZoneId: payload.preferredZoneId ?? null,
    trackExpiry: Boolean(payload.trackExpiry),
    expiryWarningDays: payload.trackExpiry ? Number(payload.expiryWarningDays) || 60 : null,
    fragile: Boolean(payload.fragile),
    minStockQuantity: payload.minStock == null ? null : Number(payload.minStock),
    maxStockQuantity: payload.maxStock == null ? null : Number(payload.maxStock),
  }
  const product = unwrapApi(await axiosClient.post('/products', request))
  return normalizeInventory({ ...product, customerName: payload.tenantName, inventoryId: null, onHand: 0, allocated: 0, available: 0 })
}

export const relocate = async ({ targets = [], zoneId, locationCode, reason }) => {
  if (!targets.length || !zoneId || !locationCode) throw new Error('Cần chọn tồn kho và vị trí BIN/Rack mới.')
  return Promise.all(targets.map(async (target) => {
    const inventoryId = target.inventoryId ?? target.id
    return unwrapApi(await axiosClient.patch(`/inventory/${inventoryId}/location`, { locationCode, zoneId, reason }))
  }))
}

export const createAudit = async (payload) => unwrapApi(await axiosClient.post('/inventory-audits', payload))

export default { getAll, getStaffInventory, getSummary, getStockHistory, createSku, relocate, createAudit }
