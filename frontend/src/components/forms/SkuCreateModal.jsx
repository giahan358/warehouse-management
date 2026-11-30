import { useEffect, useState } from 'react'
import { Button, Checkbox, Form, Input, InputNumber, Modal, Select, message, notification } from 'antd'
import {
  AppstoreAddOutlined, CheckCircleOutlined, ColumnHeightOutlined, ControlOutlined, LockOutlined,
  ReloadOutlined, ShopOutlined, ThunderboltOutlined,
} from '@ant-design/icons'
import inventoryApi from '../../api/inventoryApi'
import customerApi from '../../api/customerApi'
import metaApi from '../../api/metaApi'

import PopupHeader, { modalStyles } from '../common/PopupHeader'
import PopupSection from '../common/PopupSection'
import { skuCategoryOptions, uomOptions } from "../../constants/internalOptions"
import warehouseZoneApi from '../../api/warehouseZoneApi'

const required = (msg) => [{ required: true, message: msg }]
const genSku = () => `SKU-NW-${Math.floor(1000 + Math.random() * 9000)}`

// "12 x 8 x 16" (cm) -> m³
const toCbm = (text) => {
  const n = String(text ?? '').split(/[x×*]/i).map((p) => parseFloat(p.replace(',', '.')))
  if (n.length !== 3 || n.some((v) => !(v > 0))) return null
  return (n[0] * n[1] * n[2]) / 1e6
}

// Chọn Zone dạng thẻ (dùng như control của Form.Item)
function ZoneCards({ value, onChange, zones }) {
  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(170px, 1fr))', gap: 8 }}>
      {zones.map((z) => {
        const active = value === z.id
        return (
          <button key={z.id} type="button" onClick={() => onChange?.(z.id)}
            style={{
              textAlign: 'left', cursor: 'pointer', padding: '8px 12px', borderRadius: 8,
              border: `2px solid ${active ? '#0057c2' : '#c1c6d7'}`, background: active ? '#eff4ff' : '#fff',
            }}>
            <div style={{ fontWeight: 600, color: active ? '#0057c2' : '#0b1c30' }}>{z.zoneCode} · {z.name}</div>
            <div className="mono text-muted">{z.storageCondition || `${z.capacityM3} m³`}</div>
          </button>
        )
      })}
    </div>
  )
}

