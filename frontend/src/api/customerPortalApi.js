import axiosClient, { USE_MOCK, mockResolve } from './axiosClient'
import { clearAccessToken } from './authToken'
import servicePlanApi from './servicePlanApi'
import { outboundFilterStatus } from '../utils/outboundStatusFilters'
import {
  customerPortalMock,
  filterCustomerMockRows,
  getCustomerMockInventory,
  makeCustomerMockPage,
  nextCustomerMockId,
  nextCustomerMockItemId,
} from '../mocks/customerPortalData'

function unwrap(response) {
  const body = response.data
  if (body && typeof body === 'object' && 'success' in body && body.success === false) {
    throw new Error(body.error?.message || 'Yêu cầu không thành công.')
  }
  return body && typeof body === 'object' && 'data' in body ? body.data : body
}

function getPage(response) {
  const body = response.data
  const page = unwrap(response)
  if (!page || typeof page !== 'object' || !Array.isArray(page.content)) {
    throw new Error('Dữ liệu phân trang trả về không đúng định dạng.')
  }
  const meta = {
    ...body?.meta,
    page: page.page ?? body?.meta?.page ?? 0,
    size: page.size ?? body?.meta?.size ?? page.content.length,
    totalElements: page.totalElements ?? body?.meta?.totalElements ?? page.content.length,
    totalPages: page.totalPages ?? body?.meta?.totalPages ?? 1,
  }

  return {
    items: page.content,
    meta,
  }
}

const storedUserKey = 'logistorage_user'

function getMockIdentity() {
  let user
  try {
    user = JSON.parse(localStorage.getItem(storedUserKey) || 'null')
  } catch (error) {
    const identityError = new Error(`Không thể đọc tài khoản Customer mock: ${error.message}`)
    identityError.cause = error
    throw identityError
  }
  if (user?.role !== 'CUSTOMER') throw new Error('Vui lòng đăng nhập bằng tài khoản Customer mẫu để mở cổng khách hàng.')
  return {
    id: user.id,
    role: user.role,
    fullName: user.name ?? user.fullName,
    email: user.email,
    businessName: user.org ?? customerPortalMock.profile.businessName,
    customerCode: customerPortalMock.profile.customerCode,
  }
}

function getMockProduct(productId) {
  const product = customerPortalMock.products.find((item) => item.id === Number(productId))
  if (!product) throw new Error('Không tìm thấy sản phẩm trong dữ liệu Customer mock.')
  return product
}

function getMockReceipt(receiptId) {
  const receipt = customerPortalMock.inboundReceipts.find((item) => item.id === Number(receiptId))
  if (!receipt) throw new Error('Không tìm thấy phiếu nhập trong dữ liệu Customer mock.')
  return receipt
}

function getMockOrder(orderId) {
  const order = customerPortalMock.outboundOrders.find((item) => item.id === Number(orderId))
  if (!order) throw new Error('Không tìm thấy đơn xuất trong dữ liệu Customer mock.')
  return order
}

function getMockInvoice(invoiceId) {
  const invoice = customerPortalMock.invoices.find((item) => item.id === Number(invoiceId))
  if (!invoice) throw new Error('Không tìm thấy hóa đơn trong dữ liệu Customer mock.')
  return invoice
}

function updateReceiptTotal(receipt) {
  receipt.declaredTotal = receipt.items.reduce((total, item) => total + Number(item.expectedQuantity || 0), 0)
}

function getMockCustomerSummary() {
  const products = customerPortalMock.products
  const activeReceipts = customerPortalMock.inboundReceipts.filter((receipt) => ['SCHEDULED', 'RECEIVING'].includes(receipt.status))
  const totalOnHand = products.reduce((sum, product) => sum + Number(product.onHand || 0), 0)
  const totalAllocated = products.reduce((sum, product) => sum + Number(product.allocated || 0), 0)
  return {
    usedM3: customerPortalMock.profile.usedM3,
    capacityM3: customerPortalMock.profile.capacityM3,
    usedPercent: customerPortalMock.profile.usedPercent,
    totalOnHand,
    totalAvailable: products.reduce((sum, product) => sum + Number(product.available || 0), 0),
    totalAllocated,
    skuCount: products.filter((product) => product.status === 'ACTIVE').length,
    activeInboundCount: activeReceipts.length,
    provisionalFeeThisPeriod: 2728000,
    unpaidInvoiceCount: customerPortalMock.invoices.filter((invoice) => ['UNPAID', 'OVERDUE'].includes(invoice.status)).length,
  }
}

