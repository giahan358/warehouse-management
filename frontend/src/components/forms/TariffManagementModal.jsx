import { useCallback, useEffect, useState } from 'react'
import { Alert, Button, DatePicker, Form, Input, InputNumber, Modal, Select, Space, Table, Tag, message } from 'antd'
import dayjs from 'dayjs'
import tariffApi from '../../api/tariffApi'
import { enumLabel } from '../../utils/enumLabels'

const SERVICE_TYPES = ['STORAGE', 'INBOUND', 'OUTBOUND', 'PACKING', 'OTHER']
export default function TariffManagementModal({ open, onClose }) {
  const [form] = Form.useForm()
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  const load = useCallback(async () => { setLoading(true); try { setRows(await tariffApi.getAll({ page: 0, size: 100 })) } catch (e) { message.error(e?.response?.data?.message ?? 'Không tải được biểu phí') } finally { setLoading(false) } }, [])
  useEffect(() => { if (open) Promise.resolve().then(load) }, [open, load])
  const save = async () => {
    const v = await form.validateFields(); setSaving(true)
    try {
      await tariffApi.create({ ...v, effectiveFrom: v.effectiveFrom.format('YYYY-MM-DD'), effectiveTo: v.effectiveTo?.format('YYYY-MM-DD') ?? null })
      message.success('Đã tạo biểu phí'); form.resetFields(); await load()
    } catch (e) { message.error(e?.response?.data?.message ?? 'Không thể tạo biểu phí') } finally { setSaving(false) }
  }
  const toggle = async (row) => { try { await tariffApi.setStatus(row.id, row.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE'); await load() } catch (e) { message.error(e?.response?.data?.message ?? 'Không cập nhật được trạng thái') } }
  return <Modal open={open} onCancel={onClose} title="Quản lý biểu phí dịch vụ" width={900} footer={<Button onClick={onClose}>Đóng</Button>}>
    <Alert type="info" showIcon style={{ marginBottom: 16 }} title="Phí thuê theo gói: chọn loại Lưu kho, đơn vị tháng và gói áp dụng. Để trống gói nếu biểu phí dùng chung. Chỉ biểu phí đang hoạt động và trong thời gian hiệu lực mới được áp dụng." />
    <Form form={form} layout="inline" style={{ marginBottom: 16 }} initialValues={{ effectiveFrom: dayjs() }}>
      <Form.Item name="code" rules={[{ required: true }]}><Input placeholder="Mã biểu phí" /></Form.Item>
      <Form.Item name="name" rules={[{ required: true }]}><Input placeholder="Tên dịch vụ" /></Form.Item>
      <Form.Item name="serviceType" rules={[{ required: true }]}><Select placeholder="Loại" style={{ width: 130 }} options={SERVICE_TYPES.map(value => ({ value, label: enumLabel(value) }))} /></Form.Item>
      <Form.Item name="unit" rules={[{ required: true }]}><Input placeholder="Đơn vị" style={{ width: 90 }} /></Form.Item>
      <Form.Item name="unitPrice" rules={[{ required: true }]}><InputNumber min={0} placeholder="Đơn giá" /></Form.Item>
      <Form.Item name="servicePackage"><Select allowClear placeholder="Tất cả các gói" style={{ width: 150 }} options={['STANDARD', 'PRO', 'ENTERPRISE'].map(value => ({ value, label: value }))} /></Form.Item>
      <Form.Item name="effectiveFrom" rules={[{ required: true }]}><DatePicker placeholder="Hiệu lực từ" /></Form.Item>
      <Form.Item name="effectiveTo"><DatePicker placeholder="Đến ngày" /></Form.Item>
      <Form.Item><Button type="primary" loading={saving} onClick={save}>Thêm</Button></Form.Item>
    </Form>
    <Table rowKey="id" size="small" loading={loading} dataSource={rows} pagination={{ pageSize: 10, showSizeChanger: false }} columns={[
      { title: 'Mã', dataIndex: 'code' }, { title: 'Dịch vụ', dataIndex: 'name' }, { title: 'Loại', dataIndex: 'service_type', render: (value) => enumLabel(value) },
      { title: 'Gói', dataIndex: 'service_package', render: value => value || 'Dùng chung' },
      { title: 'Đơn vị', dataIndex: 'unit' }, { title: 'Đơn giá', dataIndex: 'unit_price' }, { title: 'Hiệu lực', render: (_, r) => `${r.effective_from} – ${r.effective_to ?? '∞'}` },
      { title: 'Trạng thái', dataIndex: 'status', render: (s) => <Tag color={s === 'ACTIVE' ? 'green' : 'default'}>{enumLabel(s)}</Tag> },
      { title: '', render: (_, r) => <Button size="small" onClick={() => toggle(r)}>{r.status === 'ACTIVE' ? 'Ngừng' : 'Kích hoạt'}</Button> },
    ]} />
    <Space />
  </Modal>
}