// Modal "Khai báo mặt hàng SKU mới (Product Master Data)" — UC06
export default function SkuCreateModal({ open, onClose, onCreated }) {
  const [form] = Form.useForm()
  const [submitting, setSubmitting] = useState(false)
  const [tenantOptions, setTenantOptions] = useState([])
  const [categoryOptions, setCategoryOptions] = useState([])
  const [unitOptions, setUnitOptions] = useState([])
  const [zones, setZones] = useState([])

  useEffect(() => {
    if (!open) return
    form.setFieldsValue({ sku: genSku() })
    
    Promise.all([customerApi.getAll({ page: 0, size: 100 }), metaApi.getOptions(), warehouseZoneApi.getZones({ activeOnly: true })])
      .then(([customers, options, zoneRows]) => {
        setTenantOptions(customers.map((customer) => ({ value: customer.id, label: `${customer.name} (${customer.code})` })))
        const categoryLabels = new Map(skuCategoryOptions.map((option) => [option.value, option.label]))
        setCategoryOptions((options?.categories ?? []).map((value) => ({ value, label: categoryLabels.get(value) ?? value })))
        const unitLabels = new Map(uomOptions.map((option) => [option.value, option.label]))
        setUnitOptions((options?.units ?? []).map((value) => ({ value, label: unitLabels.get(value) ?? value })))
        setZones(zoneRows)
      })
      .catch((error) => message.error(error?.response?.data?.message ?? error.message ?? 'Không tải được danh mục chủ hàng và sản phẩm'))
  }, [open, form])

  const dimensions = Form.useWatch('dimensions', form)
  const uom = Form.useWatch('uom', form)
  const trackExpiry = Form.useWatch('trackExpiry', form)
  const cbm = toCbm(dimensions)

  const handleSubmit = async () => {
    const v = await form.validateFields()
    setSubmitting(true)
    try {
      const row = await inventoryApi.createSku({
        ...v, cbm, tenantName: tenantOptions.find((customer) => customer.value === v.tenantId)?.label,
        categoryTag: categoryOptions.find((c) => c.value === v.category)?.value,
      })
      message.success(`Đã đăng ký SKU ${row.sku}`)
      onCreated?.(row)
      onClose()
    } catch (e) {
      const apiError = e?.response?.data?.error ?? e?.response?.data
      const details = Array.isArray(apiError?.details)
        ? apiError.details.map((detail) => [detail.field, detail.message].filter(Boolean).join(': ')).filter(Boolean).join(' · ')
        : ''
      const reason = details || apiError?.message || e?.message || 'Không có thông tin chi tiết từ máy chủ.'
      const translatedReason = reason === 'An unexpected error occurred'
        ? 'Máy chủ gặp lỗi nội bộ và không trả về nguyên nhân cụ thể. Hãy kiểm tra log Backend tại thời điểm đăng ký.'
        : reason === 'Request validation failed'
          ? 'Một hoặc nhiều giá trị không hợp lệ. Hãy kiểm tra lại các trường đã nhập.'
          : reason
      notification.error({ message: 'Không thể đăng ký SKU', description: translatedReason })
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal open={open} onCancel={onClose} width={860} centered afterClose={() => form.resetFields()}
      styles={{ ...modalStyles, body: { ...modalStyles.body, maxHeight: '68vh', overflowY: 'auto', background: '#f8f9ff' } }}
      title={<PopupHeader icon={<AppstoreAddOutlined />} title="Khai Báo Mặt Hàng SKU Mới (Product Master Data)" tag="Admin Master • UC06"
        subtitle="Thiết lập danh mục sản phẩm, quy cách đóng gói và điều kiện bảo quản cho đúng chủ hàng." />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div style={{ display: 'flex', gap: 8 }}>
            <Button onClick={onClose}>Hủy Bỏ</Button>
            <Button type="primary" icon={<CheckCircleOutlined />} loading={submitting} onClick={handleSubmit}>Lưu & Đăng Ký SKU</Button>
          </div>
        </div>
      }>
      <Form form={form} layout="vertical"
        initialValues={{ uom: 'Chai', trackExpiry: false, expiryWarningDays: 60, fragile: false, unitsPerPallet: 48 }}>
        <PopupSection icon={<ShopOutlined />} title="1. THÔNG TIN CƠ BẢN & CHỦ HÀNG">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: 16 }}>
            <Form.Item name="tenantId" label="Chủ Hàng / Doanh Nghiệp B2B" rules={required('Chọn chủ hàng')}>
              <Select placeholder="Chọn doanh nghiệp B2B" options={tenantOptions} />
            </Form.Item>
            <Form.Item name="category" label="Ngành Hàng / Phân Loại (Category)" rules={required('Chọn ngành hàng')}>
              <Select placeholder="Chọn ngành hàng" options={categoryOptions} />
            </Form.Item>
            <Form.Item label="Mã SKU Độc Bản (System / Custom)" required style={{ marginBottom: 0 }}>
              <div style={{ display: 'flex', gap: 8 }}>
                <Form.Item name="sku" noStyle rules={[...required('Nhập mã SKU'), { pattern: /^SKU-[A-Z0-9-]{3,}$/, message: 'Dạng SKU-XX-0000' }]}>
                  <Input className="mono" style={{ fontWeight: 600, color: '#0057c2' }} />
                </Form.Item>
                <Button icon={<ReloadOutlined />} onClick={() => form.setFieldsValue({ sku: genSku() })}>Tự sinh</Button>
              </div>
            </Form.Item>
          </div>
          <Form.Item name="name" label="Tên Sản Phẩm / Danh Pháp Hàng Hóa" rules={required('Nhập tên sản phẩm')} style={{ marginBottom: 0 }}>
            <Input placeholder="VD: Serum Phục Hồi Bio-Ceramide Chuyên Sâu 100ml" />
          </Form.Item>
        </PopupSection>

        <PopupSection icon={<ColumnHeightOutlined />} title="2. QUY CÁCH LƯU KHO & KÍCH THƯỚC (STORAGE SPECS)">
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr 1fr', columnGap: 16 }}>
            <Form.Item name="uom" label="Đơn vị tính cơ bản (UoM)" rules={required('Chọn ĐVT')}>
              <Select options={unitOptions} />
            </Form.Item>
            <Form.Item name="dimensions" label="Kích thước D x R x C (cm)"
              rules={[...required('Nhập kích thước'), { validator: (_, v) => (!v || toCbm(v) ? Promise.resolve() : Promise.reject(new Error('Dạng 12 x 8 x 16'))) }]}>
              <Input className="mono" placeholder="12 x 8 x 16" />
            </Form.Item>
            <Form.Item label="Thể tích kiện (m³ / CBM)">
              <Input readOnly className="mono" value={cbm ? `${cbm.toFixed(4)} m³` : '—'} style={{ background: '#e5eeff', color: '#006767', fontWeight: 700 }} />
            </Form.Item>
            <Form.Item name="weight" label="Trọng lượng tịnh (kg/kiện)" rules={[{ type: 'number', min: 0, message: '≥ 0' }]}>
              <InputNumber min={0} step={0.01} style={{ width: '100%' }} />
            </Form.Item>
          </div>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: 16 }}>
            <Form.Item name="unitsPerPallet" label="Số đơn vị / pallet" rules={[{ type: 'number', min: 1, message: 'Phải lớn hơn 0' }]}>
              <InputNumber min={1} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="palletTiers" label="Số tầng pallet" rules={[{ type: 'number', min: 1, message: 'Phải lớn hơn 0' }]}>
              <InputNumber min={1} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="masterCarton" label="Hình Thức Đóng Gói Ngoài (Master Carton)" style={{ marginBottom: 0 }}>
              <Input placeholder="Thùng carton 5 lớp dán keo niêm phong QR" />
            </Form.Item>
          </div>
        </PopupSection>

        <PopupSection icon={<ThunderboltOutlined />} title="3. ĐIỀU KIỆN BẢO QUẢN & PHÂN VÙNG LƯU TRỮ (ZONE ALLOCATION)">
          <Form.Item name="preferredZoneId" label="Zone lưu kho phù hợp">
            <ZoneCards zones={zones} />
          </Form.Item>
          <div style={{ background: '#eff4ff', borderRadius: 8, padding: 12 }}>
            <div style={{ fontWeight: 600, marginBottom: 6 }}>Kiểm soát hạn sử dụng (FEFO/FIFO Batch)</div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 24, flexWrap: 'wrap' }}>
              <Form.Item name="trackExpiry" valuePropName="checked" noStyle>
                <Checkbox>Bắt buộc nhập Ngày sản xuất / Hạn sử dụng khi Inbound</Checkbox>
              </Form.Item>
              <span>
                Cảnh báo Cận Date trước{' '}
                <Form.Item name="expiryWarningDays" noStyle>
                  <InputNumber min={1} max={365} precision={0} disabled={!trackExpiry} style={{ width: 80 }} />
                </Form.Item>{' '}ngày
              </span>
              <Form.Item name="fragile" valuePropName="checked" noStyle>
                <Checkbox>Hàng giá trị cao / Dễ vỡ</Checkbox>
              </Form.Item>
            </div>
          </div>
        </PopupSection>

        <PopupSection icon={<ControlOutlined />} title="4. ĐỊNH MỨC TỒN AN TOÀN (INVENTORY THRESHOLDS)" style={{ marginBottom: 0 }}>
          <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: 16 }}>
            <Form.Item name="minStock" label="Mức Tồn Tối Thiểu (Min / Safety Stock)" rules={required('Nhập mức tối thiểu')} extra={`${uom ?? 'ĐVT'} (Báo động thiếu)`} style={{ marginBottom: 0 }}>
              <InputNumber min={0} precision={0} style={{ width: '100%' }} />
            </Form.Item>
            <Form.Item name="maxStock" label="Mức Tồn Tối Đa (Max Capacity / Quá tải)" dependencies={['minStock']}
              rules={[
                ...required('Nhập mức tối đa'),
                ({ getFieldValue }) => ({
                  validator: (_, v) => (v == null || v > (getFieldValue('minStock') ?? 0) ? Promise.resolve() : Promise.reject(new Error('Phải lớn hơn mức tối thiểu'))),
                }),
              ]}
              extra={`${uom ?? 'ĐVT'} (Hạn mức lưu kho)`} style={{ marginBottom: 0 }}>
              <InputNumber min={0} precision={0} style={{ width: '100%' }} />
            </Form.Item>
          </div>
        </PopupSection>
      </Form>
    </Modal>
  )
}
