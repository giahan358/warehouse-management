import { outboundPaymentLabel } from '../../utils/outboundPayment'
import { useNavigate } from 'react-router-dom'
import OutboundActions from '../../components/forms/OutboundActions'
import { useCallback, useEffect, useState } from 'react'
import { Button, Input, Select, Table, message } from 'antd'
import outboundApi from '../../api/outboundApi'
import { downloadDocumentPdf } from '../../api/documentReportApi'

import PageHeader from '../../components/common/PageHeader'
import StatusTag from '../../components/common/StatusTag'
import { OUTBOUND_STATUS } from '../../constants/statuses'
import { formatCurrency } from '../../utils/formatCurrency'
import { OUTBOUND_FILTERS, outboundFilterStatus } from '../../utils/outboundStatusFilters'

export default function OutboundListPage() {
  const navigate = useNavigate()
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(true)
  const [keyword, setKeyword] = useState('')
  const [carrierFilter, setCarrierFilter] = useState('all')
  const [statusFilter, setStatusFilter] = useState('all')
  const [collectionFilter, setCollectionFilter] = useState('all')

  const load = useCallback(async () => {
    setLoading(true)
    try {
      const data = await outboundApi.getAll({ page: 0, size: 100 })
      setRows(data)
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được dữ liệu đơn xuất')
    } finally { setLoading(false) }
  }, [])
  useEffect(() => { Promise.resolve().then(load) }, [load])

  const collectionType = (row) => row.carrierCode === 'SELF_PICKUP' ? 'SELF_PICKUP' : row.paymentMethod === 'COD' ? 'COD' : 'NO_COLLECTION'

  const filteredRows = rows.filter((row) =>
    (carrierFilter === 'all' || (row.carrierCode ?? row.carrier) === carrierFilter) &&
    (statusFilter === 'all' || outboundFilterStatus(row) === statusFilter) &&
    (collectionFilter === 'all' || collectionType(row) === collectionFilter) &&
    [row.id,row.waybill,row.customer,row.receiver,row.phone,row.address].filter(Boolean).join(' ').toLowerCase().includes(keyword.trim().toLowerCase()))

  const columns = [
    { title: 'THU TIỀN HÀNG', render: (_, r) => outboundPaymentLabel(r), width: 220 },
    { title: 'MÃ PHIẾU XUẤT', dataIndex: 'id', width: 130, render: (v) => <span className="mono-link">{v}</span> },
    {
      title: 'MÃ VẬN ĐƠN', width: 190,
      render: (_, r) => (
        <div className="mono" style={{ fontSize: 12 }}>
          {r.waybill}
          <div className="text-muted"><span style={{ color: r.carrierCode === 'GHN' ? '#0057c2' : '#466082' }}>●</span> {r.carrier}</div>
        </div>
      ),
    },
    { title: 'KHÁCH HÀNG (CHỦ HÀNG)', dataIndex: 'customer', width: 170, render: (v) => <b>{v}</b> },
    {
      title: 'NGƯỜI NHẬN & ĐỊA CHỈ',
      render: (_, r) => (
        <div>
          <b style={{ fontWeight: 500 }}>{r.receiver}</b>
          <div className="text-muted">{r.address}</div>
        </div>
      ),
    },
    {
      title: 'SỐ TIỀN COD', align: 'right',
      render: (_, r) => (
        <div className="mono" style={{ fontSize: 12 }}>
          <b style={{ color: r.status === 'DELIVERED' ? '#006767' : r.status === 'RETURNED' ? '#ba1a1a' : undefined }}>{r.cod > 0 ? formatCurrency(r.cod) : '—'}</b>
          {r.originalCod > 0 && <div className="text-muted">Gốc: {formatCurrency(r.originalCod)}</div>}
        </div>
      ),
    },
    { title: 'TRẠNG THÁI VẬN CHUYỂN', dataIndex: 'status', align: 'center', render: (v, r) => <StatusTag map={OUTBOUND_STATUS} status={v === 'PICKING' ? 'PREPARING' : v} label={OUTBOUND_FILTERS.find(option => option.value === outboundFilterStatus(r))?.label} /> },
    {
      title: 'Thao tác đơn xuất', width: 270,
      render: (_, r) => (
        <span style={{ display: 'inline-flex', gap: 6 }}>
          <OutboundActions order={r} onDone={load} />
          <Button size="small" onClick={() => downloadDocumentPdf(`/outbound-orders/${r.orderId ?? r.id}/pdf`, `phieu-xuat-${r.id}.pdf`).catch((error) => message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? 'Không tải được phiếu xuất PDF'))}>Tải PDF</Button>
        </span>
      ),
    },
  ]

  return (
    <div className="page">
      <PageHeader
        eyebrow="LOGISTORAGE / OPERATIONS & FINANCE"
        title="Quản lý Xuất Kho"
        subtitle="Theo dõi đơn xuất kho, nhận tại kho và bàn giao cho đơn vị vận chuyển."
      />

      <Button style={{marginBottom:16}} onClick={() => navigate('/staff/outbound')}>Mở màn hình xử lý xuất kho</Button>

      

      <div className="card-flat" style={{ marginBottom: 16, display: 'flex', gap: 16, flexWrap: 'wrap' }}>
        <div><div className="text-muted">Đơn Vị Vận Chuyển</div>
          <Select style={{ width: 220 }} value={carrierFilter} onChange={setCarrierFilter} options={[{ value: 'all', label: 'Tất cả đơn vị vận chuyển' }, ...[...new Map(rows.filter(row => row.carrier && row.carrier !== '—').map(row => [row.carrierCode ?? row.carrier, { value: row.carrierCode ?? row.carrier, label: row.carrier }])).values()]]} /></div>
        <div><div className="text-muted">Trạng thái đơn xuất</div>
          <Select style={{ width: 200 }} value={statusFilter} onChange={setStatusFilter} options={[{ value: 'all', label: 'Tất cả trạng thái' }, ...OUTBOUND_FILTERS]} /></div>
        <div><div className="text-muted">Thu tiền hàng / Hình thức nhận</div>
          <Select style={{ width: 210 }} value={collectionFilter} onChange={setCollectionFilter} options={[{ value: 'all', label: 'Tất cả hình thức' }, { value: 'COD', label: 'Thu hộ COD' }, { value: 'NO_COLLECTION', label: 'Không thu hộ tiền hàng' }, { value: 'SELF_PICKUP', label: 'Nhận tại kho' }]} /></div>
        <div style={{ marginLeft: 'auto' }}><div className="text-muted">Mã Vận Đơn / Phiếu Xuất</div>
          <Input style={{ width: 260 }} value={keyword} onChange={(event) => setKeyword(event.target.value)} allowClear placeholder="Vd: OUT-2024-001 hoặc mã vận đơn" /></div>
      </div>

      <div className="card-flat" style={{ padding: 0 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', padding: 16 }}>
          <b style={{ fontSize: 16 }}>Danh sách đơn xuất kho <span className="chip">{filteredRows.length} đơn ghi nhận</span></b>
        </div>
        <Table rowKey="id" loading={loading} columns={columns} dataSource={filteredRows} scroll={{ x: 1100 }}
          pagination={{ total: filteredRows.length, pageSize: 10, showSizeChanger: false, style: { padding: '0 16px' } }} />
      </div>

    </div>
  )
}
