import { useEffect, useState } from 'react'
import { Alert, Modal, Spin, Table, Tag, message } from 'antd'
import servicePlanApi from '../../api/servicePlanApi'
import { formatCurrency } from '../../utils/formatCurrency'
import { formatNumber } from '../../utils/customerFormatters'

const PLAN_LABELS = {
  STANDARD: 'STANDARD',
  PRO: 'PRO',
  ENTERPRISE: 'ENTERPRISE',
}

export default function ServicePlansModal({ open, onClose }) {
  const [plans, setPlans] = useState([])
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    if (!open) return
    let active = true
    setLoading(true)
    servicePlanApi.getAll()
      .then(rows => { if (active) setPlans(rows) })
      .catch(() => { if (active) message.error('Không tải được danh sách gói dịch vụ') })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [open])

  return <Modal open={open} onCancel={onClose} title="Các gói dịch vụ đang áp dụng" width={760} footer={null}>
    <Alert
      type="info"
      showIcon
      style={{ marginBottom: 16 }}
      title="Ba gói dịch vụ được cấu hình cố định. Phí thuê đã gồm xử lý nhập/xuất tiêu chuẩn; chưa gồm VAT và vận chuyển."
    />
    <Table
      rowKey="code"
      size="small"
      loading={loading}
      dataSource={plans}
      pagination={false}
      locale={{ emptyText: loading ? <Spin /> : 'Chưa có gói dịch vụ đang áp dụng' }}
      columns={[
        { title: 'GÓI DỊCH VỤ', dataIndex: 'code', render: code => PLAN_LABELS[code] ?? code },
        { title: 'SỨC CHỨA', dataIndex: 'capacityM3', align: 'right', render: value => `${formatNumber(value)} m³` },
        { title: 'PHÍ THUÊ / THÁNG', dataIndex: ['monthlyFee', 'unitPrice'], align: 'right', render: value => value == null ? '—' : formatCurrency(value) },
        { title: 'THỜI HẠN', dataIndex: 'contractMonths', align: 'center', render: value => `${value} tháng` },
        { title: 'TRẠNG THÁI', align: 'center', render: () => <Tag color="green">Đang áp dụng</Tag> },
      ]}
    />
  </Modal>
}
