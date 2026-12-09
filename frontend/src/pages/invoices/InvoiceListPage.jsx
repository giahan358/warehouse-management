import InternalSummary from '../../components/common/InternalSummary'
import InternalRecordModal from '../../components/forms/InternalRecordModal'
import { useCallback, useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import dayjs from 'dayjs'
import { Button, Input, Select, Space, Table, Tooltip, message } from 'antd'
import {
  PlusCircleOutlined, SearchOutlined, ReloadOutlined, EyeOutlined, SendOutlined,
  CloseOutlined, ThunderboltOutlined,
} from '@ant-design/icons'
import invoiceApi from '../../api/invoiceApi'
import paymentApi from '../../api/paymentApi'

import PageHeader from '../../components/common/PageHeader'
import InvoiceCreateDrawer from '../../components/forms/InvoiceCreateDrawer'
import InvoiceDetailDrawer from '../../components/forms/InvoiceDetailDrawer'
import ServicePlansModal from '../../components/forms/ServicePlansModal'
import ConfirmModal from '../../components/common/ConfirmModal'
import StatusTag from '../../components/common/StatusTag'
import { INVOICE_STATUS } from '../../constants/statuses'
import { formatCurrency } from '../../utils/formatCurrency'
import { enumLabel } from '../../utils/enumLabels'

export default function InvoiceListPage() {
  const [messageApi, contextHolder] = message.useMessage()
  const [sendingInvoiceId, setSendingInvoiceId] = useState(null)
  const location = useLocation()
  const createFor = location.state?.createFor

  const [rows, setRows] = useState([])
  const [recordTarget, setRecordTarget] = useState(null)
  const [loading, setLoading] = useState(true)
  const [ipnLogs, setIpnLogs] = useState([])
  const [keyword, setKeyword] = useState('')
  const [customerId, setCustomerId] = useState('all')
  const [statusFilter, setStatusFilter] = useState('all')
  const [month, setMonth] = useState('all')
  const [cancelTarget, setCancelTarget] = useState(null)
  const [createOpen, setCreateOpen] = useState(!!createFor)
  const [detail, setDetail] = useState({ open: false, invoice: null })
  const [plansOpen, setPlansOpen] = useState(false)

  // async/await — setState chạy sau await, không phải sync
  const load = useCallback(async () => {
    try {
      const [d, payments] = await Promise.all([
        invoiceApi.getAll({ page: 0, size: 100 }),
        paymentApi.getPayments({ page: 0, size: 100, method: 'VNPAY' }),
      ])
      setRows(d)
      {
        setIpnLogs(payments.items.map((payment) => ({
        paymentId: payment.id,
        time: payment.paidAt ? dayjs(payment.paidAt).format('DD/MM HH:mm:ss') : '—',
        txn: payment.vnpTxnRef ?? payment.transactionRef ?? '—',
        code: payment.vnpResponseCode ?? payment.status,
        label: payment.vnpResponseCode ?? enumLabel(payment.status),
        amount: Number(payment.amount ?? 0),
        paymentStatus: payment.status,
        })))
      }
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được hóa đơn và giao dịch')
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    let active = true
    Promise.resolve().then(() => { if (active) return load() })
    return () => { active = false }
  }, [load])

  const invoiceMonth = (row) => row.periodStart?.slice(0, 7) ?? String(row.id ?? '').match(/^INV-(\d{4})(\d{2})/)?.slice(1).join('-')
  const customers = [...new Map(rows.map((row) => [String(row.customerId ?? row.customer), row.customer]).filter(([value, label]) => value && label)).entries()]
  const months = [...new Set(rows.map(invoiceMonth).filter(Boolean))].sort().reverse()
  const filteredRows = rows.filter((row) =>
    (customerId === 'all' || String(row.customerId ?? row.customer) === customerId) &&
    (statusFilter === 'all' || row.status === statusFilter) &&
    (month === 'all' || invoiceMonth(row) === month) &&
    `${row.id} ${row.customer} ${row.tax}`.toLowerCase().includes(keyword.trim().toLowerCase()))

  const openDetail = (invoice) => setDetail({ open: true, invoice })

  const handleCreated = async () => {
    await load()
  }

  const cancelInvoice = async () => {
    if (!cancelTarget) return
    try {
      await invoiceApi.cancel(cancelTarget.invoiceId ?? cancelTarget.id)
      message.success(`Đã hủy hóa đơn ${cancelTarget.id}`)
      setCancelTarget(null)
      await load()
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không hủy được hóa đơn')
    }
  }

  const sendInvoiceEmail = async (invoice) => {
    if (sendingInvoiceId !== null) return
    const invoiceId = invoice.invoiceId ?? invoice.id
    const messageKey = `send-invoice-${invoiceId}`
    setSendingInvoiceId(invoiceId)
    messageApi.loading({ key: messageKey, content: 'Đang gửi hóa đơn qua email...', duration: 0 })
    try {
      await invoiceApi.sendEmail(invoiceId)
      messageApi.success({ key: messageKey, content: `Đã gửi hóa đơn ${invoice.id} qua email khách hàng.`, duration: 4 })
    } catch (error) {
      messageApi.error({ key: messageKey, content: error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không gửi được email hóa đơn. Vui lòng thử lại.', duration: 5 })
    } finally {
      setSendingInvoiceId(null)
    }
  }

  const columns = [
    { title: 'MÃ HÓA ĐƠN', dataIndex: 'id', render: (v, r) => <a className="mono-link" onClick={() => openDetail(r)}>{v}</a> },
    {
      title: 'CHỦ HÀNG B2B', dataIndex: 'customer',
      render: (v, r) => (<div><b style={{ fontWeight: 500 }}>{v}</b><div className="mono text-muted">MST: {r.tax}</div></div>),
    },
    {
      title: 'TỔNG CƯỚC (VND)', dataIndex: 'total', align: 'right',
      render: (v, r) => <b className="mono" style={{ color: r.status === 'OVERDUE' ? '#ba1a1a' : undefined }}>{formatCurrency(v)}</b>,
    },
    { title: 'TRẠNG THÁI', dataIndex: 'status', align: 'center', render: (v) => <StatusTag map={INVOICE_STATUS} status={v} /> },
    {
      title: '', align: 'right',
      render: (_, r) => (
        <Space>
          <Tooltip title="Xem chi tiết"><Button type="text" onClick={() => openDetail(r)} icon={<EyeOutlined style={{ color: '#0057c2' }} />} /></Tooltip>
          {r.status !== 'PAID' && r.status !== 'CANCELLED' && (
            <>
              <Tooltip title="Gửi hóa đơn qua email"><Button type="text" aria-label={`Gửi hóa đơn ${r.id} qua email`} loading={sendingInvoiceId === (r.invoiceId ?? r.id)} disabled={sendingInvoiceId !== null} onClick={() => sendInvoiceEmail(r)} icon={<SendOutlined style={{ color: '#0057c2' }} />} /></Tooltip>
              <Tooltip title="Hủy hóa đơn"><Button type="text" onClick={() => setCancelTarget(r)} icon={<CloseOutlined style={{ color: '#ba1a1a' }} />} /></Tooltip>
            </>
          )}
        </Space>
      ),
    },
  ]

  return (
    <div className="page">
      {contextHolder}
 <InternalSummary loadSummary={invoiceApi.getSummary} fields={[["totalInvoices","Tổng hóa đơn"],["totalUnpaid","Chưa thanh toán"],["totalOverdue","Quá hạn"],["totalPaidAmount","Đã thanh toán (₫)"],["totalUnpaidAmount","Chưa thanh toán (₫)"]]} />
      <PageHeader
        eyebrow="PORTAL QUẢN TRỊ / TÀI CHÍNH & CƯỚC PHÍ / HÓA ĐƠN DỊCH VỤ KHO"
        title="Hóa đơn dịch vụ kho"
        extra={<Space><Button onClick={() => setPlansOpen(true)}>Xem gói dịch vụ</Button><Button type="primary" size="large" icon={<PlusCircleOutlined />} onClick={() => setCreateOpen(true)}>Lập hóa đơn cước mới</Button></Space>}
      />

      <div className="card-flat" style={{ marginBottom: 16 }}>
        <Space wrap>
          <Input style={{ width: 340 }} value={keyword} onChange={(event) => setKeyword(event.target.value)} allowClear prefix={<SearchOutlined />} placeholder="Tìm theo Mã hóa đơn (INV-...), MST khách hàng..." />
          <Select style={{ width: 200 }} value={customerId} onChange={setCustomerId} options={[{ value: 'all', label: 'Tất cả Khách Hàng B2B' }, ...customers.map(([value, label]) => ({ value, label }))]} />
          <Select style={{ width: 180 }} value={statusFilter} onChange={setStatusFilter}
            options={[{ value: 'all', label: 'Tất cả Trạng Thái' }, ...Object.entries(INVOICE_STATUS).map(([value, s]) => ({ value, label: s.label }))]} />
          <Select style={{ width: 160 }} value={month} onChange={setMonth} options={[{ value: 'all', label: 'Tất cả kỳ' }, ...months.map((value) => ({ value, label: `Kỳ ${dayjs(`${value}-01`).format('MM/YYYY')}` }))]} />
          <Button icon={<ReloadOutlined />} onClick={() => { setKeyword(''); setCustomerId('all'); setStatusFilter('all'); setMonth('all') }} />
        </Space>
      </div>

      <div className="card-flat" style={{ padding: 0 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', padding: 16 }}>
          <b>Danh Sách Hóa Đơn Dịch Vụ Kho Vận <span className="chip">{filteredRows.length} bản ghi</span></b>
          <span className="text-muted">Dữ liệu giao dịch từ backend</span>
        </div>
        <Table rowKey="id" loading={loading} columns={columns} dataSource={filteredRows}
          pagination={{ total: filteredRows.length, pageSize: 10, showSizeChanger: false, showTotal: (t) => `Tổng cộng ${t} hóa đơn phát sinh`, style: { padding: '0 16px' } }} />
      </div>

      <div style={{ display: 'grid', gridTemplateColumns: '1fr', gap: 16, marginTop: 16 }}>
        <div className="card-flat">
          <b><ThunderboltOutlined style={{ color: '#006767' }} /> Giao dịch VNPay gần đây</b>
          <div className="text-muted" style={{ marginBottom: 8 }}>Chỉ gồm thanh toán hóa đơn dịch vụ kho. Tiền hàng và phí vận chuyển thanh toán bên ngoài không nằm trong danh sách này.</div>
          <Table size="small" rowKey={(r) => `${r.time}-${r.txn}`} pagination={{ pageSize: 10, showSizeChanger: false }} dataSource={ipnLogs} columns={[
            { title: 'THỜI GIAN', dataIndex: 'time', render: (v) => <span className="mono">{v}</span> },
            { title: 'TXNREF', dataIndex: 'txn', render: (v,r) => <Button type="link" onClick={() => setRecordTarget({path:'/payments/'+r.paymentId,title:'Chi tiết giao dịch'})}>{v}</Button> },
            { title: 'RSPCODE', dataIndex: 'label', render: (v, r) => <b className="mono" style={{ color: r.code === '00' ? '#389e0d' : '#ba1a1a' }}>{v}</b> },
            { title: 'SỐ TIỀN', dataIndex: 'amount', align: 'right', render: (v) => <span className="mono">{formatCurrency(v)}</span> },
          ]} />
        </div>

      </div>

      <InternalRecordModal target={recordTarget} onClose={() => setRecordTarget(null)} />
      <InvoiceCreateDrawer open={createOpen} defaultCustomerId={createFor}
        onClose={() => setCreateOpen(false)} onCreated={handleCreated} />
      <InvoiceDetailDrawer open={detail.open} invoice={detail.invoice}
        onClose={() => setDetail((d) => ({ ...d, open: false }))} />
      <ServicePlansModal open={plansOpen} onClose={() => setPlansOpen(false)} />
      <ConfirmModal open={!!cancelTarget} title="Hủy hóa đơn"
        content={`Xác nhận hủy hóa đơn ${cancelTarget?.id ?? ''}?`}
        onOk={cancelInvoice} onCancel={() => setCancelTarget(null)} />
    </div>
  )
}
