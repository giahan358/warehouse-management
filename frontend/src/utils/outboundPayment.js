import { enumLabel } from './enumLabels';

export const outboundPaymentLabel = (order) => {
  if (order.carrierCode === 'SELF_PICKUP' || order.carrier === 'SELF_PICKUP') return 'Không thu hộ — nhận tại kho';
  if (!order.paymentMethod || ['VNPAY', 'PAID_EXTERNALLY', 'NO_CHARGE'].includes(order.paymentMethod)) return enumLabel('NO_COLLECTION');
  return enumLabel(order.paymentMethod);
};
export const shippingFeeNotice = 'Phí vận chuyển được thanh toán trực tiếp với đơn vị vận chuyển, chưa bao gồm trong số tiền thu hộ.';
