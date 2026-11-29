import axiosClient from './internalClient'

import { unwrapApi, unwrapPage, toNumber } from './apiResponse'

const normalizeCodOrder = (row) => ({
  ...row,
  id: row.orderCode ?? String(row.orderId ?? ''),
  orderId: row.orderId,
  customer: row.customerName ?? '—',
  receiver: row.recipientName ?? '—',
  address: row.deliveryAddress ?? '—',
  carrier: row.carrier === 'VIETTEL_POST' ? 'Viettel Post' : row.carrier === 'SELF_PICKUP' ? 'Nhận tại kho' : row.carrier === 'GHN' ? 'GHN' : '—',
  waybill: row.trackingCode ?? '—',
  status: row.shippingStatus,
  cod: toNumber(row.codAmount),
  originalCod: toNumber(row.codAmount),
  offsetTotal: toNumber(row.offsetTotal),
  remainingAmount: toNumber(row.remainingAmount),
  codConfirmed: row.codStatus === 'CONFIRMED',
})

export const getPayments = async (params) => unwrapPage(await axiosClient.get('/payments', { params }))
export const getPayment = async (id) => unwrapApi(await axiosClient.get('/payments/' + id))

export const getCodOrders = async (params) => {
  
  return (await unwrapPage(await axiosClient.get('/cod/orders', { params }))).items.map(normalizeCodOrder)
}

export const getCodSummary = async () => unwrapApi(await axiosClient.get('/cod/orders/summary'))

export const confirmCod = async (orderId, offsetInvoiceIds = []) => unwrapApi(await axiosClient.post('/outbound-orders/' + orderId + '/cod/confirm', { offsetInvoiceIds }))

export const updateCodStatus = async (orderId, codStatus) => unwrapApi(await axiosClient.patch('/outbound-orders/' + orderId + '/cod/status', { codStatus }))

export const createVnpayUrl = async (invoiceId) => unwrapApi(await axiosClient.post('/invoices/' + invoiceId + '/payments/vnpay'))

export const simulateIpn = async (txnRef, responseCode, amount) => {
  
  return unwrapApi(await axiosClient.post('/payments/vnpay/ipn/mock', { txnRef, responseCode, amount }))
}

export default { getPayments, getPayment, getCodOrders, getCodSummary, confirmCod, updateCodStatus, createVnpayUrl }
