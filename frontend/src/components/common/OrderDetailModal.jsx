import { outboundPaymentLabel, shippingFeeNotice } from '../../utils/outboundPayment'
import { Button, Modal, Table, Tag } from 'antd'
import { CheckCircleOutlined, CloseCircleOutlined, PlayCircleOutlined } from '@ant-design/icons'
import StatusTag from './StatusTag'
import { FULFILLMENT_STATUS } from '../../constants/statuses'
import { enumLabel } from '../../utils/enumLabels'
import DocumentPdfButton from './DocumentPdfButton'

const label = { fontSize: 11, color: '#727786', textTransform: 'uppercase' }

export default function OrderDetailModal({ order, onClose, onStart, reportMode = false }) {
  const items = order?.items ?? []
  const itemEnough = (item) => order?.status === 'PENDING' ? item.avail >= item.qty : (item.actual ?? 0) >= item.qty
  const enough = items.every(itemEnough)
  const totalQty = items.reduce((s, i) => s + i.qty, 0)

  const columns = [
    {
      title: 'MÃ SKU / TÊN SẢN PHẨM',
      render: (_, r) => <div><span className="mono-link">{r.sku}</span><div className="text-muted">{r.name}</div></div>,
    },
    { title: 'VỊ TRÍ BIN/RACK', dataIndex: 'bin', render: (v) => <span className="code-chip">{v}</span> },
    { title: 'SL YÊU CẦU (REQ)', dataIndex: 'qty', align: 'center', render: (v, r) => <b>{v} {r.unit}</b> },
    {
      title: order?.status === 'PENDING' ? 'TỒN CÓ THỂ XUẤT' : 'TỒN KHẢ DỤNG CÒN LẠI', dataIndex: 'avail', align: 'center',
      render: (v, r) => <b>{v} {r.unit}</b>,
    },
    {
      title: 'ĐỐI SOÁT', align: 'center',
      render: (_, r) => (itemEnough(r) ? <Tag color="success">Đủ</Tag> : <Tag color="error">Thiếu</Tag>),
    },
    { title: 'SL THỰC SOẠN', align: 'center', render: (_, r) => <b>{r.actual == null ? '—' : `${r.actual} ${r.unit}`}</b> },
  ]

  return (
    <Modal
      open={!!order}
      onCancel={onClose}
      width={760}
      destroyOnClose
      title={
        <span>
          {reportMode ? 'Biên bản bàn giao' : 'Chi tiết yêu cầu xuất kho'} <span className="mono">{order?.id}</span>{' '}
          {order?.urgent && <Tag color="error">Ưu tiên SLA</Tag>}
        </span>
      }
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <span style={{ display: 'inline-flex', gap: 8 }}>
            <Button onClick={onClose}>Đóng</Button>
            {order && <DocumentPdfButton resource="outbound-orders" id={order.orderId} filename={`phieu-xuat-${order.id}.pdf`} />}
            {!reportMode && order?.status === 'PENDING' && (
              <Button type="primary" icon={<PlayCircleOutlined />} onClick={onStart}>Bắt đầu lấy hàng</Button>
            )}
          </span>
        </div>
      }
    >
      {order && (
        <>
          <div className="text-muted" style={{ marginBottom: 12 }}>
            Tạo lúc {order.createdAt} • Khách hàng: {order.customer}{order.contract && ` (HĐ: ${order.contract})`}
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(280px, 1fr))', gap: 16, background: '#eff4ff', padding: 12, borderRadius: 8, marginBottom: 16 }}>
            <div>
              <div style={label}>Thông tin người nhận & Địa chỉ</div>
              <b>{order.receiver}{order.phone && ` - ${order.phone}`}</b>
              <div className="text-muted">{order.carrierCode === 'SELF_PICKUP' ? 'Nhận tại kho SGU' : order.address}</div>
              <div>Thu tiền hàng: {outboundPaymentLabel(order)}</div>
              {order.paymentMethod === 'COD' && <div>Số tiền hàng thu hộ: {Number(order.cod).toLocaleString('vi-VN')} đ</div>}
              {order.carrierCode !== 'SELF_PICKUP' && <div className="text-muted">{shippingFeeNotice}</div>}
              {order.carrierCode === 'SELF_PICKUP'
                ? <div className="text-muted">Hình thức: Nhận tại kho</div>
                : <><div className="text-muted">Hình thức: Giao hàng</div><div className="mono text-muted">Đơn vị vận chuyển: {enumLabel(order.carrier)} (Mã: {order.tracking})</div></>}
            </div>
            <div>
              <div style={label}>Trạng thái & Kiểm tra số lượng</div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
                <StatusTag map={FULFILLMENT_STATUS} status={order.status} label={order.pickupCompleted ? 'Đã nhận tại kho' : undefined} />
                {enough
                  ? <span style={{ color: '#006767', fontWeight: 500 }}><CheckCircleOutlined /> {order.status === 'PENDING' ? 'Tồn có thể xuất' : 'Số lượng đã soạn'}: ĐỦ HÀNG</span>
                  : <span style={{ color: '#ba1a1a', fontWeight: 500 }}><CloseCircleOutlined /> {order.status === 'PENDING' ? 'Tồn có thể xuất' : 'Số lượng đã soạn'}: CHƯA ĐỦ</span>}
              </div>
            </div>
          </div>

          <div style={{ display: 'flex', justifyContent: 'space-between', marginBottom: 8 }}>
            <b>{reportMode ? 'Danh sách hàng bàn giao' : 'Danh sách SKU & Đối soát tồn khả dụng trước khi xuất'}</b>
            <span className="text-muted mono">Tổng: {String(items.length).padStart(2, '0')} SKU ({String(totalQty).padStart(2, '0')} đơn vị)</span>
          </div>
          <Table rowKey={(item) => item.itemId ?? item.sku} size="small" columns={columns} dataSource={items} pagination={{ pageSize: 10, showSizeChanger: false }} scroll={{ x: 840 }} />
        </>
      )}
    </Modal>
  )
}
