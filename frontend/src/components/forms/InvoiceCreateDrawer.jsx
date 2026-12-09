import { useEffect, useRef, useState } from 'react'
import { Alert, Button, Descriptions, Drawer, Form, Select, Spin, message } from 'antd'
import customerApi from '../../api/customerApi'
import rentalApi from '../../api/rentalApi'
import { getApiErrorMessage } from '../../api/customerPortalApi'
import { formatCurrency } from '../../utils/formatCurrency'

export default function InvoiceCreateDrawer({ open, onClose, onCreated, defaultCustomerId }) {
  const [customers, setCustomers] = useState([])
  const [customerId, setCustomerId] = useState(defaultCustomerId)
  const [preview, setPreview] = useState(null)
  const [loading, setLoading] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const submitting = useRef(false)
  useEffect(() => {
    if (!open) return
    let active = true
    customerApi.getAll({ page: 0, size: 100 }).then(rows => { if (active) setCustomers(rows) }).catch(e => message.error(getApiErrorMessage(e)))
    return () => { active = false }
  }, [open])
  useEffect(() => {
    if (!open || !customerId) return
    let active = true
    const load = async () => {
      await Promise.resolve()
      if (!active) return
      setLoading(true); setPreview(null); setError('')
      try {
        const value = await rentalApi.preview(customerId)
        if (active) setPreview(value)
      } catch (e) {
        if (active) setError(getApiErrorMessage(e))
      } finally {
        if (active) setLoading(false)
      }
    }
    load()
    return () => { active = false }
  }, [open, customerId])
  const selected = customers.find(c => c.id === customerId)
  const fee = Number(preview?.monthlyFee ?? 0)
  const vat = fee * Number(preview?.vatRate ?? 0) / 100
  return <Drawer open={open} onClose={() => { if (!submitting.current) onClose() }} closable={!busy} maskClosable={!busy} keyboard={!busy} width={680} title="Lập hóa đơn dịch vụ kho"
    afterOpenChange={visible => { if (visible && defaultCustomerId) setCustomerId(defaultCustomerId); if (!visible) { setCustomerId(undefined); setPreview(null) } }}
    footer={<div style={{ display: 'flex', gap: 8, justifyContent: 'flex-end' }}>
      <Button disabled={busy} onClick={onClose}>Đóng</Button>
      <Button type="primary" disabled={!preview || loading || busy || preview.canIssue === false} loading={busy} onClick={async () => {
        if (submitting.current || !preview || preview.canIssue === false) return
        submitting.current = true
        setBusy(true)
        try {
          const id = await rentalApi.issue(customerId, preview.periodStart)
          setPreview(null)
          await onCreated?.({ id, invoiceId: id })
          message.success('Đã phát hành hóa đơn thuê kho')
          onClose()
        } catch (e) {
          const issueError = getApiErrorMessage(e)
          setPreview(null)
          setError(issueError)
          message.error(issueError)
          // The server may have committed even if the response was lost.
          try { setPreview(await rentalApi.preview(customerId)) } catch { /* Keep submit disabled until the form is reloaded. */ }
        } finally { submitting.current = false; setBusy(false) }
      }}>Phát hành hóa đơn</Button>
    </div>}>
    <Form layout="vertical">
      <Form.Item label="Khách hàng doanh nghiệp" required>
        <Select disabled={busy} value={customerId} onChange={id => { setPreview(null); setError(''); setCustomerId(id) }} showSearch optionFilterProp="label"
          placeholder="Chọn doanh nghiệp" options={customers.filter(c => c.account !== 'LOCKED').map(c => ({ value: c.id, label: c.name ?? c.businessName }))} />
      </Form.Item>
    </Form>
    {Number(selected?.debt) > 0 && <Alert type="warning" showIcon style={{ marginBottom: 16 }} title={`Còn ${formatCurrency(selected.debt)} chưa thanh toán`} description="Công nợ cũ theo dõi riêng, không cộng lại vào hóa đơn kỳ này." />}
    <Alert type="info" showIcon title="Tiền thuê đã bao gồm xử lý nhập/xuất tiêu chuẩn" description="Kỳ và số tiền được lấy từ hợp đồng. Không nhập tay số lượng hàng hoặc phí nhập/xuất. Phí vận chuyển thanh toán riêng." style={{ marginBottom: 16 }} />
    {loading && <Spin />}
    {error && <Alert type="warning" title={error} />}
    {preview?.canIssue === false && <Alert type="info" showIcon title={preview.issueMessage ?? 'Chưa thể phát hành hóa đơn kỳ này.'} style={{ marginBottom: 16 }} />}
    {preview && <Descriptions bordered column={1} size="small">
      <Descriptions.Item label="Gói thuê">{preview.servicePackage} · {Number(preview.capacityM3)} m³</Descriptions.Item>
      <Descriptions.Item label="Kỳ thuê tiếp theo">{preview.periodStart} — {preview.periodEnd}</Descriptions.Item>
      <Descriptions.Item label="Hạn thanh toán">Trước khi bắt đầu kỳ thuê</Descriptions.Item>
      <Descriptions.Item label="Tiền thuê">{formatCurrency(fee)}</Descriptions.Item>
      <Descriptions.Item label={`VAT (${Number(preview.vatRate)}%)`}>{formatCurrency(vat)}</Descriptions.Item>
      <Descriptions.Item label="Tổng thanh toán"><b>{formatCurrency(fee + vat)}</b></Descriptions.Item>
    </Descriptions>}
  </Drawer>
}
