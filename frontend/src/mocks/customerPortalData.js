const initialProfile = {
  id: 108,
  customerCode: 'CUST-AP-0108',
  businessName: 'An Phát Tech Corp',
  taxCode: '0312345678',
  legalRepresentative: 'Nguyễn Hoàng Lan',
  phone: '028 3822 1088',
  address: '12 Nguyễn Văn Bảo, Phường 4, Quận Gò Vấp, TP. Hồ Chí Minh',
  billingEmail: 'billing@anphattech.vn',
  email: 'customer@example.com',
  servicePackage: 'ENTERPRISE',
  capacityM3: 120,
  usedM3: 72.5,
  reservedInboundM3: 8.25,
  remainingM3: 39.25,
  usedPercent: 60.42,
  bankName: 'Vietcombank',
  bankAccountNumber: '0123456789',
  bankAccountHolder: 'CONG TY AN PHAT TECH',
}

const initialProducts = [
  { id: 501, sku: 'SKU-AP-9901', barcode: '8938501009901', name: 'Bo mạch điều khiển IoT Gateway v3', category: 'ELECTRONIC', description: 'Bo mạch điều khiển Gateway phiên bản 3.', unit: 'Bộ', lengthCm: 32, widthCm: 24, heightCm: 12, volumeM3: 0.009216, onHand: 12450, allocated: 1200, available: 11250, status: 'ACTIVE' },
  { id: 502, sku: 'SKU-AP-4412', barcode: '8938501004412', name: 'Module cảm biến siêu âm HC-SR04 Pro', category: 'ELECTRONIC', description: 'Module cảm biến siêu âm.', unit: 'Hộp', lengthCm: 18, widthCm: 14, heightCm: 8, volumeM3: 0.002016, onHand: 95, allocated: 20, available: 75, status: 'ACTIVE' },
  { id: 503, sku: 'SKU-AP-1820', barcode: '8938501001820', name: 'Cáp kết nối công nghiệp USB-C', category: 'ELECTRONIC', description: 'Cáp kết nối USB-C bọc chống nhiễu.', unit: 'Sợi', lengthCm: 22, widthCm: 18, heightCm: 5, volumeM3: 0.00198, onHand: 640, allocated: 40, available: 600, status: 'ACTIVE' },
  { id: 504, sku: 'SKU-AP-2207', barcode: '8938501002207', name: 'Vỏ hộp Gateway chống bụi IP65', category: 'PACKAGING', description: 'Vỏ hộp nhựa chống bụi và nước IP65.', unit: 'Cái', lengthCm: 28, widthCm: 20, heightCm: 11, volumeM3: 0.00616, onHand: 210, allocated: 0, available: 210, status: 'HIDDEN' },
]

const initialInboundReceipts = [
  {
    id: 701,
    receiptCode: 'ASN-2026-0701',
    status: 'SCHEDULED',
    expectedAt: '2026-11-22T09:30:00',
    receivedAt: null,
    vehiclePlate: '51D-894.22',
    timeSlot: 'MORNING',
    dockCode: null,
    note: 'Hàng cần được bảo quản nơi khô ráo.',
    declaredTotal: 260,
    items: [
      { itemId: 7011, productId: 501, productName: initialProducts[0].name, sku: initialProducts[0].sku, unit: initialProducts[0].unit, expectedQuantity: 200 },
      { itemId: 7012, productId: 502, productName: initialProducts[1].name, sku: initialProducts[1].sku, unit: initialProducts[1].unit, expectedQuantity: 60 },
    ],
  },
  {
    id: 702,
    receiptCode: 'ASN-2026-0688',
    status: 'RECEIVING',
    expectedAt: '2026-11-19T13:00:00',
    receivedAt: '2026-11-19T13:04:00',
    vehiclePlate: '50H-119.45',
    timeSlot: 'AFTERNOON',
    dockCode: 'DOCK-A-04',
    note: '',
    declaredTotal: 120,
    items: [
      { itemId: 7021, productId: 503, productName: initialProducts[2].name, sku: initialProducts[2].sku, unit: initialProducts[2].unit, expectedQuantity: 120 },
    ],
  },
  {
    id: 703,
    receiptCode: 'ASN-2026-0642',
    status: 'CONFIRMED',
    expectedAt: '2026-11-15T08:30:00',
    receivedAt: '2026-11-15T08:22:00',
    vehiclePlate: '51C-448.19',
    timeSlot: 'MORNING',
    dockCode: 'DOCK-A-02',
    note: 'Đã kiểm đếm đủ.',
    declaredTotal: 80,
    items: [
      { itemId: 7031, productId: 502, productName: initialProducts[1].name, sku: initialProducts[1].sku, unit: initialProducts[1].unit, expectedQuantity: 80, actualQuantity: 80 },
    ],
  },
]

