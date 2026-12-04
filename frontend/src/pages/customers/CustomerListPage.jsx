import InternalRecordModal from '../../components/forms/InternalRecordModal'
import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Button, Input, Modal, Select, Table, Tag, Tooltip, Space, message } from 'antd'
import {
   SearchOutlined, ReloadOutlined, EyeOutlined, LockOutlined,
   PhoneOutlined, UserAddOutlined,
} from '@ant-design/icons'
import customerApi from '../../api/customerApi'
import PageHeader from '../../components/common/PageHeader'
import CustomerDetailDrawer from '../../components/forms/CustomerDetailDrawer'
import CustomerCreateModal from '../../components/forms/CustomerCreateModal'
import CustomerPlanChangeRequestsModal from '../../components/forms/CustomerPlanChangeRequestsModal'
import { formatNumber } from '../../utils/formatCurrency'
import { enumLabel } from '../../utils/enumLabels'
import dayjs from 'dayjs'

const PACKAGE_CAPACITY = { STANDARD: 100, PRO: 500, ENTERPRISE: 1500 }

const PLAN_STYLE = {
  ENTERPRISE: { background: '#dce9ff', color: '#0057c2' },
  PRO: { background: '#e5eeff', color: '#0057c2' },
  STANDARD: { background: '#68f7f7', color: '#004f50' },
}

function FeeTag({ r }) {
  if (r.fee === 'PAID') return <Tag color="success" style={{ borderRadius: 12 }}>● Đã thanh toán</Tag>
  return <Tag color="error" style={{ borderRadius: 12 }}>● Nợ phí {r.debt}</Tag>
}

