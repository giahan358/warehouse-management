import { useEffect, useState } from 'react'
import { Button, Form, Input, InputNumber, Modal, Radio, Select, Space, Table, Tag, message } from 'antd'
import { AuditOutlined } from '@ant-design/icons'
import axiosClient from '../../api/internalClient'
import { unwrapApi, unwrapPage } from '../../api/apiResponse'
import warehouseZoneApi from '../../api/warehouseZoneApi'
import { useAuth } from '../../contexts/AuthContext'
import PopupHeader, { modalStyles } from '../common/PopupHeader'
import { enumLabel } from '../../utils/enumLabels'

export default function AuditModal({ open, onClose, onChanged }) {
  const { user } = useAuth()
  const [form] = Form.useForm()
  const [rows, setRows] = useState([])
  const [zones, setZones] = useState([])
  const [loading, setLoading] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [detail, setDetail] = useState(null)
  const [countDrafts, setCountDrafts] = useState({})

  const load = async () => {
    setLoading(true)
    try {
      const [page, zoneRows] = await Promise.all([
        axiosClient.get('/inventory-audits', { params: { page: 0, size: 50 } }).then(unwrapPage),
        warehouseZoneApi.getZones({ activeOnly: true }),
      ])
      setRows(page.items); setZones(zoneRows)
    } catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không tải được phiếu kiểm kê') }
    finally { setLoading(false) }
  }
  useEffect(() => { if (open) load() }, [open])

  const create = async () => {
    const v = await form.validateFields()
    setSubmitting(true)
    try {
      const body = { name: v.name, scope: v.scope, zoneId: v.scope === 'ZONE' ? v.zoneId : undefined }
      const audit = unwrapApi(await axiosClient.post('/inventory-audits', body))
      message.success(`Đã tạo phiếu ${audit.audit_code ?? audit.auditCode ?? ''}`)
      form.resetFields(); await load(); onChanged?.()
    } catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không tạo được phiếu kiểm kê') }
    finally { setSubmitting(false) }
  }

  const openDetail = async (row) => {
    try { const next = unwrapApi(await axiosClient.get(`/inventory-audits/${row.id}`)); setDetail(next); setCountDrafts(Object.fromEntries((next.items ?? []).map((item) => [item.itemId, item.countedQuantity]))) }
    catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không tải được chi tiết phiếu') }
  }
  const action = async (path, body) => {
    try { unwrapApi(await axiosClient.post(path, body ?? {})); message.success('Đã cập nhật phiếu kiểm kê'); await load(); if (detail) await openDetail(detail); onChanged?.() }
    catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không cập nhật được phiếu') }
  }
  const saveCount = async (itemId, countedQuantity, note) => {
    try { unwrapApi(await axiosClient.put(`/inventory-audits/${detail.id}/items/${itemId}/count`, { countedQuantity, note })); await openDetail(detail); message.success('Đã lưu số đếm') }
    catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không lưu được số đếm') }
  }
  const columns = [
    { title: 'Mã phiếu', dataIndex: 'audit_code', render: (v, r) => <Button type="link" onClick={() => openDetail(r)}>{v}</Button> },
    { title: 'Tên', dataIndex: 'name' }, { title: 'Phạm vi', dataIndex: 'scope', render: (value) => enumLabel(value) },
    { title: 'Trạng thái', dataIndex: 'status', render: (v) => <Tag color={v === 'CONFIRMED' ? 'green' : v === 'COUNTING' ? 'blue' : 'default'}>{enumLabel(v)}</Tag> },
    { title: 'Thao tác', render: (_, r) => <Space>
      {r.status === 'DRAFT' && <Button size="small" onClick={() => action(`/inventory-audits/${r.id}/start`, {})}>Bắt đầu</Button>}
      {r.status === 'COUNTING' && <Button size="small" onClick={() => openDetail(r)}>Nhập số đếm</Button>}
      {r.status === 'COUNTING' && user?.role === 'ADMIN' && <Button size="small" type="primary" onClick={() => action(`/inventory-audits/${r.id}/confirm`, {})}>Xác nhận tồn</Button>}
      {['DRAFT','COUNTING'].includes(r.status) && user?.role === 'ADMIN' && <Button size="small" danger onClick={() => action(`/inventory-audits/${r.id}/cancel`, { reason: 'Hủy theo thao tác Admin' })}>Hủy</Button>}
    </Space> },
  ]
  const itemColumns = [
    { title: 'SKU / Sản phẩm', render: (_, r) => <><b>{r.sku}</b><div className="text-muted">{r.productName}</div></> },
    { title: 'Hệ thống', dataIndex: 'systemQuantity' },
    { title: 'Thực đếm', render: (_, r) => <Space><InputNumber min={0} precision={3} disabled={detail?.status !== 'COUNTING'} value={countDrafts[r.itemId] ?? undefined} onChange={(value) => setCountDrafts((current) => ({ ...current, [r.itemId]: value }))} /><Button size="small" disabled={detail?.status !== 'COUNTING' || countDrafts[r.itemId] == null} onClick={() => saveCount(r.itemId, countDrafts[r.itemId], r.note)}>Lưu</Button></Space> },
    { title: 'Lệch', dataIndex: 'variance' },
  ]

  return <>
    <Modal open={open} onCancel={onClose} width={1050} centered styles={modalStyles} title={<PopupHeader icon={<AuditOutlined />} title="Phiếu kiểm kê kho" subtitle="Tạo, nhập số đếm và xác nhận điều chỉnh tồn kho" />} footer={<Button onClick={onClose}>Đóng</Button>}>
      <Form form={form} layout="inline" style={{ marginBottom: 16 }} initialValues={{ scope: 'FULL' }}>
        <Form.Item name="name" rules={[{ required: true }]}><Input placeholder="Tên đợt kiểm kê" style={{ width: 220 }} /></Form.Item>
        <Form.Item name="scope"><Radio.Group options={[{ value: 'FULL', label: 'Toàn kho' }, { value: 'ZONE', label: 'Theo zone' }]} /></Form.Item>
        <Form.Item noStyle shouldUpdate={(a,b)=>a.scope!==b.scope}>{({getFieldValue})=>getFieldValue('scope')==='ZONE'&&<Form.Item name="zoneId" rules={[{required:true}]}><Select placeholder="Chọn zone" style={{width:170}} options={zones.map(z=>({value:z.id,label:`${z.zoneCode} · ${z.name}`}))}/></Form.Item>}</Form.Item>
        <Button type="primary" loading={submitting} onClick={create}>Tạo phiếu</Button>
      </Form>
      <Table rowKey="id" loading={loading} columns={columns} dataSource={rows} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
    </Modal>
    <Modal open={!!detail} onCancel={()=>setDetail(null)} title={detail?.audit_code ?? 'Chi tiết kiểm kê'} width={850} footer={<Button onClick={()=>setDetail(null)}>Đóng</Button>}>
      <div style={{marginBottom:12}}>{detail?.name} · {enumLabel(detail?.status)}</div>
      <Table rowKey="itemId" columns={itemColumns} dataSource={detail?.items ?? []} pagination={{ pageSize: 10, showSizeChanger: false }} size="small" />
    </Modal>
  </>
}
