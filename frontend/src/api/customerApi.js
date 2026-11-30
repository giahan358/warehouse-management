import axiosClient from './internalClient'


import { unwrapApi, unwrapPage, toNumber } from './apiResponse'

const normalizeCustomer = (customer) => ({
  ...customer,
  id: customer.id,
  code: customer.customerCode ?? customer.code ?? customer.id,
  name: customer.businessName ?? customer.name ?? '—',
  plan: customer.servicePackage ?? customer.plan ?? '—',
  tax: customer.taxCode ?? customer.tax ?? '—',
  location: customer.address ?? customer.location ?? '—',
  rep: customer.legalRepresentative ?? customer.rep ?? '—',
  capacity: toNumber(customer.capacityM3 ?? customer.capacity),
  sku: toNumber(customer.skuCount ?? customer.sku),
  units: toNumber(customer.totalUnits ?? customer.units),
  fee: customer.feeStatus ?? customer.fee ?? '—',
  debt: toNumber(customer.outstandingDebt ?? customer.debt),
  account: customer.accountStatus ?? customer.account ?? '—',
})

export const getAll = async (params) => (await unwrapPage(await axiosClient.get('/customers', { params }))).items.map(normalizeCustomer)

export const getDetail = async (id) => {
  const customer = normalizeCustomer(unwrapApi(await axiosClient.get(`/customers/${id}`)))
  const [contracts, contacts, invoicePage, stockPage] = await Promise.all([
    axiosClient.get(`/customers/${id}/contracts`).then((r) => unwrapApi(r) ?? []).catch(() => []),
    axiosClient.get(`/customers/${id}/authorized-contacts`).then((r) => unwrapApi(r) ?? []).catch(() => []),
    axiosClient.get('/invoices', { params: { customerId: id, page: 0, size: 50 } }).then(unwrapPage).catch(() => ({ items: [] })),
    axiosClient.get('/inventory', { params: { customerId: id, page: 0, size: 100 } }).then(unwrapPage).catch(() => ({ items: [] })),
  ])
  const current = contracts.find((row) => (row.status ?? row.STATUS) === 'ACTIVE') ?? contracts[0]
  const invoiceRows = invoicePage.items ?? []
  const stockRows = stockPage.items ?? []
  return {
    ...customer,
    capacity: {
      total: customer.capacity,
      stored: toNumber(customer.usedM3),
      reserved: toNumber(customer.reservedInboundM3),
      free: toNumber(customer.remainingM3),
    },
    contract: current ? { code: current.contract_code ?? current.contractCode, type: current.service_package ?? current.servicePackage ?? customer.plan,
      signedAt: current.signed_at ?? current.signedAt, expiresAt: current.end_date ?? current.endDate,
      unitPrice: current.unitPrice ?? null, cycle: 'Theo tháng' } : { code: '—', type: customer.plan, signedAt: null, expiresAt: null, unitPrice: null, cycle: '—' },
    contracts,
    authorized: contacts.filter((row) => (row.status ?? row.STATUS) === 'ACTIVE').map((row) => ({ id: row.id, name: row.full_name ?? row.fullName, title: row.title ?? 'Liên hệ được ủy quyền', phone: row.phone, right: row.permission_type ?? row.permissionType, primary: false })),
    invoices: invoiceRows.map((row) => ({ id: row.invoiceCode ?? row.invoice_code ?? row.id, label: row.description ?? 'Phí dịch vụ kho', amount: toNumber(row.totalAmount ?? row.total_amount), paidAt: row.status === 'PAID' ? row.createdAt ?? row.created_at : null, method: row.status === 'PAID' ? 'Đã thanh toán' : null })),
    shelves: stockRows.map((row) => ({ range: row.locationCode ?? row.location_code ?? 'Chưa xếp vị trí', zone: row.zone ?? '—', floors: '—', desc: row.productName ?? row.product_name ?? row.sku ?? '', m3: 0, pallets: 0 })),
  }
}

export const create = async (payload) => {
  
  const usersPage = unwrapPage(await axiosClient.get('/users', { params: { role: 'CUSTOMER', hasCustomerProfile: false, size: 100 } }))
  const linkedAccount = usersPage.items.find((user) => user.email?.toLowerCase() === payload.email?.trim().toLowerCase())
  if (!linkedAccount) throw new Error('Không tìm thấy tài khoản Customer chưa có hồ sơ khớp email này. Hãy tạo/đăng ký tài khoản trước.')
  return normalizeCustomer(unwrapApi(await axiosClient.post('/customers', {
    userId: linkedAccount.id,
    businessName: payload.name,
    phone: payload.phone,
    address: payload.address,
    taxCode: payload.taxCode,
    legalRepresentative: payload.representative,
    billingEmail: payload.email,
    servicePackage: payload.plan,
    capacityM3: payload.capacity,
  })))
}

export const update = async (id, payload) => normalizeCustomer(unwrapApi(await axiosClient.put(`/customers/${id}`, payload)))
export const setAccountStatus = async (customer, status) => {
  
  if (!customer?.userId) throw new Error('Khách hàng chưa có tài khoản liên kết để đổi trạng thái.')
  return unwrapApi(await axiosClient.patch(`/users/${customer.userId}/status`, {
    status,
    ...(status === 'LOCKED' ? { reason: 'Khóa theo thao tác của Admin trên màn hình khách hàng.' } : {}),
  }))
}

export const renewContract = async (id, months = 12) => {
  const contracts = unwrapApi(await axiosClient.get(`/customers/${id}/contracts`)) ?? []
  let current = contracts.find((row) => (row.status ?? row.STATUS) === 'ACTIVE') ?? contracts[0]
  if (!current) {
    const customer = normalizeCustomer(unwrapApi(await axiosClient.get(`/customers/${id}`)))
    const start = new Date()
    const end = new Date(start)
    end.setMonth(end.getMonth() + months)
    return unwrapApi(await axiosClient.post(`/customers/${id}/contracts`, {
      servicePackage: customer.plan, capacityM3: customer.capacity,
      startDate: start.toISOString().slice(0, 10),
      endDate: end.toISOString().slice(0, 10),
    }))
  }
  return unwrapApi(await axiosClient.post(`/customers/${id}/contracts/${current.id}/renew`, { months }))
}

export const createAuthorizedContact = async (customerId, payload) => unwrapApi(await axiosClient.post(`/customers/${customerId}/authorized-contacts`, payload))
export const updateAuthorizedContact = async (customerId, contactId, payload) => unwrapApi(await axiosClient.put(`/customers/${customerId}/authorized-contacts/${contactId}`, payload))
export const setAuthorizedContactStatus = async (customerId, contactId, status) => unwrapApi(await axiosClient.patch(`/customers/${customerId}/authorized-contacts/${contactId}/status`, { status }))

export default { getAll, getDetail, create, update, setAccountStatus, renewContract, createAuthorizedContact, updateAuthorizedContact, setAuthorizedContactStatus }
