import { Alert, Descriptions, Typography } from 'antd'
import { formatCurrency } from '../../utils/formatCurrency'
import { formatNumber } from '../../utils/customerFormatters'

function formatPlanFee(fee) {
  return fee ? `${formatCurrency(Number(fee.unitPrice))}/${fee.unit}` : 'Chưa cấu hình giá'
}

export default function ServicePlanDetails({ plan, showCapacity = true }) {
  if (!plan) return null
  return <div style={{ background: '#f0f5ff', border: '1px solid #d6e4ff', borderRadius: 10, padding: 16, marginBottom: 20 }}>
    <Typography.Title level={5} style={{ marginTop: 0 }}>Thông tin gói {plan.code}</Typography.Title>
    <Descriptions size="small" column={1}>
      {showCapacity && <Descriptions.Item label="Dung tích được cấp">{formatNumber(plan.capacityM3)} m³</Descriptions.Item>}
      <Descriptions.Item label="Phí thuê kho theo tháng">{formatPlanFee(plan.monthlyFee)}</Descriptions.Item>
      {plan.monthlyFee && Number(plan.capacityM3) > 0 && <Descriptions.Item label="Đơn giá gói quy đổi">{formatCurrency(Number(plan.monthlyFee.unitPrice) / Number(plan.capacityM3))}/m³/tháng</Descriptions.Item>}
      <Descriptions.Item label="Phí xử lý nhập">Đã bao gồm trong tiền thuê</Descriptions.Item>
      <Descriptions.Item label="Phí xử lý xuất">Đã bao gồm trong tiền thuê</Descriptions.Item>
      <Descriptions.Item label="Thời hạn hợp đồng mặc định">{plan.contractMonths} tháng, thanh toán theo tháng</Descriptions.Item>
    </Descriptions>
    <Typography.Paragraph type="secondary" style={{ marginBottom: 0 }}>
      Phí thuê tháng áp dụng cho dung tích của gói, kể cả khi chưa dùng hết. Đã bao gồm xử lý nhập/xuất kho tiêu chuẩn. Đơn giá chưa bao gồm VAT và vận chuyển. Trả trước từng kỳ một tháng kể từ ngày kích hoạt.
    </Typography.Paragraph>
    {!plan.monthlyFee && <Alert type="info" showIcon style={{ marginTop: 12 }} title="Phí thuê tháng chưa được cấu hình. Vui lòng liên hệ Admin để xác nhận mức phí áp dụng." />}
  </div>
}
