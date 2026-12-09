import { useEffect, useState } from 'react'
import { Button, Drawer, Spin, Table, message } from 'antd'
import { PrinterOutlined, FileTextOutlined } from '@ant-design/icons'
import invoiceApi from '../../api/invoiceApi'
import PopupHeader, { drawerStyles } from '../common/PopupHeader'
import PopupSection from '../common/PopupSection'
import { INVOICE_STATUS } from '../../constants/statuses'
import { formatCurrency } from '../../utils/formatCurrency'
import { downloadDocumentPdf } from '../../api/documentReportApi'

const Row = ({ k, v }) => (
  <div style={{ display: 'flex', justifyContent: 'space-between', gap: 12, padding: '3px 0' }}>
    <span className="text-muted">{k}</span><span style={{ textAlign: 'right', fontWeight: 500 }}>{v}</span>
  </div>
)

// Drawer "Chi tiết hóa đơn" — thông tin hóa đơn và bảng kê phí
export default function InvoiceDetailDrawer({ open, invoice, onClose }) {
  const [detail, setDetail] = useState(null)
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    if (!open || !invoice) return
    let active = true
    const load = async () => {
      await Promise.resolve()
      if (!active) return
      setLoading(true)
      setDetail(null)
      try {
        const result = await invoiceApi.getDetail(invoice.invoiceId ?? invoice.id)
        if (active) setDetail(result)
      } catch (error) {
        if (active) message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được chi tiết hóa đơn')
      } finally {
        if (active) setLoading(false)
      }
    }
    load()
    return () => { active = false }
  }, [open, invoice])

  const st = invoice ? INVOICE_STATUS[invoice.status] : null

  const columns = [
    {
      title: 'Hạng mục dịch vụ', dataIndex: 'name',
      render: (v, r) => (<div><b style={{ fontWeight: 500 }}>{v}</b><div className="text-muted">{r.spec}</div></div>),
    },
    { title: 'Khối lượng / SL', dataIndex: 'qty', align: 'right', render: (v) => <span className="mono">{v}</span> },
    { title: 'Đơn giá', align: 'right', render: (_, r) => <span className="mono">{formatCurrency(r.price)}{r.priceUnit}</span> },
    { title: 'Thành tiền', dataIndex: 'amount', align: 'right', render: (v) => <b className="mono">{formatCurrency(v)}</b> },
  ]

  return (
    <Drawer open={open} onClose={onClose} width={680} styles={drawerStyles}
      title={<PopupHeader icon={<FileTextOutlined />} title={`Chi Tiết Hóa Đơn ${invoice?.id ?? ''}`} subtitle="Bảng kê cước kho vận" />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between' }}>
          <Button onClick={onClose}>Đóng</Button>
          <div style={{ display: 'flex', gap: 8 }}>
            <Button icon={<PrinterOutlined />} disabled={!invoice} onClick={() => downloadDocumentPdf(`/invoices/${invoice.invoiceId ?? invoice.id}/pdf`, `hoa-don-${invoice.id}.pdf`).catch((error) => message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không tải được hóa đơn PDF'))}>Tải hóa đơn PDF</Button>
          </div>
        </div>
      }>
      <Spin spinning={loading}>
        {st && (
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', padding: 16, borderRadius: 8, marginBottom: 16,
            background: st.bg, border: `1px solid ${st.border}`, color: st.color }}>
            <div>
              <div className="eyebrow" style={{ color: st.color }}>Trạng thái thanh toán</div>
              <b style={{ fontSize: 16 }}>{st.label}</b>
            </div>
            <div style={{ textAlign: 'right' }}>
              <div className="eyebrow" style={{ color: st.color }}>Tổng số tiền thanh toán</div>
              <b className="mono" style={{ fontSize: 20 }}>{formatCurrency(invoice.total)}</b>
            </div>
          </div>
        )}

        {detail && (
          <>
            <PopupSection title="Thông tin Khách Hàng Doanh Nghiệp (Chủ Hàng)">
              <Row k="Doanh nghiệp:" v={detail.customer} />
              <Row k="Mã số thuế:" v={<span className="mono">{detail.tax}</span>} />
            </PopupSection>

            <PopupSection title="Bảng kê chi tiết phí dịch vụ kho vận phát sinh">
              <Table size="small" rowKey="name" pagination={{ pageSize: 10, showSizeChanger: false }} columns={columns} dataSource={detail.items} />
              <div style={{ textAlign: 'right', marginTop: 12 }}>
                <div>Cộng tiền dịch vụ: <b className="mono">{formatCurrency(detail.subtotal)}</b></div>
                <div>Thuế GTGT (VAT 8%): <b className="mono">{formatCurrency(detail.vat)}</b></div>
                <div style={{ color: '#0057c2', fontWeight: 700 }}>Tổng tiền thanh toán cước: <span className="mono">{formatCurrency(detail.total)}</span></div>
              </div>
            </PopupSection>

          </>
        )}
        {!loading && !detail && <div className="text-muted">Không tìm thấy dữ liệu chi tiết của hóa đơn.</div>}
      </Spin>
    </Drawer>
  )
}