const initialOutboundOrders = [
  {
    id: 801,
    orderCode: 'OUT-2026-0801',
    status: 'PENDING',
    createdAt: '2026-11-20T08:40:00',
    recipientName: 'Lê Hoàng Quân',
    recipientPhone: '0903882108',
    deliveryAddress: '18 Nguyễn Huệ, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
    carrier: 'GHN',
    trackingCode: null,
    paymentMethod: 'COD',
    codAmount: 1250000,
    itemCount: 2,
    note: 'Gọi trước khi giao.',
    items: [
      { itemId: 8011, productId: 501, productName: initialProducts[0].name, sku: initialProducts[0].sku, quantityRequested: 2, quantityActual: null, unitPrice: 12000 },
      { itemId: 8012, productId: 502, productName: initialProducts[1].name, sku: initialProducts[1].sku, quantityRequested: 1, quantityActual: null, unitPrice: 8000 },
    ],
  },
  {
    id: 802,
    orderCode: 'OUT-2026-0773',
    status: 'IN_DELIVERY',
    createdAt: '2026-11-18T10:15:00',
    recipientName: 'Nguyễn Thu Thảo',
    recipientPhone: '0988112200',
    deliveryAddress: '120 Hai Bà Trưng, Phường Bến Nghé, Quận 1, TP. Hồ Chí Minh',
    carrier: 'VIETTEL_POST',
    trackingCode: 'VTP998124501',
    paymentMethod: 'COD',
    codAmount: 860000,
    itemCount: 3,
    note: '',
    items: [
      { itemId: 8021, productId: 503, productName: initialProducts[2].name, sku: initialProducts[2].sku, quantityRequested: 3, quantityActual: 3, unitPrice: 5000 },
    ],
  },
]

const initialCodOrders = [
  { orderId: 802, orderCode: 'OUT-2026-0773', trackingCode: 'VTP998124501', shippingStatus: 'IN_DELIVERY', codStatus: 'PENDING_RECONCILE', codAmount: 860000, offsetTotal: 15000, remainingAmount: 845000 },
]

const initialInvoices = [
  {
    id: 901,
    invoiceCode: 'INV-2026-1101',
    status: 'UNPAID',
    description: 'Phí lưu kho và xử lý đơn hàng tháng 11/2026',
    periodStart: '2026-11-01',
    periodEnd: '2026-11-30',
    dueDate: '2026-12-10',
    amount: 2480000,
    vatAmount: 248000,
    totalAmount: 2728000,
    items: [
      { id: 9011, description: 'Phí lưu kho', quantity: 72.5, unit: 'm³', unitPrice: 28000, lineAmount: 2030000 },
      { id: 9012, description: 'Phí xử lý đơn hàng', quantity: 18, unit: 'đơn', unitPrice: 25000, lineAmount: 450000 },
    ],
    payments: [],
  },
  {
    id: 902,
    invoiceCode: 'INV-2026-1001',
    status: 'PAID',
    description: 'Phí dịch vụ tháng 10/2026',
    periodStart: '2026-10-01',
    periodEnd: '2026-10-31',
    dueDate: '2026-11-10',
    amount: 2190000,
    vatAmount: 219000,
    totalAmount: 2409000,
    items: [{ id: 9021, description: 'Phí lưu kho và xử lý đơn hàng', quantity: 1, unit: 'kỳ', unitPrice: 2190000, lineAmount: 2190000 }],
    payments: [{ id: 9022, paymentMethod: 'VNPAY', vnpTransactionNo: 'MOCK-2026-1001', amount: 2409000, paidAt: '2026-11-07T10:20:00', status: 'SUCCESS' }],
  },
]

