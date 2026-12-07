import { useEffect, useMemo, useState, useCallback } from 'react'
import { Button, Input, message, Progress, Select, Table, Tag } from 'antd'
import {
  CarOutlined, CheckCircleOutlined, ClockCircleOutlined, EyeOutlined,
  ReloadOutlined, SearchOutlined,
} from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import inboundApi from '../../api/inboundApi'
import vehicleApi from '../../api/vehicleApi'
import PageHeader from '../../components/common/PageHeader'
import StatusTag from '../../components/common/StatusTag'
import ConfirmModal from '../../components/common/ConfirmModal'
import { INBOUND_STATUS } from '../../constants/statuses'
import { enumLabel } from '../../utils/enumLabels'
import { formatNumber } from '../../utils/formatCurrency'

const TABS = [
  { key: 'ALL', label: 'Tất cả' },
  { key: 'WAITING', label: 'Chờ xe đến' },
  { key: 'AT_DOCK', label: 'Đang tại Dock' },
  { key: 'DONE', label: 'Đã xác nhận nhập' },
]

const DOCK_CLASS = { primary: 'code-chip', cyan: 'code-chip cyan', gray: 'code-chip gray' }
const DOCK_OPTIONS = [
  { value: 'D-01', label: 'Dock D-01 · Hàng nhẹ' },
  { value: 'D-02', label: 'Dock D-02 · Điện tử' },
  { value: 'D-03', label: 'Dock D-03 · Hàng cồng kềnh' },
  { value: 'D-Cold', label: 'Dock lạnh C-01' },
]

