import axiosClient from './internalClient'


import { unwrapApi, unwrapPage, toNumber } from './apiResponse'
import { enumLabel } from '../utils/enumLabels'

const normalizeStatus = (status) => status === 'PREPARING' ? 'PICKING' : status
const displayCarrier = (carrier) => enumLabel(carrier)
const normalizeOrder = (order) => ({
  ...order,
  id: order.orderCode ?? String(order.id ?? ''),
  orderId: order.id,
  customer: order.customerName ?? '—',
  receiver: order.recipientName ?? '—',
  phone: order.recipientPhone ?? '',
  address: order.carrier === 'SELF_PICKUP' ? 'Nhận tại kho SGU' : order.deliveryAddress ?? '—',
  carrier: displayCarrier(order.carrier),
  pickupCompleted: order.carrier === 'SELF_PICKUP' && order.status === 'DELIVERED',
  carrierCode: ['GHN', 'VIETTEL_POST', 'SELF_PICKUP'].includes(order.carrier) ? order.carrier : null,
  tracking: order.trackingCode ?? '—',
  waybill: order.trackingCode ?? '—',
  status: normalizeStatus(order.status),
  cod: toNumber(order.codAmount),
  originalCod: toNumber(order.codAmount),
  codConfirmed: order.codStatus === 'CONFIRMED',
  createdAt: order.createdAt ? new Date(order.createdAt).toLocaleString('vi-VN') : '—',
  itemsLabel: `${order.itemCount ?? 0} mặt hàng (${toNumber(order.totalQuantity)} món)`,
  carrierTone: order.carrier === 'SELF_PICKUP' ? 'gray' : 'primary',
})

const normalizeDetail = async (order) => {
  const items = await Promise.all((order.items ?? []).map(async (item) => {
    let inventory = null
    try {
      const page = unwrapPage(await axiosClient.get('/inventory', { params: {
        customerId: order.customerId, keyword: item.sku, page: 0, size: 100,
      } }))
      inventory = page.items.find(row => Number(row.productId) === Number(item.productId)) ?? null
    } catch { /* optional inventory details */ }
    return {
      ...item,
      sku: item.sku,
      name: item.productName ?? item.sku,
      qty: toNumber(item.quantityRequested),
      actual: item.quantityActual == null ? null : toNumber(item.quantityActual),
      unit: item.unit ?? '—',
      bin: inventory?.locationCode ?? '—',
      avail: toNumber(inventory?.available) + (order.status === 'PENDING' && inventory ? toNumber(item.quantityRequested) : 0),
    }
  }))
  return { ...normalizeOrder(order), contract: '', items }
}

export const getAll = async (params) => (await unwrapPage(await axiosClient.get('/outbound-orders', { params }))).items.map(normalizeOrder)

export const getFulfillment = async (params) => {
  
  const [ordersRes, countsRes] = await Promise.all([
    axiosClient.get('/outbound-orders', { params: { page: 0, size: 100, ...params } }),
    axiosClient.get('/outbound-orders/status-counts'),
  ])
  const { items } = unwrapPage(ordersRes)
  const counts = unwrapApi(countsRes) ?? {}
  return { orders: items.map(normalizeOrder), summary: {
    pending: counts.pending ?? 0, preparing: counts.preparing ?? 0,
    ready: counts.packed ?? 0, delivering: counts.inDelivery ?? 0,
  } }
}

export const getById = async (id) => {
  
  return normalizeDetail(unwrapApi(await axiosClient.get(`/outbound-orders/${id}`)))
}

export const getStatusCounts = async (params) => unwrapApi(await axiosClient.get('/outbound-orders/status-counts', { params }))

export const updateStatus = async (id, status) => {
  
  const endpoints = {
    PICKING: 'start-preparing', PREPARING: 'start-preparing',
    PACKED: 'mark-packed', HANDED_OVER: 'mark-in-delivery', IN_DELIVERY: 'mark-in-delivery',
    DELIVERED: 'mark-delivered', RETURNED: 'mark-returned',
  }
  const endpoint = endpoints[status]
  if (!endpoint) throw new Error('Backend không hỗ trợ chuyển trạng thái sang ' + status + '.')
  return normalizeOrder(unwrapApi(await axiosClient.patch('/outbound-orders/' + id + '/' + endpoint)))
}

export const updateActualQuantity = async (orderId, itemId, quantityActual, note) => unwrapApi(await axiosClient.patch('/outbound-orders/' + orderId + '/items/' + itemId + '/actual-quantity', { quantityActual, note }))

export const updateTracking = async (id, carrier, trackingCode) => normalizeOrder(unwrapApi(await axiosClient.patch('/outbound-orders/' + id + '/tracking', { carrier, trackingCode })))

export const getHandoverReport = async (id) => {
  
  return normalizeDetail(unwrapApi(await axiosClient.get('/outbound-orders/' + id + '/handover-report')))
}

export const reportShortage = (id, payload) => Promise.reject(new Error('Backend chưa có API báo cáo thiếu riêng; cần cập nhật số lượng thực tế từng mặt hàng.'))

export default { getAll, getFulfillment, getById, getStatusCounts, updateStatus, updateActualQuantity, updateTracking, getHandoverReport, reportShortage }
