export const OUTBOUND_FILTERS = [
  { value: 'PENDING', label: 'Chờ xử lý', countKey: 'pending' },
  { value: 'PREPARING', label: 'Đang soạn hàng', countKey: 'preparing' },
  { value: 'PACKED', label: 'Đã đóng gói', countKey: 'packed' },
  { value: 'IN_DELIVERY', label: 'Đang giao', countKey: 'inDelivery' },
  { value: 'DELIVERED_TO_RECIPIENT', label: 'Đã giao', countKey: 'deliveredToRecipient' },
  { value: 'PICKED_UP', label: 'Đã nhận tại kho', countKey: 'pickedUp' },
  { value: 'RETURNED', label: 'Đã hoàn hàng', countKey: 'returned' },
  { value: 'CANCELLED', label: 'Đã hủy', countKey: 'cancelled' },
]

export const outboundFilterStatus = (order) => {
  if (order.status === 'DELIVERED') return (order.carrierCode ?? order.carrier) === 'SELF_PICKUP' ? 'PICKED_UP' : 'DELIVERED_TO_RECIPIENT'
  return order.status === 'PICKING' ? 'PREPARING' : order.status
}
