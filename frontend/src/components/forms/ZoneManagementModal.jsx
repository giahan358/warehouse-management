import { useEffect, useState } from 'react'
import { Button, Form, Input, InputNumber, Modal, Select, Space, Table, Tag, message } from 'antd'
import warehouseZoneApi from '../../api/warehouseZoneApi'
import { skuCategoryOptions } from '../../constants/internalOptions'
import { enumLabel } from '../../utils/enumLabels'

export default function ZoneManagementModal({ open, onClose, onChanged }) {
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  const [editing, setEditing] = useState(null)
  const [form] = Form.useForm()

  const load = async () => {
    setLoading(true)
    try { setRows(await warehouseZoneApi.getZones({ activeOnly: false })) }
    catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không tải được cấu hình zone') }
    finally { setLoading(false) }
  }
  useEffect(() => { if (open) load() }, [open])

  const edit = (row) => { setEditing(row); form.setFieldsValue({ name: row.name, capacityM3: Number(row.capacityM3), storageCondition: row.storageCondition, allowedCategories: row.allowedCategories ?? [] }) }
  const reset = () => { setEditing(null); form.resetFields() }
  const save = async () => {
    const values = await form.validateFields()
    setSaving(true)
    try {
      if (editing) await warehouseZoneApi.updateZone(editing.id, values)
      else await warehouseZoneApi.createZone({ ...values, zoneCode: values.zoneCode.trim().toUpperCase() })
      message.success(editing ? 'Đã cập nhật zone' : 'Đã tạo zone')
      reset(); await load(); onChanged?.()
    } catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không lưu được zone') }
    finally { setSaving(false) }
  }
  const toggle = async (row) => {
    try {
      await warehouseZoneApi.setZoneStatus(row.id, row.status === 'ACTIVE' ? 'INACTIVE' : 'ACTIVE')
      message.success('Đã cập nhật trạng thái zone'); await load(); onChanged?.()
    } catch (e) { message.error(e?.response?.data?.error?.message ?? e.message ?? 'Không cập nhật được zone') }
  }

  return <Modal open={open} onCancel={onClose} width={900} title="Cấu hình zone và sức chứa" footer={<Button onClick={onClose}>Đóng</Button>}>
    <div style={{ display: 'grid', gridTemplateColumns: 'minmax(250px, 0.8fr) minmax(0, 1.5fr)', gap: 20 }}>
      <Form form={form} layout="vertical" onFinish={save}>
        {!editing && <Form.Item name="zoneCode" label="Mã zone" rules={[{ required: true, pattern: /^[A-Z]$/, message: 'Mã zone dùng một ký tự A-Z để khớp mã vị trí kho' }]}><Input maxLength={1} style={{ textTransform: 'uppercase' }} placeholder="VD: A" /></Form.Item>}
        <Form.Item name="name" label="Tên zone" rules={[{ required: true, max: 120 }]}><Input /></Form.Item>
        <Form.Item name="capacityM3" label="Sức chứa (m³)" rules={[{ required: true }]}><InputNumber min={0} precision={3} style={{ width: '100%' }} /></Form.Item>
        <Form.Item name="storageCondition" label="Điều kiện bảo quản"><Input maxLength={100} /></Form.Item>
        <Form.Item name="allowedCategories" label="Danh mục hàng phù hợp"><Select mode="multiple" allowClear options={skuCategoryOptions.map((option) => ({ value: option.value, label: option.label }))} /></Form.Item>
        <Space><Button type="primary" htmlType="submit" loading={saving}>{editing ? 'Lưu thay đổi' : 'Thêm zone'}</Button>{editing && <Button onClick={reset}>Hủy sửa</Button>}</Space>
      </Form>
      <Table size="small" rowKey="id" loading={loading} dataSource={rows} pagination={{ pageSize: 6 }} columns={[
        { title: 'Zone', render: (_, r) => <><b>{r.zoneCode}</b><div className="text-muted">{r.name}</div></> },
        { title: 'Đã dùng / Sức chứa', render: (_, r) => `${Number(r.usedM3 ?? 0).toLocaleString('vi-VN')} / ${Number(r.capacityM3).toLocaleString('vi-VN')} m³` },
        { title: 'Trạng thái', render: (_, r) => <Tag color={r.status === 'ACTIVE' ? 'green' : 'default'}>{enumLabel(r.status)}</Tag> },
        { title: 'Thao tác', render: (_, r) => <Space><Button size="small" onClick={() => edit(r)}>Sửa</Button><Button size="small" onClick={() => toggle(r)}>{r.status === 'ACTIVE' ? 'Ngừng' : 'Kích hoạt'}</Button></Space> },
      ]} />
    </div>
  </Modal>
}
