import { useEffect, useState, useCallback } from 'react'
import { Button, Form, Input, Modal, Select, Space, Table, message } from 'antd'
import { PlusCircleOutlined, SearchOutlined, CarOutlined, ReloadOutlined } from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import inboundApi, { normalizeReceipt } from '../../api/inboundApi'
import PageHeader from '../../components/common/PageHeader'
import StatusTag from '../../components/common/StatusTag'
import { INBOUND_STATUS } from '../../constants/statuses'
import { enumLabel } from '../../utils/enumLabels'
import { formatNumber } from '../../utils/formatCurrency'
import AsnCreateModal from '../../components/forms/AsnCreateModal'
import AsnDetailModal from '../../components/common/AsnDetailModal'
import vehicleApi from '../../api/vehicleApi'
import { canCountReceipt } from '../../utils/inboundWorkflow'

const DOCK_OPTIONS = [
  { value: 'D-01', label: 'Dock D-01 · Hàng nhẹ' },
  { value: 'D-02', label: 'Dock D-02 · Điện tử' },
  { value: 'D-03', label: 'Dock D-03 · Hàng cồng kềnh' },
  { value: 'D-Cold', label: 'Dock lạnh C-01' },
]

const dockColor = { 'Dock D-01': '#0057c2', 'Dock D-02': '#727786', 'Dock D-03': '#006767' }

