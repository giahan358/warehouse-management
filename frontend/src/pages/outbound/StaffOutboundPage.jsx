import { outboundPaymentLabel } from '../../utils/outboundPayment'
import OutboundActions from '../../components/forms/OutboundActions'
import { useEffect, useMemo, useState } from 'react'
import { Button, Input, Modal, Select, Table, message } from 'antd'
import {
  CarOutlined, CheckSquareOutlined, ClockCircleOutlined, EyeOutlined,
  InboxOutlined, SearchOutlined, ShoppingOutlined, SendOutlined,
} from '@ant-design/icons'
import outboundApi from '../../api/outboundApi'
import metaApi from '../../api/metaApi'
import PageHeader from '../../components/common/PageHeader'
import SegmentedBar from '../../components/common/SegmentedBar'
import StatusTag from '../../components/common/StatusTag'
import OrderDetailModal from '../../components/common/OrderDetailModal'
import { FULFILLMENT_NEXT, FULFILLMENT_STATUS } from '../../constants/statuses'
import { enumLabel } from '../../utils/enumLabels'

export default function StaffOutboundPage() {
  const [rows, setRows] = useState([])
  const [summary, setSummary] = useState({ pending: 0, preparing: 0, ready: 0, delivering: 0 })
  const [loading, setLoading] = useState(true)
  const [keyword, setKeyword] = useState('')
  const [detailOrder, setDetailOrder] = useState(null)
  const [trackingOrder, setTrackingOrder] = useState(null)
  const [trackingForm, setTrackingForm] = useState({ carrier: undefined, trackingCode: '' })
  const [carrierOptions, setCarrierOptions] = useState([])

  const load = async () => {
    try {
      const d = await outboundApi.getFulfillment()
      setRows(d.orders)
      setSummary(d.summary)
    } catch (error) {
      message.error(error?.response?.data?.message ?? error.message ?? 'Không tải được danh sách đơn xuất kho')
    } finally { setLoading(false) }
  }
  useEffect(() => { load() }, [])
  useEffect(() => {
    metaApi.getOptions().then((options) => {
      setCarrierOptions((options?.carriers ?? []).map((carrier) => ({
        value: carrier,
        label: enumLabel(carrier),
      })))
    }).catch((error) => message.error(error?.response?.data?.message ?? 'Không tải được danh sách đơn vị vận chuyển'))
  }, [])

  const filtered = useMemo(() => {
    const kw = keyword.trim().toLowerCase()
    return rows.filter(
      (r) => !kw || [r.id, r.customer, r.receiver, r.tracking].some((v) => v?.toLowerCase().includes(kw)),
    )
  }, [rows, keyword])

  // PATCH /outbound-orders/{id}/status — chỉ đi tới 1 bước kế tiếp
  const advance = async (order, to) => {
    const next = to ?? FULFILLMENT_NEXT[order.status]
    if (!next) return
    try {
      const updated = await outboundApi.updateStatus(order.orderId ?? order.id, next)
      const savedStatus = updated?.status ?? next
      await load()
      if (updated?.pickupCompleted) { message.success(`${order.id}: Đã nhận tại kho`); return }
      message.success(`${order.id}: ${FULFILLMENT_STATUS[order.status]?.label ?? order.status} → ${FULFILLMENT_STATUS[savedStatus]?.label ?? savedStatus}`)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không cập nhật được trạng thái đơn')
    }
  }

  const openTracking = async (order) => {
    try {
      const latest = await outboundApi.getById(order.orderId ?? order.id)
      setTrackingOrder(latest)
      setTrackingForm({ carrier: latest.carrierCode ?? undefined, trackingCode: latest.tracking === '—' ? '' : latest.tracking ?? '' })
    } catch (error) {
      message.error(error?.response?.data?.message ?? 'Không tải được chi tiết đơn xuất')
    }
  }

  const submitTracking = async () => {
    if (!trackingForm.carrier || !trackingForm.trackingCode.trim()) return message.error('Vui lòng chọn đơn vị vận chuyển và nhập mã vận đơn')
    try {
      const id = trackingOrder.orderId ?? trackingOrder.id
      await outboundApi.updateTracking(id, trackingOrder.carrierCode, trackingForm.trackingCode.trim())
      await outboundApi.updateStatus(id, 'IN_DELIVERY')
      setTrackingOrder(null)
      await load()
      message.success(`Đã cập nhật vận đơn và bàn giao ${trackingOrder.id} cho đơn vị vận chuyển`)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không cập nhật được vận đơn/bàn giao')
    }
  }

  const actions = (r) => {
    switch (r.status) {
      case 'PENDING':
        return (
          <span style={{ display: 'inline-flex', gap: 12, alignItems: 'center' }}>
            <a onClick={() => advance(r)}>Bắt đầu lấy</a>
          </span>
        )
      case 'PICKING':
        return <Button type="primary" size="small" onClick={() => advance(r)}>Xác nhận đóng gói</Button>
      case 'PACKED':
        return r.carrierCode === 'SELF_PICKUP'
          ? <Button size="small" onClick={() => Modal.confirm({ title: 'Xác nhận nhận tại kho', content: 'Xác nhận đã bàn giao hàng cho người nhận tại kho?', okText: 'Đã bàn giao', cancelText: 'Hủy', onOk: () => advance(r, 'DELIVERED') })}>Xác nhận đã nhận tại kho</Button>
          : <Button size="small" icon={<InboxOutlined />} onClick={() => openTracking(r)}>Bàn giao cho ĐVVC</Button>
      case 'IN_DELIVERY':
        return <span style={{ display: 'inline-flex', gap: 8 }}>
          <Button size="small" onClick={() => advance(r, 'DELIVERED')}>Đã giao</Button>
          <Button size="small" danger onClick={() => advance(r, 'RETURNED')}>Hoàn hàng</Button>
        </span>
      default:
        return null
    }
  }

  const columns = [
    { title: 'THU TIỀN HÀNG', render: (_, r) => outboundPaymentLabel(r), width: 220 },
 {title:'Thao tác đơn xuất',width:220,render:(_,r) => <OutboundActions order={r} onDone={load} />},
    {
      title: 'MÃ ĐƠN XUẤT / THỜI GIAN', width: 190,
      render: (_, r) => <div><span className="mono-link">{r.id}</span><div className="text-muted"><ClockCircleOutlined /> {r.createdAt}</div></div>,
    },
    { title: 'KHÁCH HÀNG ỦY THÁC', dataIndex: 'customer', render: (v) => <b>{v}</b> },
    {
      title: 'NGƯỜI NHẬN & ĐỊA CHỈ', width: 280,
      render: (_, r) => <div>{r.receiver}{r.phone && ` - ${r.phone}`}<div className="text-muted">{r.address}</div></div>,
    },
    { title: 'MẶT HÀNG', dataIndex: 'itemsLabel' },
    {
      title: 'ĐƠN VỊ VẬN CHUYỂN (3PL)', width: 200,
      render: (_, r) => <div><span className={`code-chip${r.carrierTone === 'gray' ? ' gray' : ''}`}><CarOutlined /> {r.carrier}</span><div className="mono text-muted">{r.tracking}</div></div>,
    },
    { title: 'TRẠNG THÁI QUY TRÌNH', dataIndex: 'status', render: (v, r) => <StatusTag map={FULFILLMENT_STATUS} status={v} label={r.pickupCompleted ? 'Đã nhận tại kho' : undefined} /> },
    {
      title: 'THAO TÁC NHÂN VIÊN', align: 'right', width: 250,
      render: (_, r) => (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }}>
          <EyeOutlined style={{ color: '#0057c2', cursor: 'pointer' }} onClick={async () => {
            try { setDetailOrder(await outboundApi.getById(r.orderId ?? r.id)) }
            catch (error) { message.error(error?.response?.data?.message ?? 'Không tải được chi tiết đơn xuất') }
          }} />
          {actions(r)}
        </span>
      ),
    },
  ]

  const stepCards = [
    { eyebrow: 'BƯỚC 1 • Chờ xử lý', title: 'Chờ lấy hàng ca trực', value: summary.pending, unit: 'đơn hàng chờ soạn', color: '#ba1a1a', icon: <ClockCircleOutlined />, bg: '#ffdad6', pct: 40 },
    { eyebrow: 'BƯỚC 2 • PREPARING', title: 'Soạn đồ & Đóng gói', value: summary.preparing, unit: 'đơn tại bàn phân loại', color: '#0057c2', icon: <CheckSquareOutlined />, bg: '#dce9ff', pct: 30 },
    { eyebrow: 'BƯỚC 3 • SẴN SÀNG XUẤT', title: 'Chờ bàn giao cho ĐVVC', value: summary.ready, unit: 'đơn vị đã dán tem hoàn chỉnh', color: '#006767', icon: <ShoppingOutlined />, bg: '#dce9ff', pct: 70 },
    { eyebrow: 'BƯỚC 4 • IN_DELIVERY', title: 'Đã nạp xe & Giao hàng', value: summary.delivering, unit: 'đơn giao xe thành công', color: '#0b1c30', icon: <SendOutlined />, bg: '#dce9ff', pct: 100 },
  ]

  const deliveryRows = rows.filter((r) => FULFILLMENT_NEXT[r.status] || r.status === 'IN_DELIVERY')

  return (
    <div className="page">
      <PageHeader
        eyebrow="XUẤT KHO / XỬ LÝ YÊU CẦU XUẤT HÀNG"
        title="Chuẩn bị hàng & Xuất kho"
      />

      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(220px, 1fr))', gap: 16, marginBottom: 16 }}>
        {stepCards.map((c) => (
          <div key={c.eyebrow} className="step-card">
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
              <div>
                <div className="step-eyebrow" style={{ color: c.color }}>{c.eyebrow}</div>
                <div style={{ fontWeight: 600 }}>{c.title}</div>
              </div>
              <div className="stat-icon" style={{ background: c.bg, color: c.color }}>{c.icon}</div>
            </div>
            <div style={{ margin: '8px 0' }}>
              <span className="step-value" style={{ color: c.color }}>{c.value}</span>{' '}
              <span className="text-muted">{c.unit}</span>
            </div>
            <SegmentedBar parts={[{ value: c.pct, color: c.color }]} height={4} />
          </div>
        ))}
      </div>

      <div className="card-flat">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8, marginBottom: 12 }}>
          <b>Đơn xuất kho cần xử lý <span className="chip">{rows.length}</span></b>
          <div style={{ display: 'flex', gap: 8 }}>
            <Input allowClear style={{ width: 260 }} prefix={<SearchOutlined />} placeholder="Tìm theo mã OUT, SKU..." value={keyword} onChange={(e) => setKeyword(e.target.value)} />
          </div>
        </div>
        <Table
          rowKey="id" loading={loading} columns={columns} dataSource={filtered} scroll={{ x: 1200 }}
          rowClassName={(r) => (r.shortage && r.status === 'PENDING' ? 'row-danger' : '')}
          pagination={{ pageSize: 10, total: filtered.length, showSizeChanger: false, showTotal: (t, range) => `Hiển thị ${range[0]}–${range[1]} / ${t} đơn chờ xuất` }}
        />
      </div>

      <div className="card-flat">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <b style={{ fontSize: 15 }}><CarOutlined /> Theo dõi tiến độ giao hàng</b>
            <div className="text-muted">Cập nhật tiến độ giao hàng cho các đơn chuẩn bị xuất (theo quy định: chỉ cập nhật trạng thái đơn, không thay đổi tồn kho tùy ý hay tạo thanh toán).</div>
          </div>
          <span className="chip">Tổng: {String(deliveryRows.length).padStart(2, '0')} đơn xuất</span>
        </div>
        <Table
          style={{ marginTop: 12 }} rowKey="id" size="small" pagination={{ pageSize: 10, showSizeChanger: false }} dataSource={deliveryRows} scroll={{ x: 900 }}
          columns={[
            { title: 'MÃ ĐƠN XUẤT', dataIndex: 'id', render: (v) => <span className="mono-link">{v}</span> },
            { title: 'KHÁCH HÀNG / NGƯỜI NHẬN', render: (_, r) => <span>{r.customer} / {r.receiver}</span> },
            { title: 'ĐƠN VỊ VẬN CHUYỂN (3PL)', render: (_, r) => <span>{r.carrier} ({r.tracking})</span> },
            {
              title: 'TRẠNG THÁI HIỆN TẠI', width: 220,
              render: (_, r) => {
                const next = r.carrierCode === 'SELF_PICKUP' && r.status === 'PACKED' ? 'DELIVERED' : FULFILLMENT_NEXT[r.status]
                return (
                  <Select
                    size="small" style={{ width: 190 }} value={r.status} disabled={!next || r.status === 'PACKED'}
                    onChange={(to) => advance(r, to)}
                    options={[
                      { value: r.status, label: r.pickupCompleted ? 'Đã nhận tại kho' : FULFILLMENT_STATUS[r.status].label },
                      ...(next ? [{ value: next, label: `→ ${r.carrierCode === 'SELF_PICKUP' && next === 'DELIVERED' ? 'Đã nhận tại kho' : FULFILLMENT_STATUS[next].label}` }] : []),
                    ]}
                  />
                )
              },
            },
            { title: 'MẶT HÀNG', dataIndex: 'itemsLabel', align: 'right' },
            { title: 'THÔNG BÁO EMAIL', render: (_, r) => <OutboundActions order={r} onDone={load} /> },
          ]}
        />
      </div>

      <OrderDetailModal
        order={detailOrder}
        onClose={() => setDetailOrder(null)}
        onStart={async () => { await advance(detailOrder); setDetailOrder(null) }}
      />

      <Modal open={!!trackingOrder} title={`Cập nhật vận đơn & bàn giao ${trackingOrder?.id ?? ''}`}
        okText="Lưu và bàn giao" cancelText="Hủy" onCancel={() => setTrackingOrder(null)} onOk={submitTracking}>
        <div style={{ fontWeight: 600, marginBottom: 4 }}>Đơn vị vận chuyển</div>
        <Select style={{ width: '100%', marginBottom: 12 }} placeholder="Chọn đơn vị vận chuyển"
          disabled value={trackingOrder?.carrierCode} options={carrierOptions}
          onChange={(carrier) => setTrackingForm((form) => ({ ...form, carrier }))} />
        <div style={{ fontWeight: 600, marginBottom: 4 }}>Mã vận đơn</div>
        <Input value={trackingForm.trackingCode} placeholder="Nhập mã vận đơn"
          onChange={(event) => setTrackingForm((form) => ({ ...form, trackingCode: event.target.value }))} />
      </Modal>

    </div>
  )
}
