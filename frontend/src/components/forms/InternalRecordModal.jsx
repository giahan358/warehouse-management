import { useEffect, useState } from 'react'
import { Alert, Checkbox, Descriptions, Form, Input, InputNumber, Modal, Select, Spin, message } from 'antd'
import { getRecord, internalError, saveRecord } from '../../api/internalApi'
import metaApi from '../../api/metaApi'
import warehouseZoneApi from '../../api/warehouseZoneApi'
import { enumLabel } from '../../utils/enumLabels'

const customerFields = ['businessName', 'phone', 'address', 'taxCode', 'legalRepresentative', 'billingEmail', 'servicePackage', 'capacityM3', 'bankName', 'bankAccountNumber', 'bankAccountHolder']
const productFields = ['sku', 'name', 'category', 'description', 'unit', 'lengthCm', 'widthCm', 'heightCm', 'weightKg', 'unitsPerPallet', 'palletTiers', 'masterCartonDescription', 'preferredZoneId', 'fragile', 'minStockQuantity', 'maxStockQuantity']
const labels = { businessName: 'Tên doanh nghiệp', phone: 'Điện thoại', address: 'Địa chỉ', taxCode: 'Mã số thuế', legalRepresentative: 'Người đại diện', billingEmail: 'Email nhận hóa đơn', servicePackage: 'Gói dịch vụ', capacityM3: 'Sức chứa (m³)', bankName: 'Ngân hàng', bankAccountNumber: 'Số tài khoản', bankAccountHolder: 'Chủ tài khoản', sku: 'SKU', name: 'Tên sản phẩm', category: 'Danh mục', description: 'Mô tả', unit: 'Đơn vị', lengthCm: 'Dài (cm)', widthCm: 'Rộng (cm)', heightCm: 'Cao (cm)', weightKg: 'Trọng lượng (kg)', unitsPerPallet: 'Đơn vị / pallet', palletTiers: 'Số tầng pallet', masterCartonDescription: 'Quy cách thùng ngoài', preferredZoneId: 'Zone phù hợp', fragile: 'Hàng dễ vỡ', minStockQuantity: 'Ngưỡng tồn tối thiểu', maxStockQuantity: 'Ngưỡng tồn tối đa', fullName: 'Họ tên', email: 'Email', role: 'Vai trò', status: 'Trạng thái', id: 'ID', amount: 'Số tiền', paymentMethod: 'Phương thức', invoiceId: 'ID hóa đơn', paidAt: 'Thanh toán lúc', createdAt: 'Ngày tạo', vnpTxnRef: 'Mã giao dịch', vnpTransactionNo: 'Mã VNPay', vnpBankCode: 'Ngân hàng', volumeM3: 'Thể tích (m³)', onHand: 'Tồn thực tế', allocated: 'Tạm giữ', available: 'Khả dụng' }
export default function InternalRecordModal({ target, onClose, onSaved }) {
  const [form] = Form.useForm()
  const [record, setRecord] = useState(null)
  const [options, setOptions] = useState({})
  const [zones, setZones] = useState([])
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    if (!target) return
    let active = true
    setLoading(true); setError(''); setRecord(null); form.resetFields()
    Promise.all([getRecord(target.path), target.edit ? metaApi.getOptions() : Promise.resolve({}), target.edit && target.kind === 'product' ? warehouseZoneApi.getZones({ activeOnly: true }) : Promise.resolve([])])
      .then(([row, meta, zoneRows]) => { if (active) { setRecord(row); setOptions(meta ?? {}); setZones(zoneRows); form.setFieldsValue(target.kind === 'product' ? { ...row, unit: row.unit?.trim().toLowerCase() } : row) } })
      .catch(e => { if (active) setError(internalError(e)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [target, form])
  const save = async () => {
    const values = await form.validateFields()
    const payload = target.kind === 'product'
      ? { ...values, trackExpiry: record.trackExpiry, expiryWarningDays: record.expiryWarningDays }
      : values
    setSaving(true)
    try { await saveRecord(target.path, payload); message.success('Đã lưu thay đổi'); onSaved?.(); onClose() }
    catch (e) { message.error(internalError(e)) }
    finally { setSaving(false) }
  }
  const fields = target?.kind === 'customer' ? customerFields : productFields
  const required = target?.kind === 'customer' ? ['businessName', 'phone', 'address', 'servicePackage', 'capacityM3'] : ['sku', 'name', 'unit', 'lengthCm', 'widthCm', 'heightCm']
  return <Modal open={!!target} title={target?.title} onCancel={onClose} onOk={target?.edit ? save : onClose} okText={target?.edit ? 'Lưu thay đổi' : 'Đóng'} confirmLoading={saving} okButtonProps={{ disabled: loading || !!error }} cancelButtonProps={{ style: target?.edit ? {} : { display: 'none' } }} width={680}>
    <Spin spinning={loading}>{error && <Alert type="error" showIcon title={error} />}
      {record && (target?.edit ? <Form form={form} layout="vertical">
        {fields.map(name => {
          const numeric = ['capacityM3', 'lengthCm', 'widthCm', 'heightCm', 'weightKg', 'unitsPerPallet', 'palletTiers', 'minStockQuantity', 'maxStockQuantity'].includes(name)
          const choices = name === 'servicePackage' ? options.servicePackages : name === 'category' ? options.categories : name === 'unit' ? (options.units ?? []) : null
          return <Form.Item key={name} name={name} label={labels[name]} valuePropName={name === 'fragile' ? 'checked' : 'value'} rules={[{ required: required.includes(name), message: 'Vui lòng nhập ' + labels[name] }, ...(name === 'billingEmail' ? [{ type: 'email' }] : [])]}>
            {numeric ? <InputNumber min={0} precision={['unitsPerPallet', 'palletTiers'].includes(name) ? 0 : undefined} style={{ width: '100%' }} /> : name === 'fragile' ? <Checkbox /> : name === 'preferredZoneId' ? <Select allowClear options={zones.map(zone => ({ value: zone.id, label: `${zone.zoneCode} · ${zone.name}` }))} /> : choices ? <Select options={choices.map(value => ({ value, label: enumLabel(value) }))} /> : <Input maxLength={name === 'description' ? undefined : name === 'address' ? 500 : ['phone','taxCode'].includes(name) ? 20 : ['unit','bankAccountNumber'].includes(name) ? 30 : name === 'sku' || name === 'bankName' ? 100 : ['legalRepresentative','bankAccountHolder'].includes(name) ? 150 : name === 'billingEmail' ? 255 : 200} />}
          </Form.Item>
        })}
      </Form> : <Descriptions bordered column={1} size="small" items={Object.entries(record).filter(([key, value]) => labels[key] && value != null && typeof value !== 'object').map(([key, value]) => ({ key, label: labels[key], children: typeof value === 'boolean' ? (value ? 'Có' : 'Không') : ['servicePackage', 'category', 'status', 'role', 'paymentMethod'].includes(key) ? enumLabel(value) : String(value) }))} />)}
    </Spin>
  </Modal>
}
