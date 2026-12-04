import { useCallback, useEffect, useState } from 'react'
import { Button, Form, Input, InputNumber, Modal, Space, Switch, Table, Tag, message } from 'antd'
import { CarOutlined, PlusOutlined } from '@ant-design/icons'
import vehicleApi from '../../api/vehicleApi'
import PageHeader from '../../components/common/PageHeader'

const emptyVehicle = { plateNumber: '', vehicleType: '', carrierName: '', capacityTons: null }
const errorMessage = (error) => error?.response?.data?.error?.message ?? error?.message ?? 'Có lỗi khi thao tác phương tiện.'

export default function VehicleListPage() {
  const [rows, setRows] = useState([])
  const [loading, setLoading] = useState(true)
  const [editing, setEditing] = useState(null)
  const [modalOpen, setModalOpen] = useState(false)
  const [saving, setSaving] = useState(false)
  const [form] = Form.useForm()

  const load = useCallback(async () => {
    setLoading(true)
    try { setRows(await vehicleApi.getVehicles({ activeOnly: false })) }
    catch (error) { message.error(errorMessage(error)) }
    finally { setLoading(false) }
  }, [])
  useEffect(() => { load() }, [load])

  const openForm = (vehicle = null) => {
    setEditing(vehicle)
    form.setFieldsValue(vehicle ? { ...vehicle } : emptyVehicle)
    setModalOpen(true)
  }

  const save = async () => {
    const values = await form.validateFields()
    setSaving(true)
    try {
      if (editing) await vehicleApi.updateVehicle(editing.id, values)
      else await vehicleApi.createVehicle(values)
      message.success(editing ? 'Đã cập nhật phương tiện.' : 'Đã thêm phương tiện.')
      setEditing(null)
      setModalOpen(false)
      await load()
    } catch (error) { message.error(errorMessage(error)) }
    finally { setSaving(false) }
  }

  const setStatus = async (vehicle, active) => {
    try {
      const row = await vehicleApi.setVehicleStatus(vehicle.id, active ? 'ACTIVE' : 'INACTIVE')
      setRows((current) => current.map((item) => item.id === row.id ? row : item))
      message.success(active ? 'Đã bật phương tiện.' : 'Đã ngừng phương tiện.')
    } catch (error) { message.error(errorMessage(error)) }
  }

  const columns = [
    { title: 'BIỂN SỐ XE', dataIndex: 'plateNumber', render: (value) => <b className="mono-link">{value}</b> },
    { title: 'LOẠI XE / TẢI TRỌNG', dataIndex: 'vehicleType' },
    { title: 'ĐƠN VỊ VẬN TẢI', dataIndex: 'carrierName' },
    { title: 'TẢI TRỌNG TỐI ĐA', dataIndex: 'capacityTons', render: (value) => value == null ? '—' : `${value} tấn` },
    { title: 'TRẠNG THÁI', dataIndex: 'status', render: (value) => <Tag color={value === 'ACTIVE' ? 'green' : 'default'}>{value === 'ACTIVE' ? 'Đang hoạt động' : 'Ngừng hoạt động'}</Tag> },
    { title: 'THAO TÁC', render: (_, row) => <Space><Button size="small" onClick={() => openForm(row)}>Sửa</Button><Switch checked={row.status === 'ACTIVE'} checkedChildren="Bật" unCheckedChildren="Tắt" onChange={(checked) => setStatus(row, checked)} /></Space> },
  ]

  return <div className="page">
    <PageHeader eyebrow="PORTAL QUẢN TRỊ / VẬN HÀNH KHO / PHƯƠNG TIỆN" title="Danh mục phương tiện" tag="Kho SGU"
      extra={<Button type="primary" icon={<PlusOutlined />} onClick={() => openForm()}>Thêm phương tiện</Button>} />
    <div className="card-flat" style={{ padding: 0 }}><Table rowKey="id" loading={loading} columns={columns} dataSource={rows} pagination={{ pageSize: 10, showSizeChanger: false }} /></div>
    <Modal open={modalOpen} title={<><CarOutlined /> {editing ? 'Cập nhật phương tiện' : 'Thêm phương tiện'}</>} onCancel={() => { setModalOpen(false); setEditing(null); form.resetFields() }} onOk={save} confirmLoading={saving} destroyOnHidden>
      <Form form={form} layout="vertical" initialValues={emptyVehicle}>
        <Form.Item name="plateNumber" label="Biển số xe" rules={[{ required: true, message: 'Nhập biển số xe.' }, { max: 20 }]}><Input maxLength={20} placeholder="Ví dụ: 51D-123.45" /></Form.Item>
        <Form.Item name="vehicleType" label="Loại xe" rules={[{ required: true, message: 'Nhập loại xe.' }, { max: 40 }]}><Input maxLength={40} placeholder="Xe tải 3.5 tấn" /></Form.Item>
        <Form.Item name="carrierName" label="Đơn vị vận tải" rules={[{ required: true, message: 'Nhập đơn vị vận tải.' }, { max: 120 }]}><Input maxLength={120} /></Form.Item>
        <Form.Item name="capacityTons" label="Tải trọng tối đa (tấn)"><InputNumber min={0} precision={2} style={{ width: '100%' }} /></Form.Item>
      </Form>
    </Modal>
  </div>
}
