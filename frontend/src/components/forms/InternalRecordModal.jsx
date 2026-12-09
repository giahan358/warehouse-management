import { useEffect, useState } from 'react'
import { Alert, Checkbox, Descriptions, Form, Input, InputNumber, Modal, Select, Spin, message } from 'antd'
import { getRecord, internalError, saveRecord } from '../../api/internalApi'
import metaApi from '../../api/metaApi'
import { enumLabel } from '../../utils/enumLabels'
import servicePlanApi from '../../api/servicePlanApi'

const customerFields = ['businessName', 'phone', 'address', 'taxCode', 'legalRepresentative', 'billingEmail', 'servicePackage', 'capacityM3']
const productFields = ['sku', 'name', 'category', 'description', 'unit', 'lengthCm', 'widthCm', 'heightCm', 'masterCartonDescription', 'fragile', 'minStockQuantity', 'maxStockQuantity']
const labels = { businessName: 'Tên doanh nghiệp', phone: 'Điện thoại', address: 'Địa chỉ', taxCode: 'Mã số thuế', legalRepresentative: 'Người đại diện', billingEmail: 'Email nhận hóa đơn', servicePackage: 'Gói dịch vụ', capacityM3: 'Sức chứa (m³)', sku: 'SKU', name: 'Tên sản phẩm', category: 'Danh mục', description: 'Mô tả', unit: 'Đơn vị', lengthCm: 'Dài (cm)', widthCm: 'Rộng (cm)', heightCm: 'Cao (cm)', unitsPerPallet: 'Đơn vị / pallet', palletTiers: 'Số tầng pallet', masterCartonDescription: 'Quy cách thùng ngoài', preferredZoneId: 'Zone phù hợp', fragile: 'Hàng dễ vỡ', minStockQuantity: 'Ngưỡng tồn tối thiểu', maxStockQuantity: 'Ngưỡng tồn tối đa', fullName: 'Họ tên', email: 'Email', role: 'Vai trò', status: 'Trạng thái', id: 'ID', amount: 'Số tiền', paymentMethod: 'Phương thức', invoiceId: 'ID hóa đơn', paidAt: 'Thanh toán lúc', createdAt: 'Ngày tạo', vnpTxnRef: 'Mã giao dịch', vnpTransactionNo: 'Mã VNPay', vnpBankCode: 'Ngân hàng', volumeM3: 'Thể tích (m³)', onHand: 'Tồn thực tế', available: 'Khả dụng' }
export default function InternalRecordModal({ target, onClose, onSaved }) {
  const [form] = Form.useForm()
  const [record, setRecord] = useState(null)
  const stockUnit = Form.useWatch('unit', form) || record?.unit || 'đơn vị'
  const [options, setOptions] = useState({})
  const [plans, setPlans] = useState([])
  useEffect(() => {
    if (target?.edit && target.kind === 'customer') {
      servicePlanApi.getAll().then(setPlans).catch(() => setPlans([]))
    }
  }, [target])
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    if (!target) return
    let active = true
    const begin = Promise.resolve().then(() => { if (active) { setLoading(true); setError(''); setRecord(null); form.resetFields() } })
    begin.then(() => Promise.all([getRecord(target.path), target.edit ? metaApi.getOptions() : Promise.resolve({})]))
      .then(([row, meta]) => { if (active) { setRecord(row); setOptions(meta ?? {}); form.setFieldsValue(target.kind === 'product' ? { ...row, unit: row.unit?.trim().toLowerCase() } : row) } })
      .catch(e => { if (active) setError(internalError(e)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [target, form])
  const save = async () => {
    const values = await form.validateFields()
    const payload = target.kind === 'product'
      ? { ...values, weightKg: record.weightKg, preferredZoneId: record.preferredZoneId, unitsPerPallet: record.unitsPerPallet, palletTiers: record.palletTiers,
          trackExpiry: record.trackExpiry, expiryWarningDays: record.expiryWarningDays }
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
        {target.kind === 'product' && record.dimensionsLocked && <Alert type="info" showIcon style={{ marginBottom: 12 }} title="Kích thước đang khóa vì sản phẩm còn tồn, giữ chỗ hoặc có phiếu nhập/xuất đang xử lý." />}
        {fields.map(name => {
          const numeric = ['capacityM3', 'lengthCm', 'widthCm', 'heightCm', 'minStockQuantity', 'maxStockQuantity'].includes(name)
          const choices = name === 'servicePackage' ? options.servicePackages : name === 'category' ? options.categories : name === 'unit' ? (options.units ?? []) : null
          const productLabels = { unit: 'Đơn vị quản lý tồn kho', lengthCm: `Chiều dài một ${stockUnit} (cm)`, widthCm: `Chiều rộng một ${stockUnit} (cm)`, heightCm: `Chiều cao một ${stockUnit} (cm)` }
          const label = target.kind === 'product' ? (productLabels[name] ?? labels[name]) : labels[name]
          const extra = target.kind !== 'product' ? undefined : name === 'unit' ? 'Số lượng nhập/xuất được tính theo đơn vị này.' : ['lengthCm', 'widthCm', 'heightCm'].includes(name) ? 'Gồm cả bao bì khi lưu kho.' : undefined
          return <Form.Item key={name} name={name} label={label} extra={extra} valuePropName={name === 'fragile' ? 'checked' : 'value'} rules={[{ required: required.includes(name), message: 'Vui lòng nhập ' + label }, ...(name === 'billingEmail' ? [{ type: 'email' }] : [])]}>
            {numeric ? <InputNumber min={0} style={{ width: '100%' }} disabled={(target?.kind === 'customer' && name === 'capacityM3') || (target?.kind === 'product' && record.dimensionsLocked && ['lengthCm', 'widthCm', 'heightCm'].includes(name))} /> : name === 'fragile' ? <Checkbox /> : choices ? <Select disabled={target?.kind === 'customer' && name === 'servicePackage'} options={choices.map(value => ({ value, label: enumLabel(value) }))} onChange={value => {
              if (name === 'servicePackage') {
                const plan = plans.find(row => row.code === value)
                if (plan) form.setFieldValue('capacityM3', Number(plan.capacityM3))
              }
            }} /> : <Input maxLength={name === 'description' ? undefined : name === 'address' ? 500 : ['phone','taxCode'].includes(name) ? 20 : name === 'unit' ? 30 : name === 'sku' ? 100 : name === 'legalRepresentative' ? 150 : name === 'billingEmail' ? 255 : 200} />}
          </Form.Item>
        })}
      </Form> : <Descriptions bordered column={1} size="small" items={Object.entries(record).filter(([key, value]) => labels[key] && value != null && typeof value !== 'object').map(([key, value]) => ({ key, label: labels[key], children: typeof value === 'boolean' ? (value ? 'Có' : 'Không') : ['servicePackage', 'category', 'status', 'role', 'paymentMethod'].includes(key) ? enumLabel(value) : String(value) }))} />)}
    </Spin>
  </Modal>
}