function getMockOperations(params) {
  const inbound = customerPortalMock.inboundReceipts.map((receipt) => ({
    refId: receipt.id,
    code: receipt.receiptCode,
    type: 'INBOUND',
    createdAt: receipt.expectedAt,
    totalQuantity: receipt.declaredTotal,
    status: receipt.status,
  }))
  const outbound = customerPortalMock.outboundOrders.map((order) => ({
    refId: order.id,
    code: order.orderCode,
    type: 'OUTBOUND',
    createdAt: order.createdAt,
    totalQuantity: order.items.reduce((sum, item) => sum + Number(item.quantityRequested || 0), 0),
    status: order.status,
  }))
  return makeCustomerMockPage([...inbound, ...outbound].sort((a, b) => String(b.createdAt).localeCompare(String(a.createdAt))), params)
}

function getMockStatusCounts(rows, statuses) {
  return Object.fromEntries([
    ['all', rows.length],
    ...statuses.map((status) => [status.key, rows.filter((row) => row.status === status.status).length]),
  ])
}

export function getApiErrorMessage(error) {
  return error.response?.data?.error?.message
    || error.response?.data?.message
    || error.message
    || 'Đã xảy ra lỗi khi kết nối máy chủ.'
}

export const customerApi = {
  getIdentity: async () => USE_MOCK ? mockResolve(getMockIdentity()) : unwrap(await axiosClient.get('/auth/me')),
  logout: async () => {
    if (USE_MOCK) {
      try { localStorage.removeItem(storedUserKey) } catch (error) {
        const logoutError = new Error(`Không thể xóa phiên Customer mock: ${error.message}`)
        logoutError.cause = error
        throw logoutError
      }
      clearAccessToken()
      return mockResolve(null)
    }
    try {
      return unwrap(await axiosClient.post('/auth/logout'))
    } finally {
      clearAccessToken()
    }
  },

  dashboard: {
    getSummary: async () => USE_MOCK ? mockResolve(getMockCustomerSummary()) : unwrap(await axiosClient.get('/dashboard/customer')),
    getOperations: async (params) => USE_MOCK ? mockResolve(getMockOperations(params)) : getPage(await axiosClient.get('/dashboard/customer/operations', { params })),
  },

  inventory: {
    getSummary: async () => USE_MOCK ? mockResolve({ usedM3: customerPortalMock.profile.usedM3, capacityM3: customerPortalMock.profile.capacityM3, usedPercent: customerPortalMock.profile.usedPercent }) : unwrap(await axiosClient.get('/inventory/me/summary')),
    getList: async (params) => USE_MOCK ? mockResolve(makeCustomerMockPage(getCustomerMockInventory(), params)) : getPage(await axiosClient.get('/inventory/me', { params })),
  },

  inbound: {
    getList: async (params = {}) => USE_MOCK
      ? mockResolve(makeCustomerMockPage(filterCustomerMockRows(customerPortalMock.inboundReceipts, params, ['receiptCode', 'vehiclePlate']), params))
      : getPage(await axiosClient.get('/inbound-receipts', { params })),
    getStatusCounts: async (params) => USE_MOCK
      ? mockResolve(getMockStatusCounts(customerPortalMock.inboundReceipts, [
        { status: 'SCHEDULED', key: 'scheduled' }, { status: 'RECEIVING', key: 'receiving' },
        { status: 'CONFIRMED', key: 'confirmed' }, { status: 'CANCELLED', key: 'cancelled' },
      ]))
      : unwrap(await axiosClient.get('/inbound-receipts/status-counts', { params })),
    getById: async (id) => USE_MOCK ? mockResolve(getMockReceipt(id)) : unwrap(await axiosClient.get(`/inbound-receipts/${id}`)),
    create: async (payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post('/inbound-receipts', payload))
      const items = payload.items.map((item) => {
        const product = getMockProduct(item.productId)
        return { itemId: nextCustomerMockItemId(), productId: product.id, productName: product.name, sku: product.sku, unit: product.unit, expectedQuantity: Number(item.expectedQuantity) }
      })
      const receipt = {
        id: nextCustomerMockId(), receiptCode: `ASN-MOCK-${Date.now()}`, status: 'SCHEDULED',
        expectedAt: payload.expectedAt, receivedAt: null, vehiclePlate: payload.vehiclePlate || null,
        timeSlot: payload.timeSlot, dockCode: null, note: payload.note || '',
        declaredTotal: items.reduce((sum, item) => sum + item.expectedQuantity, 0), items,
      }
      customerPortalMock.inboundReceipts.unshift(receipt)
      return mockResolve(receipt)
    },
    update: async (id, payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.put(`/inbound-receipts/${id}`, payload))
      const receipt = getMockReceipt(id)
      if (receipt.status !== 'SCHEDULED') throw new Error('Chỉ có thể cập nhật lịch nhập đang chờ xe đến.')
      Object.assign(receipt, { ...payload, vehiclePlate: payload.vehiclePlate || null, note: payload.note || '' })
      return mockResolve(receipt)
    },
    addItem: async (id, payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post(`/inbound-receipts/${id}/items`, payload))
      const receipt = getMockReceipt(id)
      if (receipt.status !== 'SCHEDULED') throw new Error('Chỉ có thể thêm sản phẩm vào phiếu đang chờ xe đến.')
      const product = getMockProduct(payload.productId)
      if (receipt.items.some((item) => item.productId === product.id)) throw new Error('Sản phẩm đã có trong phiếu nhập.')
      receipt.items.push({ itemId: nextCustomerMockItemId(), productId: product.id, productName: product.name, sku: product.sku, unit: product.unit, expectedQuantity: Number(payload.expectedQuantity) })
      updateReceiptTotal(receipt)
      return mockResolve(receipt.items.at(-1))
    },
    updateItem: async (id, itemId, payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.put(`/inbound-receipts/${id}/items/${itemId}`, payload))
      const receipt = getMockReceipt(id)
      if (receipt.status !== 'SCHEDULED') throw new Error('Chỉ có thể sửa sản phẩm trong phiếu đang chờ xe đến.')
      const item = receipt.items.find((row) => row.itemId === Number(itemId))
      if (!item) throw new Error('Không tìm thấy sản phẩm trong phiếu nhập mock.')
      item.expectedQuantity = Number(payload.expectedQuantity)
      updateReceiptTotal(receipt)
      return mockResolve(item)
    },
    removeItem: async (id, itemId) => {
      if (!USE_MOCK) return unwrap(await axiosClient.delete(`/inbound-receipts/${id}/items/${itemId}`))
      const receipt = getMockReceipt(id)
      if (receipt.status !== 'SCHEDULED') throw new Error('Chỉ có thể xóa sản phẩm khỏi phiếu đang chờ xe đến.')
      receipt.items = receipt.items.filter((item) => item.itemId !== Number(itemId))
      updateReceiptTotal(receipt)
      return mockResolve(receipt)
    },
    cancel: async (id, payload = {}) => {
      if (!USE_MOCK) return unwrap(await axiosClient.patch(`/inbound-receipts/${id}/cancel`, payload))
      const receipt = getMockReceipt(id)
      if (receipt.status !== 'SCHEDULED') throw new Error('Chỉ có thể hủy lịch nhập đang chờ xe đến.')
      receipt.status = 'CANCELLED'
      return mockResolve(receipt)
    },
    getDiscrepancyReport: async (id) => USE_MOCK
      ? mockResolve({ receiptId: getMockReceipt(id).id, receiptCode: getMockReceipt(id).receiptCode, status: getMockReceipt(id).status, items: getMockReceipt(id).items })
      : unwrap(await axiosClient.get(`/inbound-receipts/${id}/discrepancy-report`)),
  },

  outbound: {
    getList: async (params = {}) => {
      if (!USE_MOCK) return getPage(await axiosClient.get('/outbound-orders', { params }))
      const { status, ...filters } = params
      const rows = filterCustomerMockRows(customerPortalMock.outboundOrders, filters, ['orderCode', 'recipientName', 'recipientPhone', 'trackingCode'])
        .filter(row => !status || (status === 'DELIVERED' ? row.status === status : outboundFilterStatus(row) === status))
      return mockResolve(makeCustomerMockPage(rows,params))
    },
    getStatusCounts: async (params) => USE_MOCK
      ? mockResolve({ ...getMockStatusCounts(customerPortalMock.outboundOrders, [
        { status: 'PENDING', key: 'pending' }, { status: 'PREPARING', key: 'preparing' },
        { status: 'PACKED', key: 'packed' }, { status: 'IN_DELIVERY', key: 'inDelivery' },
        { status: 'DELIVERED', key: 'delivered' }, { status: 'RETURNED', key: 'returned' },
        { status: 'CANCELLED', key: 'cancelled' },
      ]),
        pickedUp: customerPortalMock.outboundOrders.filter(row => outboundFilterStatus(row) === 'PICKED_UP').length,
        deliveredToRecipient: customerPortalMock.outboundOrders.filter(row => outboundFilterStatus(row) === 'DELIVERED_TO_RECIPIENT').length,
      })
      : unwrap(await axiosClient.get('/outbound-orders/status-counts', { params })),
    getById: async (id) => USE_MOCK ? mockResolve(getMockOrder(id)) : unwrap(await axiosClient.get(`/outbound-orders/${id}`)),
    create: async (payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post('/outbound-orders', payload))
      const items = payload.items.map((requested) => {
        const product = getMockProduct(requested.productId)
        const quantity = Number(requested.quantityRequested)
        if (quantity <= 0 || quantity > product.available) throw new Error(`Tồn khả dụng không đủ cho sản phẩm ${product.sku}.`)
        return { itemId: nextCustomerMockItemId(), productId: product.id, productName: product.name, sku: product.sku, quantityRequested: quantity, quantityActual: null, unitPrice: 0 }
      })
      items.forEach((item) => {
        const product = getMockProduct(item.productId)
        product.available -= item.quantityRequested
        product.allocated += item.quantityRequested
      })
      const order = {
        id: nextCustomerMockId(), orderCode: `OUT-MOCK-${Date.now()}`, status: 'PENDING', createdAt: new Date().toISOString(),
        recipientName: payload.recipientName, recipientPhone: payload.recipientPhone, deliveryAddress: payload.deliveryAddress,
        carrier: payload.carrier || null, trackingCode: null, paymentMethod: payload.paymentMethod,
        codAmount: Number(payload.codAmount || 0), itemCount: items.length, note: payload.note || '', items,
      }
      customerPortalMock.outboundOrders.unshift(order)
      if (order.paymentMethod === 'COD') customerPortalMock.codOrders.unshift({
        orderId: order.id, orderCode: order.orderCode, trackingCode: null, shippingStatus: order.status,
        codStatus: 'PENDING_RECONCILE', codAmount: order.codAmount, offsetTotal: 0, remainingAmount: order.codAmount,
      })
      return mockResolve(order)
    },
    cancel: async (id, payload = {}) => {
      if (!USE_MOCK) return unwrap(await axiosClient.patch(`/outbound-orders/${id}/cancel`, payload))
      const order = getMockOrder(id)
      if (order.status !== 'PENDING') throw new Error('Chỉ có thể hủy yêu cầu xuất kho đang chờ xử lý.')
      order.status = 'CANCELLED'
      order.items.forEach((item) => {
        const product = getMockProduct(item.productId)
        product.available += item.quantityRequested
        product.allocated -= item.quantityRequested
      })
      const codOrder = customerPortalMock.codOrders.find((item) => item.orderId === order.id)
      if (codOrder) codOrder.shippingStatus = 'CANCELLED'
      return mockResolve(order)
    },
    getMyCodOrders: async (params) => USE_MOCK ? mockResolve(makeCustomerMockPage(customerPortalMock.codOrders, params)) : getPage(await axiosClient.get('/cod/me', { params })),
  },

  products: {
    getList: async (params = {}) => USE_MOCK
      ? mockResolve(makeCustomerMockPage(filterCustomerMockRows(customerPortalMock.products, params, ['sku', 'name']), params))
      : getPage(await axiosClient.get('/products', { params })),
    getById: async (id) => USE_MOCK ? mockResolve(getMockProduct(id)) : unwrap(await axiosClient.get(`/products/${id}`)),
    create: async (payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post('/products', payload))
      if (customerPortalMock.products.some((product) => product.sku.toLowerCase() === payload.sku.toLowerCase())) throw new Error('Mã SKU đã tồn tại trong dữ liệu mock.')
      const volumeM3 = payload.lengthCm && payload.widthCm && payload.heightCm
        ? Number(payload.lengthCm * payload.widthCm * payload.heightCm) / 1000000
        : null
      const product = { id: nextCustomerMockId(), ...payload, volumeM3, onHand: 0, allocated: 0, available: 0, status: 'ACTIVE' }
      customerPortalMock.products.unshift(product)
      return mockResolve(product)
    },
    update: async (id, payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.put(`/products/${id}`, payload))
      const product = getMockProduct(id)
      const volumeM3 = payload.lengthCm && payload.widthCm && payload.heightCm
        ? Number(payload.lengthCm * payload.widthCm * payload.heightCm) / 1000000
        : product.volumeM3
      Object.assign(product, payload, { volumeM3 })
      return mockResolve(product)
    },
    updateStatus: async (id, status) => {
      if (!USE_MOCK) return unwrap(await axiosClient.patch(`/products/${id}/status`, { status }))
      const product = getMockProduct(id)
      product.status = status
      return mockResolve(product)
    },
  },

  invoices: {
    getList: async (params = {}) => USE_MOCK
      ? mockResolve(makeCustomerMockPage(filterCustomerMockRows(customerPortalMock.invoices, params, ['invoiceCode', 'description']), params))
      : getPage(await axiosClient.get('/invoices/me', { params })),
    getCurrent: async () => {
      if (!USE_MOCK) return unwrap(await axiosClient.get('/invoices/me/current'))
      const invoice = customerPortalMock.invoices.find((item) => ['UNPAID', 'OVERDUE'].includes(item.status)) || null
      const daysLeft = invoice ? Math.ceil((new Date(`${invoice.dueDate}T23:59:59`).getTime() - Date.now()) / 86400000) : null
      return mockResolve({ invoice, daysLeft, amountDue: invoice?.totalAmount ?? null })
    },
    getById: async (id) => USE_MOCK ? mockResolve(getMockInvoice(id)) : unwrap(await axiosClient.get(`/invoices/${id}`)),
    createVnpayPayment: async (id) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post(`/invoices/${id}/payments/vnpay`))
      const invoice = getMockInvoice(id)
      if (!['UNPAID', 'OVERDUE'].includes(invoice.status)) throw new Error('Hóa đơn mock này không cần thanh toán.')
      invoice.status = 'PAID'
      invoice.payments.unshift({ id: nextCustomerMockId(), paymentMethod: 'VNPAY', vnpTransactionNo: `MOCK-${Date.now()}`, amount: invoice.totalAmount, paidAt: new Date().toISOString(), status: 'SUCCESS' })
      return mockResolve({ mock: true, invoice })
    },
  },

  profile: {
    get: async () => {
      if (USE_MOCK) return mockResolve(customerPortalMock.profile)
      try {
        return unwrap(await axiosClient.get('/customers/me'))
      } catch (error) {
        const code = error?.response?.data?.error?.code ?? error?.response?.data?.code
        if (error?.response?.status === 404 && code === 'CUSTOMER_PROFILE_NOT_FOUND') return null
        throw error
      }
    },
    create: async (payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.post('/customers/me', payload))
      const servicePackage = payload.servicePackage ?? 'STANDARD'
      const selected = (await servicePlanApi.getAll()).find(row => row.code === servicePackage)
      if (!selected) throw new Error('Gói dịch vụ không hợp lệ.')
      const start = new Date()
      const end = new Date(start)
      end.setFullYear(end.getFullYear() + 1)
      Object.assign(customerPortalMock.profile, payload, { servicePackage, capacityM3: selected.capacityM3,
        contractStartDate: start.toISOString().slice(0, 10), contractEndDate: end.toISOString().slice(0, 10) })
      return mockResolve(customerPortalMock.profile)
    },
    update: async (payload) => {
      if (!USE_MOCK) return unwrap(await axiosClient.put('/customers/me', payload))
      Object.assign(customerPortalMock.profile, payload)
      return mockResolve(customerPortalMock.profile)
    },
  },
}
