import { useEffect, useState } from 'react'
import { Button, Form, Input, Modal, Select, message } from 'antd'
import { VerticalAlignTopOutlined } from '@ant-design/icons'
import inventoryApi from '../../api/inventoryApi'
import PopupHeader, { modalStyles } from '../common/PopupHeader'
import warehouseLocationApi from '../../api/warehouseLocationApi'

const required = (msg) => [{ required: true, message: msg }]

// Modal "Điều chuyển vị trí lưu kho" — 1 SKU (có số lượng) hoặc nhiều SKU (hàng loạt)
export default function RelocationModal({ open, targets = [], onClose, onDone }) {
  const [form] = Form.useForm()
  const [submitting, setSubmitting] = useState(false)
  const [locations, setLocations] = useState([])
  const single = targets.length === 1 ? targets[0] : null

  useEffect(() => {
    if (!open) return
    form.resetFields()
    warehouseLocationApi.getLocations({ activeOnly: true }).then(setLocations).catch((error) => {
      setLocations([])
      message.error(error?.response?.data?.error?.message ?? 'Không tải được danh mục vị trí kho')
    })
  }, [open, single, form])

  const handleSubmit = async () => {
    const v = await form.validateFields()
    const destination = locations.find((location) => location.locationCode === v.locationCode)
    if (!destination) return message.error('Chọn một vị trí BIN/Rack đang hoạt động.')
    setSubmitting(true)
    try {
      await inventoryApi.relocate({ targets, locationCode: destination.locationCode, zoneId: destination.zoneId, reason: v.reason })
      message.success(`Đã cập nhật vị trí lưu kho cho ${targets.length} SKU tại ${destination.locationCode}.`)
      onDone?.()
      onClose()
    } catch (e) {
      message.error(e?.response?.data?.message ?? 'Không thể xuất lệnh điều chuyển')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal open={open} onCancel={onClose} width={520} centered afterClose={() => form.resetFields()}
      styles={modalStyles}
      title={<PopupHeader icon={<VerticalAlignTopOutlined />} title="Điều Chuyển Vị Trí Lưu Kho" />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button onClick={onClose}>Hủy Bỏ</Button>
          <Button type="primary" loading={submitting} onClick={handleSubmit}>Xác Nhận & Xuất Lệnh Xe Nâng</Button>
        </div>
      }>
      <div style={{ background: '#eff4ff', borderRadius: 8, padding: 12, marginBottom: 16 }}>
        {single ? (
          <>
            <div>Mã SKU: <b className="mono-link">{single.sku}</b></div>
            <div>Vị trí hiện tại: <span className="chip mono">{single.bin}</span></div>
            <div>Số lượng hiện tại: <b>{single.onHand} {single.unit ?? 'đơn vị'}</b></div>
          </>
        ) : (
          <div>Điều chuyển hàng loạt <b>{targets.length}</b> mã SKU: <span className="mono">{targets.map((t) => t.sku).join(', ')}</span></div>
        )}
      </div>

      <Form form={form} layout="vertical">
        <Form.Item name="locationCode" label="Vị trí BIN/Rack đích" rules={required('Chọn vị trí BIN/Rack')}>
          <Select showSearch optionFilterProp="label" placeholder="Chọn vị trí đang hoạt động"
            notFoundContent="Chưa có vị trí BIN/Rack hoạt động"
            options={locations.map((location) => ({ value: location.locationCode, label: `${location.locationCode} · Zone ${location.zoneCode} · ${location.zoneName}` }))} />
        </Form.Item>
        <Form.Item name="reason" label="Lý do điều chuyển" style={{ marginBottom: 0 }}>
          <Input.TextArea rows={2} placeholder="Nhập ghi chú cho nhân sự xe nâng..." />
        </Form.Item>
      </Form>
    </Modal>
  )
}
