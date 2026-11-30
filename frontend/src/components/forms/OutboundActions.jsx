import { useState } from 'react'
import { Button, Input, Modal, Space, message } from 'antd'
import { cancelOutbound, sendOutbound, internalError } from '../../api/internalApi'
export default function OutboundActions({ order, onDone }) {
  const [open, setOpen] = useState(false)
  const [reason, setReason] = useState('')
  const [busy, setBusy] = useState(false)
  const run = async (cancel) => {
    setBusy(true)
    try { const result = cancel ? await cancelOutbound(order.orderId ?? order.id, reason.trim()) : await sendOutbound(order.orderId ?? order.id); if (!cancel && result?.status === 'FAILED') { message.error(result.errorMessage ?? 'Gửi email thất bại'); return } message.success(cancel ? 'Đã hủy đơn xuất' : 'Đã xử lý gửi email'); setOpen(false); setReason(''); await onDone?.() }
    catch(e) { message.error(internalError(e)) } finally { setBusy(false) }
  }
  return <Space wrap>
    <Button size="small" loading={busy} onClick={() => run(false)}>Gửi lại email</Button>
    {order.status === 'PENDING' && <Button size="small" danger onClick={() => setOpen(true)}>Hủy đơn</Button>}
    <Modal open={open} title={`Hủy đơn ${order.id}`} onCancel={() => setOpen(false)} onOk={() => run(true)} confirmLoading={busy} okText="Xác nhận hủy" okButtonProps={{ danger: true }}><Input.TextArea maxLength={500} value={reason} onChange={e => setReason(e.target.value)} placeholder="Lý do hủy đơn" /></Modal>
  </Space>
}