export const customerPortalMock = {
  profile: { ...initialProfile },
  products: initialProducts.map((product) => ({ ...product })),
  inboundReceipts: initialInboundReceipts.map((receipt) => ({ ...receipt, items: receipt.items.map((item) => ({ ...item })) })),
  outboundOrders: initialOutboundOrders.map((order) => ({ ...order, items: order.items.map((item) => ({ ...item })) })),
  codOrders: initialCodOrders.map((order) => ({ ...order })),
  invoices: initialInvoices.map((invoice) => ({ ...invoice, items: invoice.items.map((item) => ({ ...item })), payments: invoice.payments.map((payment) => ({ ...payment })) })),
}

let nextId = 1000
let nextItemId = 10000

export function resetCustomerPortalMock() {
  customerPortalMock.profile = { ...initialProfile }
  customerPortalMock.products = initialProducts.map((product) => ({ ...product }))
  customerPortalMock.inboundReceipts = initialInboundReceipts.map((receipt) => ({ ...receipt, items: receipt.items.map((item) => ({ ...item })) }))
  customerPortalMock.outboundOrders = initialOutboundOrders.map((order) => ({ ...order, items: order.items.map((item) => ({ ...item })) }))
  customerPortalMock.codOrders = initialCodOrders.map((order) => ({ ...order }))
  customerPortalMock.invoices = initialInvoices.map((invoice) => ({ ...invoice, items: invoice.items.map((item) => ({ ...item })), payments: invoice.payments.map((payment) => ({ ...payment })) }))
  nextId = 1000
  nextItemId = 10000
}

export function nextCustomerMockId() {
  nextId += 1
  return nextId
}

export function nextCustomerMockItemId() {
  nextItemId += 1
  return nextItemId
}

export function makeCustomerMockPage(items, params = {}) {
  const page = Math.max(0, Number(params.page) || 0)
  const size = Math.max(1, Number(params.size) || 20)
  const start = page * size
  return {
    items: [...items].sort((a, b) => {
      const dateDifference = (Date.parse(b.createdAt) || 0) - (Date.parse(a.createdAt) || 0)
      return dateDifference || Number(b.inventoryId ?? b.id ?? 0) - Number(a.inventoryId ?? a.id ?? 0)
    }).slice(start, start + size),
    meta: { page, size, totalElements: items.length, totalPages: Math.ceil(items.length / size) },
  }
}

export function filterCustomerMockRows(rows, params = [], searchableFields = []) {
  return rows.filter((row) => {
    if (params.status && row.status !== params.status) return false
    if (params.category && row.category !== params.category) return false
    if (params.keyword) {
      const keyword = String(params.keyword).trim().toLowerCase()
      if (!searchableFields.some((field) => String(row[field] ?? '').toLowerCase().includes(keyword))) return false
    }
    return true
  })
}

export function getCustomerMockInventory() {
  return customerPortalMock.products.map((product) => ({
    inventoryId: product.id,
    productId: product.id,
    productName: product.name,
    sku: product.sku,
    category: product.category,
    onHand: product.onHand,
    allocated: product.allocated,
    available: product.available,
    unit: product.unit,
    stockStatus: product.onHand === 0 ? 'OUT_OF_STOCK' : 'IN_STOCK',
    volumeM3: product.volumeM3,
    lastInboundAt: null,
  }))
}