export default function StaffInboundSchedulePage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState([])
  const [statusCounts, setStatusCounts] = useState(null)
  const [loading, setLoading] = useState(true)
  const [tab, setTab] = useState('ALL')
  const [keyword, setKeyword] = useState('')
  const [dock, setDock] = useState('all')
  const [status, setStatus] = useState('all')
  const [checkin, setCheckin] = useState(null) 
  const [vehicles, setVehicles] = useState([])
  const [checkinVehicleId, setCheckinVehicleId] = useState(null)
  const [checkinDockCode, setCheckinDockCode] = useState(null)

  // fetch async/await, setState nằm sau await → không bị lint
  const load = useCallback(async () => {
    try {
      const [d, counts] = await Promise.all([
        inboundApi.getSchedule({ page: 0, size: 100 }),
        inboundApi.getStatusCounts(),
      ])
      setRows(d)
      setStatusCounts(counts)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được lịch nhập kho')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => { load() }, [load])
  useEffect(() => {
    vehicleApi.getVehicles().then(setVehicles).catch((error) => message.error(error?.response?.data?.error?.message ?? error.message ?? 'Không tải được danh sách xe'))
  }, [])

  const refresh = async () => {
    setLoading(true)
    await load()
  }

  const counts = {
    ALL: statusCounts?.all ?? 0,
    WAITING: statusCounts?.scheduled ?? 0,
    AT_DOCK: statusCounts?.receiving ?? 0,
    DONE: statusCounts?.confirmed ?? 0,
  }

  const filtered = useMemo(() => {
    const kw = keyword.trim().toLowerCase()
    return rows.filter(
      (r) =>
        (tab === 'ALL' || r.phase === tab) &&
        (dock === 'all' || r.dock === dock) &&
        (status === 'all' || r.status === status) &&
        (!kw || [r.id, r.truck, r.customer].some((v) => v?.toLowerCase().includes(kw))),
    )
  }, [rows, tab, keyword, dock, status])

  const totals = useMemo(() => {
    const qty = filtered.reduce((s, r) => s + r.qty, 0)
    const unloaded = filtered.reduce((s, r) => s + r.unloaded, 0)
    return { qty, unloaded, pct: qty ? ((unloaded / qty) * 100).toFixed(1) : '0.0' }
  }, [filtered])

  const docks = useMemo(() => [...new Set(rows.map((r) => r.dock).filter(Boolean))], [rows])

  // POST /inbound-receipts/{id}/start: SCHEDULED → RECEIVING (khóa quyền hủy của khách)
  const doCheckin = async () => {
    try {
      const updated = await inboundApi.startReceipt(checkin.receiptId ?? checkin.id, checkin.dock || checkinDockCode, checkinVehicleId)
      setRows((rs) => rs.map((r) => (r.id === checkin.id ? { ...r, dock: updated.dockCode ?? checkin.dock ?? checkinDockCode, vehicleId: updated.vehicleId, truck: updated.vehiclePlate ?? r.truck, status: 'RECEIVING', phase: 'AT_DOCK', timeLabel: 'Bắt đầu lúc: vừa xong' } : r)))
      message.success(`Đã chuyển ${checkin.id} sang RECEIVING`)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không thể check-in phiếu nhập.')
      await load()
    } finally {
      setCheckin(null)
      setCheckinVehicleId(null)
      setCheckinDockCode(null)
    }
  }

  const columns = [
    {
      title: 'MÃ PHIẾU ASN & KHÁCH HÀNG', width: 260,
      render: (_, r) => (
        <div>
          <span className="mono-link" style={r.phase === 'DONE' ? { textDecoration: 'line-through', color: '#727786' } : undefined}>{r.id}</span>
          <div className="text-muted"><ClockCircleOutlined /> {r.timeLabel}</div>
          <div style={{ marginTop: 4 }}>
            {r.customer} <span className="chip" style={{ marginLeft: 4 }}>{enumLabel(r.plan)}</span>
          </div>
        </div>
      ),
    },
    {
      title: 'SỐ LƯỢNG NHẬP & XE', width: 280,
      render: (_, r) => {
        const difference = r.actual == null ? null : Math.round((r.actual - r.qty) * 1000) / 1000
        return (
        <div>
          <div className="mono" style={{ fontWeight: 600 }}><CarOutlined /> {r.truck}</div>
          <div style={{ fontSize: 12 }}>
            Khai báo: <b>{r.qtyLabel}</b> <span className="text-muted">/ {r.skuCount} SKU{r.skuSuffix ? ` ${r.skuSuffix}` : ''}</span>
          </div>
          {r.actual == null ? <div className="text-muted" style={{ fontSize: 12 }}>Chưa kiểm đếm</div> : <>
            <div style={{ fontSize: 12 }}>Thực đếm: <b>{formatNumber(r.actual)} kiện</b>
              {difference !== 0 && <span style={{ color: difference < 0 ? '#ba1a1a' : '#ad6800' }}> · {difference < 0 ? 'Thiếu' : 'Dư'}: {formatNumber(Math.abs(difference))} kiện</span>}
              {difference === 0 && <span style={{ color: '#006767' }}> · Đủ số lượng</span>}
            </div>
            {r.damaged > 0 && <>
              <div style={{ fontSize: 12, color: '#ba1a1a' }}>Hỏng: {formatNumber(r.damaged)} kiện</div>
              <div style={{ fontSize: 12 }}>{r.status === 'CONFIRMED' ? 'Nhập kho khả dụng' : 'Hàng tốt dự kiến nhập'}: <b>{formatNumber(r.unloaded)} kiện</b></div>
            </>}
          </>}
          {r.progress != null && <div>
            <span className="text-muted" style={{ fontSize: 11 }}>Tỷ lệ thực đếm / khai báo</span>
            <Progress percent={r.progress} size="small" showInfo={false} strokeColor={difference === 0 ? '#006767' : '#0057c2'} style={{ marginBottom: 0 }} />
          </div>}
        </div>
        )
      },
    },
    {
      title: 'CỬA DOCK TIẾP NHẬN', width: 170,
      render: (_, r) =>
        r.dock ? (
          <span className={DOCK_CLASS[r.dockTone]}>● {r.dock} <span style={{ fontWeight: 400 }}>({r.dockNote})</span></span>
        ) : <span className="text-muted">-- Chưa gán Dock --</span>,
    },
    {
      title: 'TRẠNG THÁI TIẾP NHẬN', width: 190,
      render: (_, r) =>
        r.phase === 'DONE'
          ? <Tag icon={<CheckCircleOutlined />} color="success" style={{ margin: 0 }}>Đã hoàn tất nhập kho</Tag>
          : <StatusTag map={INBOUND_STATUS} status={r.status} />,
    },
    {
      title: 'THAO TÁC TRỰC BAN KHO', align: 'right', width: 220,
      render: (_, r) => (
        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }}>
          {r.status === 'RECEIVING' && (
            <Button type="primary" size="small" onClick={() => navigate(`/staff/counting/${r.receiptId ?? r.id}`)}>Mở phiếu kiểm đếm</Button>
          )}
          {r.status === 'SCHEDULED' && (
            <Button type="primary" size="small" onClick={() => { setCheckin(r); setCheckinVehicleId(r.vehicleId ?? null); setCheckinDockCode(r.dock ?? null) }}>Check-in vào Dock</Button>
          )}
          {r.phase === 'DONE' ? (
            <Button size="small" icon={<EyeOutlined />} onClick={() => navigate(`/staff/counting/${r.receiptId ?? r.id}`)}>Xem phiếu kiểm đếm</Button>
          ) : r.status !== 'RECEIVING' && r.status !== 'SCHEDULED' ? (
            <Button size="small" type="text" icon={<EyeOutlined />} aria-label="Xem chi tiết" onClick={() => navigate(`/staff/counting/${r.receiptId ?? r.id}`)} />
          ) : null}
        </span>
      ),
    },
  ]

  return (
    <div className="page">
      <PageHeader
        eyebrow="TIẾP NHẬN HÀNG / DANH SÁCH LỊCH NHẬP KHO TỪ KHÁCH HÀNG"
        title="Tiếp nhận & Quản lý Lịch nhập kho"
        tag="CA SÁNG"
        extra={
          <div style={{ display: 'flex', gap: 8 }}>
            <Button icon={<ReloadOutlined />} onClick={refresh}>Làm mới</Button>
          </div>
        }
      />
      <div className="card-flat">
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8, marginBottom: 12 }}>
          <div style={{ display: 'flex', gap: 4, background: '#eff4ff', padding: 4, borderRadius: 8 }}>
            {TABS.map((t) => (
              <Button key={t.key} size="small" type={tab === t.key ? 'primary' : 'text'} onClick={() => setTab(t.key)}>
                {t.label} ({counts[t.key] ?? 0})
              </Button>
            ))}
          </div>
          <span className="text-muted">Đang hiển thị <b style={{ color: '#0057c2' }}>{filtered.length}</b> chuyến</span>
        </div>

        <div style={{ display: 'flex', gap: 12, flexWrap: 'wrap', marginBottom: 12 }}>
          <Input allowClear style={{ width: 340 }} prefix={<SearchOutlined />} placeholder="Mã phiếu NK-..., Biển số xe tải, Chủ hàng..." value={keyword} onChange={(e) => setKeyword(e.target.value)} />
          <Select style={{ width: 200 }} value={dock} onChange={setDock} options={[{ value: 'all', label: 'Cửa Dock tiếp nhận' }, ...docks.map((d) => ({ value: d, label: d }))]} />
          <Select style={{ width: 200 }} value={status} onChange={setStatus}
            options={[{ value: 'all', label: 'Trạng thái: Tất cả' }, ...Object.entries(INBOUND_STATUS).map(([value, s]) => ({ value, label: s.label }))]} />
        </div>

        <Table
          rowKey="id" loading={loading} columns={columns} dataSource={filtered} scroll={{ x: 1000 }}
          pagination={{ pageSize: 10, showSizeChanger: false, showQuickJumper: true }}
          footer={() => (
            <div className="text-muted" style={{ display: 'flex', gap: 24, flexWrap: 'wrap' }}>
              <span>● Tổng cộng: <b>{filtered.length} lượt xe</b></span>
              <span>Tổng kiện dự kiến: <b>{formatNumber(totals.qty)} kiện</b></span>
              <span>Đã bốc dỡ vào sàn đệm tiếp nhận: <b style={{ color: '#006767' }}>{formatNumber(totals.unloaded)} kiện ({totals.pct}%)</b></span>
            </div>
          )}
        />
      </div>

      <ConfirmModal
        open={!!checkin}
        title="Check-in xe vào Dock?"
        content={checkin && (
          <div>
            <span>Chuyển phiếu <b>{checkin.id}</b> ({checkin.customer}) từ <b>Đã lên lịch</b> sang <b>Đang tiếp nhận</b>. Khách hàng sẽ không thể hủy lịch nhập này nữa.</span>
            {!checkin.dock && <div style={{ marginTop: 12 }}>
              <div style={{ marginBottom: 6 }}>Chọn cửa Dock tiếp nhận <span style={{ color: '#ba1a1a' }}>*</span></div>
              <Select showSearch optionFilterProp="label" style={{ width: '100%' }} placeholder="Chọn Dock"
                value={checkinDockCode ?? undefined} onChange={setCheckinDockCode}
                options={DOCK_OPTIONS} />
            </div>}
            {checkin.dock && <div style={{ marginTop: 12 }}>Dock tiếp nhận: <b>{checkin.dock}</b></div>}
            <div style={{ marginTop: 12 }}>
              <div style={{ marginBottom: 6 }}>Chọn xe đã đến (nếu chưa chọn khi đăng ký)</div>
              <Select allowClear showSearch optionFilterProp="label" style={{ width: '100%' }} placeholder="Chưa xác định xe"
                value={checkinVehicleId ?? undefined} onChange={setCheckinVehicleId}
                options={vehicles.map((vehicle) => ({ value: vehicle.id, label: `${vehicle.plateNumber} · ${vehicle.vehicleType} · ${vehicle.carrierName}` }))} />
            </div>
          </div>
        )}
        onCancel={() => { setCheckin(null); setCheckinVehicleId(null); setCheckinDockCode(null) }}
        onOk={doCheckin}
      />
    </div>
  )
}
