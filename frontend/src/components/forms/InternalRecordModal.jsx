import { useEffect, useState } from 'react'
import { Alert, Descriptions, Form, Input, InputNumber, Modal, Select, Spin, message } from 'antd'
import { getRecord, internalError, saveRecord } from '../../api/internalApi'
import metaApi from '../../api/metaApi'

const customerFields = ['businessName', 'phone', 'address', 'taxCode', 'legalRepresentative', 'billingEmail', 'servicePackage', 'capacityM3', 'bankName', 'bankAccountNumber', 'bankAccountHolder']
const productFields = ['sku', 'barcode', 'name', 'category', 'description', 'unit', 'lengthCm', 'widthCm', 'heightCm']
const labels = { businessName: 'Tên doanh nghiệp', phone: 'Điện thoại', address: 'Địa chỉ', taxCode: 'Mã số thuế', legalRepresentative: 'Người đại diện', billingEmail: 'Email nhận hóa đơn', servicePackage: 'Gói dịch vụ', capacityM3: 'Sức chứa (m³)', bankName: 'Ngân hàng', bankAccountNumber: 'Số tài khoản', bankAccountHolder: 'Chủ tài khoản', sku: 'SKU', barcode: 'Barcode', name: 'Tên sản phẩm', category: 'Danh mục', description: 'Mô tả', unit: 'Đơn vị', lengthCm: 'Dài (cm)', widthCm: 'Rộng (cm)', heightCm: 'Cao (cm)', fullName: 'Họ tên', email: 'Email', role: 'Vai trò', status: 'Trạng thái', id: 'ID', amount: 'Số tiền', paymentMethod: 'Phương thức', invoiceId: 'ID hóa đơn', paidAt: 'Thanh toán lúc', createdAt: 'Ngày tạo', vnpTxnRef: 'Mã giao dịch', vnpTransactionNo: 'Mã VNPay', vnpBankCode: 'Ngân hàng', volumeM3: 'Thể tích (m³)', onHand: 'Tồn thực tế', allocated: 'Tạm giữ', available: 'Khả dụng' }
export default function InternalRecordModal({ target, onClose, onSaved }) {
  const [form] = Form.useForm()
  const [record, setRecord] = useState(null)
  const [options, setOptions] = useState({})
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState(false)
  useEffect(() => {
    if (!target) return
    let active = true
    setLoading(true); setError(''); setRecord(null); form.resetFields()
    Promise.all([getRecord(target.path), target.edit ? metaApi.getOptions() : Promise.resolve({})])
      .then(([row, meta]) => { if (active) { setRecord(row); setOptions(meta ?? {}); form.setFieldsValue(row) } })
      .catch(e => { if (active) setError(internalError(e)) })
      .finally(() => { if (active) setLoading(false) })
    return () => { active = false }
  }, [target, form])
  const save = async () => {
    const values = await form.validateFields()
    setSaving(true)
    try { await saveRecord(target.path, values); message.success('Đã lưu thay đổi'); onSaved?.(); onClose() }
    catch (e) { message.error(internalError(e)) }
    finally { setSaving(false) }
  }
  const fields = target?.kind === 'customer' ? customerFields : productFields
  const required = target?.kind === 'customer' ? ['businessName', 'phone', 'address', 'servicePackage', 'capacityM3'] : ['sku', 'name', 'unit', 'lengthCm', 'widthCm', 'heightCm']
  return <Modal open={!!target} title={target?.title} onCancel={onClose} onOk={target?.edit ? save : onClose} okText={target?.edit ? 'Lưu thay đổi' : 'Đóng'} confirmLoading={saving} okButtonProps={{ disabled: loading || !!error }} cancelButtonProps={{ style: target?.edit ? {} : { display: 'none' } }} width={680}>
    <Spin spinning={loading}>{error && <Alert type="error" showIcon title={error} />}
      {record && (target?.edit ? <Form form={form} layout="vertical">
        {fields.map(name => {
          const numeric = ['capacityM3', 'lengthCm', 'widthCm', 'heightCm'].includes(name)
          const choices = name === 'servicePackage' ? options.servicePackages : name === 'category' ? options.categories : null
          return <Form.Item key={name} name={name} label={labels[name]} rules={[{ required: required.includes(name), message: 'Vui lòng nhập ' + labels[name] }, ...(name === 'billingEmail' ? [{ type: 'email' }] : [])]}>
            {numeric ? <InputNumber min={name === 'capacityM3' ? 0 : 0.01} style={{ width: '100%' }} /> : choices ? <Select options={choices.map(value => ({ value, label: value }))} /> : <Input maxLength={name === 'description' ? undefined : name === 'address' ? 500 : ['phone','taxCode'].includes(name) ? 20 : ['unit','bankAccountNumber'].includes(name) ? 30 : name === 'barcode' ? 50 : name === 'sku' || name === 'bankName' ? 100 : ['legalRepresentative','bankAccountHolder'].includes(name) ? 150 : name === 'billingEmail' ? 255 : 200} />}
          </Form.Item>
        })}
      </Form> : <Descriptions bordered column={1} size="small" items={Object.entries(record).filter(([key, value]) => labels[key] && value != null && typeof value !== 'object').map(([key, value]) => ({ key, label: labels[key], children: String(value) }))} />)}
    </Spin>
  </Modal>
}