export default function CustomerListPage() {
  const [rows, setRows] = useState([])
  const [recordTarget, setRecordTarget] = useState(null)
  const [loading, setLoading] = useState(true)
  const [keyword, setKeyword] = useState('')
  const [plan, setPlan] = useState('all')
  const [feeStatus, setFeeStatus] = useState('all')
  const [accountStatus, setAccountStatus] = useState('all')
  const [detail, setDetail] = useState({ open: false, customer: null })
  const [createOpen, setCreateOpen] = useState(false)
  const [planChangesOpen, setPlanChangesOpen] = useState(false)
  const [renewTarget, setRenewTarget] = useState(null)
  const [renewPlan, setRenewPlan] = useState('STANDARD')
  const [renewing, setRenewing] = useState(false)
  const navigate = useNavigate()

  useEffect(() => {
    customerApi.getAll({ page: 0, size: 100 }).then(setRows)
      .catch((error) => message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được danh sách khách hàng'))
      .finally(() => setLoading(false))
  }, [])

  const startRenewal = (customer) => {
    setRenewTarget(customer)
    setRenewPlan(customer.plan ?? customer.contract?.type ?? 'STANDARD')
  }

  const renewContract = async () => {
    if (!renewTarget) return
    setRenewing(true)
    try {
      await customerApi.renewContract(renewTarget.id, renewPlan)
      message.success(`Đã gia hạn hợp đồng ${renewTarget.id} thêm 12 tháng`)
      setRenewTarget(null)
      setDetail({ open: false, customer: null })
      const refreshed = await customerApi.getAll({ page: 0, size: 100 })
      setRows(refreshed)
    } catch (e) {
      message.error(e?.response?.data?.error?.message ?? e?.response?.data?.message ?? e.message ?? 'Không thể gia hạn hợp đồng')
    } finally {
      setRenewing(false)
    }
  }

  const filtered = rows.filter((r) =>
    (plan === 'all' || r.plan === plan) &&
    (feeStatus === 'all' || (feeStatus === 'DEBT' ? r.fee !== 'PAID' : r.fee === feeStatus)) &&
    (accountStatus === 'all' || r.account === accountStatus) &&
    `${r.id} ${r.code} ${r.name} ${r.phone} ${r.tax}`.toLowerCase().includes(keyword.trim().toLowerCase()))

  const columns = [
    { title: 'MÃ KHÁCH HÀNG', dataIndex: 'code', render: (v) => <span className="mono-link">{v}</span> },
    {
      title: 'TÊN DOANH NGHIỆP / ĐỐI TÁC', dataIndex: 'name', width: 340,
      render: (v, r) => (
        <div>
          <b>{v}</b> <span className="chip" style={PLAN_STYLE[r.plan]}>{enumLabel(r.plan)}</span>
          <div className="text-muted">MST: {r.tax} • {r.location}</div>
        </div>
      ),
    },
    {
      title: 'ĐẠI DIỆN & LIÊN HỆ', dataIndex: 'rep',
      render: (v, r) => (
        <div style={{ fontSize: 12 }}>
          {v}
          <div className="mono text-muted"><PhoneOutlined /> {r.phone}</div>
        </div>
      ),
    },
    { title: 'DUNG LƯỢNG THUÊ', dataIndex: 'capacity', align: 'right', render: (v) => <b className="mono">{formatNumber(v)} m³</b> },
    {
      title: 'LƯU KHO (SKU / ĐƠN VỊ)', align: 'right',
      render: (_, r) => (
        <div className="mono" style={{ fontSize: 12 }}>
          <b>{formatNumber(r.sku)} SKU</b>
          <div className="text-muted">{formatNumber(r.units)} đơn vị</div>
        </div>
      ),
    },
    { title: 'TRẠNG THÁI PHÍ', align: 'center', render: (_, r) => <FeeTag r={r} /> },
    {
      title: 'TÀI KHOẢN', align: 'center', dataIndex: 'account',
      render: (v) => v === 'LOCKED'
        ? <Tag color="#ba1a1a" icon={<LockOutlined />}>Đã khóa</Tag>
        : <Tag color="success">Đang hoạt động</Tag>,
    },
    {
      title: 'THAO TÁC', align: 'center',
      render: (_, r) => (
        <Space>
          <Button size="small" onClick={() => setRecordTarget({path:'/customers/'+r.id,kind:'customer',edit:true,title:'Sửa hồ sơ khách hàng'})}>Sửa hồ sơ</Button>
          <Tooltip title="Xem chi tiết"><Button type="text" onClick={() => setDetail({ open: true, customer: r })} icon={<EyeOutlined style={{ color: '#0057c2' }} />} /></Tooltip>
        </Space>
      ),
    },
  ]

  return (
    <div className="page">

      <PageHeader
        eyebrow="PORTAL QUẢN TRỊ / B2B PARTNERS"
        title="Quản lý Khách hàng Doanh nghiệp"

        extra={<Space>
          <Button onClick={() => setPlanChangesOpen(true)}>Yêu cầu nâng gói</Button>
          <Button type="primary" icon={<UserAddOutlined />} onClick={() => setCreateOpen(true)}>Tạo hồ sơ khách hàng</Button>
        </Space>}
      />

      <div className="card-flat" style={{ marginBottom: 16 }}>
        <Space wrap style={{ width: '100%' }}>
          <Input style={{ width: 360 }} prefix={<SearchOutlined />} placeholder="Tìm theo Mã KH (CUST-...), tên công ty, số điện thoại..."
            value={keyword} onChange={(e) => setKeyword(e.target.value)} allowClear />
          <Select style={{ width: 170 }} value={plan} onChange={setPlan} options={[{ value: 'all', label: 'Gói dịch vụ: Tất cả' }, { value: 'ENTERPRISE', label: enumLabel('ENTERPRISE') }, { value: 'PRO', label: enumLabel('PRO') }, { value: 'STANDARD', label: enumLabel('STANDARD') }]} />
          <Select style={{ width: 170 }} value={feeStatus} onChange={setFeeStatus} options={[{ value: 'all', label: 'Tình trạng phí: Tất cả' }, { value: 'PAID', label: 'Đã thanh toán' }, { value: 'DEBT', label: 'Nợ phí' }]} />
          <Select style={{ width: 170 }} value={accountStatus} onChange={setAccountStatus} options={[{ value: 'all', label: 'Trạng thái: Tất cả' }, { value: 'ACTIVE', label: enumLabel('ACTIVE') }, { value: 'LOCKED', label: enumLabel('LOCKED') }]} />
          <Button icon={<ReloadOutlined />} onClick={() => { setKeyword(''); setPlan('all'); setFeeStatus('all'); setAccountStatus('all') }}>Đặt lại</Button>
        </Space>
        <div className="text-muted" style={{ textAlign: 'right' }}>Hiển thị {filtered.length} trên {rows.length} đối tác</div>
      </div>

      <Table rowKey="id" loading={loading} columns={columns} dataSource={filtered}
        rowClassName={(r) => (r.account === 'LOCKED' ? 'row-danger' : '')}
        scroll={{ x: 1100 }}
        pagination={{ total: filtered.length, pageSize: 10, showSizeChanger: false, showTotal: (t) => `Tổng cộng ${t} khách hàng` }} />

      <CustomerDetailDrawer open={detail.open} customer={detail.customer}
        onClose={() => setDetail((d) => ({ ...d, open: false }))}
        onCreateInvoice={(c) => navigate('/invoices', { state: { createFor: c.id } })}
        onRenew={startRenewal} />

      <CustomerCreateModal open={createOpen} nextCode={`CUST-VN${String(rows.length + 1).padStart(2, '0')}`}
        onClose={() => setCreateOpen(false)} onCreated={(row) => setRows((rs) => [...rs, row])} />

      <CustomerPlanChangeRequestsModal open={planChangesOpen} onClose={() => setPlanChangesOpen(false)}
        onChanged={() => customerApi.getAll({ page: 0, size: 100 }).then(setRows).catch(e => message.error(e.message))} />

      <Modal open={!!renewTarget} title="Gia hạn hợp đồng" okText="Gia hạn 12 tháng" cancelText="Đóng"
        confirmLoading={renewing} onOk={renewContract} onCancel={() => setRenewTarget(null)}>
        {renewTarget?.contract?.endDate && (() => {
          const nextStart = dayjs(renewTarget.contract.endDate).add(1, 'day')
          const nextEnd = nextStart.add(12, 'month').subtract(1, 'day')
          return <>
            <p>Gia hạn hợp đồng của <b>{renewTarget.name}</b>. Thời hạn tự động thêm đúng 12 tháng:</p>
            <p><b>{nextStart.format('DD/MM/YYYY')} – {nextEnd.format('DD/MM/YYYY')}</b></p>
          </>
        })()}
        <div className="text-muted" style={{ marginBottom: 6 }}>Gói áp dụng cho kỳ hợp đồng mới</div>
        <Select value={renewPlan} onChange={setRenewPlan} style={{ width: '100%' }}
          options={Object.entries(PACKAGE_CAPACITY).map(([value, capacity]) => ({
            value, label: `${enumLabel(value)} · ${formatNumber(capacity)} m³`,
          }))} />
        {Number(renewTarget?.debt ?? 0) > 0 && <div style={{ color: '#ba1a1a', marginTop: 12 }}>
          Còn công nợ {formatNumber(renewTarget.debt)} ₫; không thể gia hạn trước khi thanh toán.
        </div>}
      </Modal>
      <InternalRecordModal target={recordTarget} onClose={() => setRecordTarget(null)} onSaved={() => customerApi.getAll({page:0,size:100}).then(setRows).catch(e => message.error(e.message))} />
    </div>
  )
}