export default function InboundListPage({ staff = false }) {
  const navigate = useNavigate()
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(true)
  const [range, setRange] = useState('all')
  const [keyword, setKeyword] = useState('')
  const [customer, setCustomer] = useState('all')
  const [status, setFilterStatus] = useState('all')
  const [dock, setDock] = useState('all')
  const [createOpen, setCreateOpen] = useState(false)
  const [detailReceiptId, setDetailReceiptId] = useState(null)
  const [rejecting, setRejecting] = useState(null)
  const [rejectBusy, setRejectBusy] = useState(false)
  const [rejectForm] = Form.useForm()
  const [checkin, setCheckin] = useState(null)
  const [vehicles, setVehicles] = useState([])
  const [checkinVehicleId, setCheckinVehicleId] = useState(null)
  const [checkinDockCode, setCheckinDockCode] = useState(null)
  const [checkinBusy, setCheckinBusy] = useState(false)

  const load = useCallback(async () => {
    try {
      setRows(await (staff ? inboundApi.getSchedule : inboundApi.getAll)({ page: 0, size: 100 }))
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error.message ?? 'Không tải được danh sách phiếu nhập')
    } finally { setLoading(false) }
  }, [staff])

  useEffect(() => {
    let active = true
    Promise.resolve().then(() => { if (active) return load() })
    return () => { active = false }
  }, [load])
  useEffect(() => {
    vehicleApi.getVehicles().then(setVehicles).catch(() => message.error('Không tải được danh sách xe'))
  }, [])

  const doCheckin = async () => {
    if (!checkin || checkinBusy) return
    const selectedDock = checkin.dock || checkinDockCode
    if (!selectedDock) { message.warning('Vui lòng chọn cửa Dock tiếp nhận'); return }
    setCheckinBusy(true)
    try {
      await inboundApi.startReceipt(checkin.receiptId ?? checkin.id, selectedDock, checkinVehicleId)
      message.success('Đã bắt đầu tiếp nhận phiếu nhập kho')
      setCheckin(null)
      await load()
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error.message ?? 'Không thể check-in phiếu nhập')
    } finally { setCheckinBusy(false) }
  }

  const customers = [...new Set(rows.map((row) => row.customer).filter((value) => value && value !== '—'))]
  const docks = [...new Set(rows.map((row) => row.dock).filter(Boolean))]
  const filteredRows = rows.filter((row) => {
    const query = keyword.trim().toLowerCase()
    const matchesKeyword = !query || `${row.id} ${row.customer} ${row.truck}`.toLowerCase().includes(query)
    const matchesDate = (() => {
      if (range === 'all') return true
      const date = row.expectedAt ? new Date(row.expectedAt) : (() => {
        const match = String(row.time ?? '').match(/^(\d{2})\/(\d{2})\/(\d{4})(?:\s+(\d{2}):(\d{2}))?$/)
        return match ? new Date(Number(match[3]), Number(match[2]) - 1, Number(match[1]), Number(match[4] ?? 0), Number(match[5] ?? 0)) : null
      })()
      if (!date || Number.isNaN(date.getTime())) return false
      const now = new Date()
      const today = new Date(now.getFullYear(), now.getMonth(), now.getDate())
      if (range === 'today') return date >= today && date < new Date(today.getTime() + 86400000)
      if (range === '7d') return date >= new Date(today.getTime() - 6 * 86400000) && date < new Date(today.getTime() + 86400000)
      return date.getFullYear() === now.getFullYear() && date.getMonth() === now.getMonth()
    })()
    return matchesKeyword && matchesDate && (customer === 'all' || row.customer === customer)
      && (status === 'all' || row.status === status) && (dock === 'all' || row.dock === dock)
  })

  const setStatus = async (id, status, reason) => {
    const row = rows.find((item) => item.id === id)
    if (!row) return
    try {
      const receiptId = row.receiptId ?? row.id
      if (status === 'RECEIVING') await inboundApi.startReceipt(receiptId, row.dock)
      else await inboundApi.cancelReceipt(receiptId, { reason })
      await load()
      message.success(`Đã cập nhật phiếu ${id} sang ${INBOUND_STATUS[status]?.label ?? enumLabel(status)}`)
      return true
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không cập nhật được phiếu nhập')
      return false
    }
  }

  const columns = [
    {title:'Kiểm đếm',render:(_,r) => <Button size="small"
      disabled={!canCountReceipt(r) && !['CONFIRMED', 'CANCELLED'].includes(r.status)}
      title={!canCountReceipt(r) && ['SCHEDULED', 'RECEIVING'].includes(r.status) ? 'Cần check-in vào Dock trước khi kiểm đếm' : undefined}
      onClick={() => navigate('/staff/counting/'+(r.receiptId ?? r.id))}>Mở phiếu</Button>},
    {
      title: 'MÃ PHIẾU ASN', dataIndex: 'id',
      render: (v, r) => <span className="mono-link" style={r.status === 'CANCELLED' ? { color: '#727786' } : undefined}>{r.status === 'CANCELLED' && <span style={{ color: '#ba1a1a' }}>⊗ </span>}{v}</span>,
    },
    { title: 'KHÁCH HÀNG', dataIndex: 'customer' },
    {
      title: 'THỜI GIAN HẸN & XE',
      render: (_, r) => (
        <div className="mono" style={{ fontSize: 12 }}>
          {r.time}
          {r.truck && <div className="text-muted"><CarOutlined /> {r.truck}</div>}
        </div>
      ),
    },
    {
      title: 'CỬA DOCK & NHÂN SỰ', dataIndex: 'dock',
      render: (v) => v ? <span style={{ fontSize: 12 }}><span style={{ color: dockColor[v] }}>●</span> {v}</span> : <span className="text-muted">-- Chưa gán Dock --</span>,
    },
    {
      title: 'KHAI BÁO / THỰC TẾ', align: 'right',
      render: (_, r) => {
        const counted = r.actual != null && r.variance !== null && !['DRAFT', 'SCHEDULED'].includes(r.status)
        const diff = !counted ? null : Math.round((r.actual - r.declared) * 1000) / 1000
        const shortage = diff == null ? null : Math.max(0, -diff)
        return (
          <div className="mono" style={{ fontSize: 12 }}>
            {formatNumber(r.declared)} / <b>{!counted ? '—' : formatNumber(r.actual)}</b> đơn vị
            <div style={{ color: shortage > 0 ? '#ba1a1a' : undefined }}>Thiếu: {shortage == null ? '—' : formatNumber(shortage)} đơn vị</div>
            <div style={{ color: r.damaged > 0 ? '#ba1a1a' : undefined }}>Hỏng: {!counted ? '—' : formatNumber(r.damaged ?? 0)} đơn vị</div>
            {diff > 0 && <div style={{ color: '#ad6800' }}>Dư: {formatNumber(diff)} đơn vị</div>}
            {r.damaged > 0 && <div className="text-muted">{r.status === 'CONFIRMED' ? 'Nhập kho khả dụng' : 'Hàng tốt dự kiến nhập'}: {formatNumber(r.unloaded ?? r.actual - r.damaged)} đơn vị</div>}
          </div>
        )
      },
    },
    { title: 'TRẠNG THÁI', dataIndex: 'status', align: 'center', render: (v) => <StatusTag map={INBOUND_STATUS} status={v} /> },
    {
      title: '', align: 'right',
      render: (_, r) => {
        if (r.status === 'SCHEDULED') return <Button type="primary" size="small" onClick={() => {
          setCheckin(r); setCheckinVehicleId(r.vehicleId ?? null); setCheckinDockCode(r.dock ?? null)
        }}>Check-in vào Dock</Button>
        if (staff) return null
        if (r.status === 'RECEIVING') return (
          <Button type="link" danger onClick={() => { rejectForm.resetFields(); setRejecting(r) }}>Từ chối</Button>
        )
        return r.status === 'CONFIRMED' || r.status === 'CANCELLED'
          ? <a onClick={() => setDetailReceiptId(r.receiptId ?? r.id)}>Chi tiết</a>
          : <a className="text-muted">Chi tiết</a>
      },
    },
  ]

  return (
    <div className="page">
      <PageHeader
        eyebrow="PORTAL QUẢN TRỊ / VẬN HÀNH KHO / QUẢN LÝ PHIẾU NHẬP KHO (INBOUND)"
        title="Quản lý Nhập kho & Giám sát Tiếp nhận"
        tag="Kho SGU"
        extra={<Space>
          <Button icon={<ReloadOutlined />} onClick={() => { setLoading(true); load() }}>Làm mới</Button>
          {!staff && <Button type="primary" size="large" icon={<PlusCircleOutlined />} onClick={() => setCreateOpen(true)}>Tạo phiếu đăng ký nhập kho hộ khách hàng</Button>}
        </Space>}
      />

      <div className="card-flat" style={{ marginBottom: 16 }}>
        <Space wrap>
          <Input style={{ width: 260 }} value={keyword} onChange={(event) => setKeyword(event.target.value)} prefix={<SearchOutlined />} placeholder="Tìm mã NK-, số xe, chủ hàng..." allowClear />
          <Select style={{ width: 220 }} value={customer} onChange={setCustomer} options={[{ value: 'all', label: 'Tất cả chủ hàng B2B' }, ...customers.map((name) => ({ value: name, label: name }))]} />
          <Select style={{ width: 240 }} value={status} onChange={setFilterStatus}
            options={[{ value: 'all', label: 'Tất cả trạng thái' }, ...Object.entries(INBOUND_STATUS).map(([value, s]) => ({ value, label: s.label }))]} />
          <Select style={{ width: 160 }} value={dock} onChange={setDock} options={[{ value: 'all', label: 'Tất cả Dock' }, ...docks.map((value) => ({ value, label: value }))]} />
        </Space>
        <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: 12, alignItems: 'center' }}>
          <Space>
            <span className="text-muted">Thời gian:</span>
            {[['all', 'Tất cả'], ['today', 'Hôm nay'], ['7d', '7 ngày qua'], ['month', 'Tháng này']].map(([k, l]) => (
              <Button key={k} size="small" type={range === k ? 'primary' : 'text'} onClick={() => setRange(k)}>{l}</Button>
            ))}
          </Space>
        </div>
      </div>

        <Table rowKey="id" loading={loading} columns={columns} dataSource={filteredRows}
        rowClassName={(r) => (r.status === 'CANCELLED' ? 'row-danger' : '')}
        scroll={{ x: 1000 }}
        pagination={{ total: filteredRows.length, pageSize: 10, showSizeChanger: false, showTotal: (t) => `Tổng cộng ${t} phiếu nhập` }} />
      {!staff && <AsnCreateModal
        open={createOpen}
        onClose={() => setCreateOpen(false)}
        onCreated={(created) => {
          const receipt = created?.data?.data ?? created?.data ?? created
          setRows((current) => [normalizeReceipt(receipt), ...current])
        }}
      />}
      <AsnDetailModal
        open={detailReceiptId != null}
        receiptId={detailReceiptId}
        readOnly

        onClose={() => setDetailReceiptId(null)}
      />
      <Modal title="Từ chối phiếu nhập kho" open={rejecting != null}
        onCancel={() => { if (!rejectBusy) setRejecting(null) }}
        onOk={() => rejectForm.submit()} confirmLoading={rejectBusy} okText="Từ chối" cancelText="Đóng"
        okButtonProps={{ danger: true }}>
        <p>Phiếu: {rejecting?.id}</p>
        <Form form={rejectForm} layout="vertical" onFinish={async ({ reason }) => {
          if (rejectBusy || !rejecting) return
          setRejectBusy(true)
          try {
            if (await setStatus(rejecting.id, 'CANCELLED', reason.trim())) setRejecting(null)
          } finally { setRejectBusy(false) }
        }}>
          <Form.Item name="reason" label="Lý do từ chối"
            rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập lý do từ chối.' }, { max: 1000 }]}>
            <Input.TextArea rows={4} maxLength={1000} showCount placeholder="Nhập lý do từ chối tiếp nhận hàng" />
          </Form.Item>
        </Form>
      </Modal>
      <Modal title="Check-in xe vào Dock?" open={checkin != null}
        onCancel={() => { if (!checkinBusy) setCheckin(null) }}
        onOk={doCheckin} confirmLoading={checkinBusy} okText="Xác nhận" cancelText="Hủy"
        closable={!checkinBusy} maskClosable={!checkinBusy} keyboard={!checkinBusy}
        cancelButtonProps={{ disabled: checkinBusy }}>
        <p>Chuyển phiếu <b>{checkin?.id}</b> ({checkin?.customer}) sang <b>Đang tiếp nhận</b>. Khách hàng sẽ không thể hủy lịch nhập này nữa.</p>
        {checkin?.dock ? <p>Dock tiếp nhận: <b>{checkin.dock}</b></p> : <div style={{ marginBottom: 12 }}>
          <div style={{ marginBottom: 6 }}>Chọn cửa Dock tiếp nhận <span style={{ color: '#ba1a1a' }}>*</span></div>
          <Select disabled={checkinBusy} showSearch optionFilterProp="label" style={{ width: '100%' }}
            placeholder="Chọn Dock" value={checkinDockCode ?? undefined} onChange={setCheckinDockCode} options={DOCK_OPTIONS} />
        </div>}
        <div style={{ marginBottom: 6 }}>Chọn xe đã đến (nếu chưa chọn khi đăng ký)</div>
        <Select disabled={checkinBusy} allowClear showSearch optionFilterProp="label" style={{ width: '100%' }}
          placeholder="Chưa xác định xe" value={checkinVehicleId ?? undefined} onChange={setCheckinVehicleId}
          options={vehicles.map(vehicle => ({ value: vehicle.id, label: `${vehicle.plateNumber} · ${vehicle.vehicleType} · ${vehicle.carrierName}` }))} />
      </Modal>
    </div>
  )
}
