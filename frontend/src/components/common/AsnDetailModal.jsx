import { useEffect, useState } from 'react'
import { Button, Modal, Table, message } from 'antd'
import { CheckSquareOutlined, InfoCircleOutlined } from '@ant-design/icons'
import inboundApi from '../../api/inboundApi'
import { formatNumber } from '../../utils/formatCurrency'
import { enumLabel } from '../../utils/enumLabels'
import DocumentPdfButton from './DocumentPdfButton'
import { canCountReceipt } from '../../utils/inboundWorkflow'

const label = { fontSize: 11, color: '#727786', textTransform: 'uppercase' }

export default function AsnDetailModal({ open, receiptId, onClose, onCount, onCheckin, readOnly = false }) {
  // Lưu kết quả kèm id; chỉ setState trong callback của API, không setState đồng bộ trong effect
  const [result, setResult] = useState({ id: null, data: null })

  useEffect(() => {
    if (!open || !receiptId) return
    let cancelled = false
    inboundApi.getAsnDetail(receiptId).then((data) => {
      if (!cancelled) setResult({ id: receiptId, data })
    }).catch((error) => message.error(error?.response?.data?.message ?? error.message ?? 'Không tải được chi tiết phiếu ASN'))
    return () => { cancelled = true }
  }, [open, receiptId])

  const asn = result.id === receiptId ? result.data : null
  const loading = open && !asn
  const canCount = canCountReceipt(asn)

  const columns = [
    { title: 'STT', width: 60, render: (_, __, i) => String(i + 1).padStart(2, '0') },
    { title: 'MÃ SKU', dataIndex: 'sku', render: (v) => <span className="mono-link">{v}</span> },
    { title: 'TÊN SẢN PHẨM', dataIndex: 'name' },
    { title: 'ĐƠN VỊ', dataIndex: 'unit' },
    { title: 'SL DỰ KIẾN', dataIndex: 'expected', align: 'right', render: (v) => <b className="mono">{formatNumber(v)}</b> },
    {
      title: 'SL THỰC ĐẾM', dataIndex: 'actual', align: 'right',
      render: (v) => (v == null ? <span className="text-muted">-- (Chờ đếm)</span> : <b className="mono">{formatNumber(v)}</b>),
    },
    { title: 'VỊ TRÍ DỰ KIẾN', dataIndex: 'bin', align: 'center', render: (v) => <span className="code-chip">{v}</span> },
  ]

  return (
    <Modal
      open={open}
      onCancel={onClose}
      width={900}
      destroyOnClose
      title={
        <span>
          Chi tiết Phiếu Nhập Kho ASN: <span className="mono">{asn?.id ?? receiptId}</span>{' '}
          {asn && <span className="chip">{enumLabel(asn.status)}</span>}
        </span>
      }
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <Button onClick={onClose}>Đóng</Button>
          {asn && <DocumentPdfButton resource="inbound-receipts" id={asn.receiptId ?? receiptId} filename={`phieu-nhap-${asn.id}.pdf`} />}
          {!readOnly && <span style={{ display: 'inline-flex', gap: 8 }}>
            {asn?.status === 'SCHEDULED' && onCheckin && <Button onClick={onCheckin}>Check-in vào Dock</Button>}
            <Button type="primary" icon={<CheckSquareOutlined />} disabled={!canCount} onClick={() => { if (canCount) onCount?.() }}>
              Vào màn hình Kiểm đếm & Nhập SL thực tế
            </Button>
          </span>}
        </div>
      }
    >
      <div className="text-muted" style={{ marginBottom: 12 }}>
        Khách hàng: {asn ? `${asn.customer} (${asn.customerCode})` : '...'}
      </div>
      <div style={{ marginBottom: 12 }}>
        Người kiểm đếm & xác nhận: <b>{asn?.confirmedByName || (asn?.confirmedBy ? `Tài khoản #${asn.confirmedBy}` : 'Chưa xác nhận')}</b>
        {asn?.confirmedByRole && <span> · {enumLabel(asn.confirmedByRole)}</span>}
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 12, background: '#eff4ff', padding: 12, borderRadius: 8, marginBottom: 16 }}>
        <div>
          <div style={label}>Thông tin phương tiện</div>
          <b>{asn?.vehicle ?? '--'}</b>
        </div>
        <div>
          <div style={label}>Thời gian dự kiến & Cửa Dock</div>
          <b>{asn?.window ?? '--'}</b>
          <div style={{ color: '#0057c2', fontWeight: 600, fontSize: 12 }}>Dock tiếp nhận: {asn?.dock ?? '--'}</div>
        </div>
        <div>
          <div style={label}>Quy mô lô hàng</div>
          <b>{asn ? `Tổng ${formatNumber(asn.totalPackages)} đơn vị` : '--'}</b>
          <div style={{ color: '#006767', fontWeight: 600, fontSize: 12 }}>{asn?.weightNote}</div>
        </div>
      </div>

      <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
        <b>Danh sách hàng hóa khai báo theo ASN</b>
        <span className="text-muted">{asn?.lines.length ?? 0} SKU khai báo</span>
      </div>
      <Table rowKey="sku" size="small" loading={loading} columns={columns} dataSource={asn?.lines ?? []} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 760 }} />

      {!readOnly && <div style={{ marginTop: 16, padding: 8, background: '#e6f0ff', borderRadius: 8, fontSize: 13 }}>
        <InfoCircleOutlined style={{ color: '#0057c2' }} /> {canCount
          ? 'Bước tiếp theo: tìm SKU trong phiếu, nhập số lượng thực đếm và ghi nhận chênh lệch nếu có.'
          : asn && ['SCHEDULED', 'RECEIVING'].includes(asn.status)
            ? 'Cần chọn Dock và xác nhận check-in thành công trước khi vào màn hình kiểm đếm.'
            : 'Chỉ phiếu đang tiếp nhận và đã có Dock mới được kiểm đếm.'}
      </div>}
    </Modal>
  )
}
