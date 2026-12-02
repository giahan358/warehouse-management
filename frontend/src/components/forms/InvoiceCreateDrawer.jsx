import { useEffect, useMemo, useState } from 'react'
import { Button, DatePicker, Drawer, Form, InputNumber, Select, message } from 'antd'
import { CheckCircleOutlined, FileAddOutlined } from '@ant-design/icons'
import dayjs from 'dayjs'
import customerApi from '../../api/customerApi'
import invoiceApi from '../../api/invoiceApi'
import PopupHeader, { drawerStyles } from '../common/PopupHeader'
import { formatCurrency } from '../../utils/formatCurrency'
import tariffApi from '../../api/tariffApi'

const FEE_LINES = [
  { name: 'qtyStorage', priceName: 'priceStorage', serviceType: 'STORAGE', label: 'Thuê kho (m³/ngày):', itemName: 'Thuê dung tích lưu kho sàn', unit: 'm³', placeholder: 'Số m³' },
  { name: 'qtyInbound', priceName: 'priceInbound', serviceType: 'INBOUND', label: 'Nâng hạ xe cont Inbound:', itemName: 'Phí xe nâng & Dỡ hàng Cont Inbound', unit: 'xe', placeholder: 'Số lượt xe' },
  { name: 'qtyPacking', priceName: 'pricePacking', serviceType: 'OUTBOUND', label: 'Đóng gói dán tem Outbound:', itemName: 'Phí hoàn tất đóng gói & In tem Outbound', unit: 'kiện', placeholder: 'Số kiện' },
]

const VAT_RATE = 8
const feeGridStyle = {
  display: 'grid',
  gridTemplateColumns: '150px 100px minmax(230px, 1fr) 140px 160px',
  gap: 12,
  minWidth: 860,
}

const initialValues = () => ({
  fromDate: dayjs().startOf('month'),
  toDate: dayjs().endOf('month'),
})

// Drawer "Lập hóa đơn cước dịch vụ mới" — POST /invoices
export default function InvoiceCreateDrawer({ open, onClose, onCreated, defaultCustomerId }) {
  const [form] = Form.useForm()
  const [customers, setCustomers] = useState([])
  const [submitting, setSubmitting] = useState(false)
  const [tariffs, setTariffs] = useState([])

  useEffect(() => { customerApi.getAll({ page: 0, size: 100 }).then(setCustomers); tariffApi.getAll({ status: 'ACTIVE', page: 0, size: 100 }).then(setTariffs).catch(() => setTariffs([])) }, [])

  useEffect(() => {
    if (open && defaultCustomerId) form.setFieldsValue({ customerId: defaultCustomerId })
  }, [open, defaultCustomerId, form])

  const values = Form.useWatch([], form) ?? {}
  const fromDate = Form.useWatch('fromDate', form)
  const { subtotal, vat, total } = useMemo(() => {
    const sub = FEE_LINES.reduce((s, l) => s + (values[l.name] || 0) * (values[l.priceName] || 0), 0)
    const v = Math.round(sub * VAT_RATE / 100)
    return { subtotal: sub, vat: v, total: sub + v }
  }, [values])

  const handleSubmit = async () => {
    const v = await form.validateFields()
    if (FEE_LINES.some((line) => (v[line.name] ?? 0) > 0 && v[line.priceName] == null)) {
      message.warning('Nhập đơn giá cho từng hạng mục có số lượng')
      return
    }
    if (total <= 0) {
      message.warning('Vui lòng nhập ít nhất một hạng mục phí lớn hơn 0')
      return
    }
    const customer = customers.find((c) => c.id === v.customerId)
    setSubmitting(true)
    try {
      const row = await invoiceApi.create({
        customerId: v.customerId,
        customerName: customer?.name,
        tax: customer?.tax,
        fromDate: v.fromDate.format('YYYY-MM-DD'),
        toDate: v.toDate.format('YYYY-MM-DD'),
        vatRate: VAT_RATE,
        items: FEE_LINES.map((l) => ({ name: l.itemName, unit: l.unit, quantity: v[l.name] || 0, unitPrice: v[l.priceName] ?? 0, tariffId: v[`${l.name}TariffId`] }))
          .filter((i) => i.quantity > 0),
      })
      message.success(`Đã phát hành hóa đơn ${row.id}`)
      onCreated?.(row)
      onClose()
    } catch (e) {
      message.error(e?.response?.data?.message ?? 'Không thể phát hành hóa đơn, vui lòng thử lại.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Drawer
      open={open}
      onClose={onClose}
      width="min(1040px, 100vw)"
      afterOpenChange={(o) => { if (!o) form.resetFields() }}
      styles={drawerStyles}
      title={<PopupHeader icon={<FileAddOutlined />} title="Lập Hóa Đơn Cước Dịch Vụ Mới"
         />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button onClick={onClose}>Hủy bỏ</Button>
          <Button type="primary" loading={submitting} onClick={handleSubmit}>Phát hành Hóa đơn</Button>
        </div>
      }
    >
      <Form form={form} layout="vertical" initialValues={initialValues()} requiredMark>
        <Form.Item name="customerId" label="Khách Hàng Doanh Nghiệp (Chủ Hàng B2B)" rules={[{ required: true, message: 'Vui lòng chọn khách hàng' }]}>
          <Select placeholder="Chọn khách hàng B2B" showSearch optionFilterProp="label"
            options={customers.filter((c) => c.account !== 'LOCKED').map((c) => ({ value: c.id, label: `${c.name} (${c.id})` }))} />
        </Form.Item>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 12 }}>
          <Form.Item name="fromDate" label="Từ ngày tính phí" rules={[{ required: true, message: 'Chọn ngày bắt đầu' }]}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} />
          </Form.Item>
          <Form.Item name="toDate" label="Đến ngày chốt biểu phí" dependencies={['fromDate']}
            rules={[
              { required: true, message: 'Chọn ngày chốt' },
              ({ getFieldValue }) => ({
                validator: (_, d) => (!d || !getFieldValue('fromDate') || !d.isBefore(getFieldValue('fromDate'), 'day')
                  ? Promise.resolve() : Promise.reject(new Error('Phải sau ngày bắt đầu'))),
              }),
            ]}>
            <DatePicker format="DD/MM/YYYY" style={{ width: '100%' }} disabledDate={(d) => !!fromDate && d.isBefore(fromDate, 'day')} />
          </Form.Item>
        </div>

        <div style={{ background: '#eff4ff', borderRadius: 8, padding: 16, marginBottom: 16, overflowX: 'auto' }}>
          <div style={{ fontWeight: 600, marginBottom: 12 }}>Hạng Mục Biểu Phí Dịch Vụ Cấu Thành</div>
          <div style={{ ...feeGridStyle, marginBottom: 8, fontSize: 11, color: '#727786' }}>
            <span>HẠNG MỤC</span><span>SỐ LƯỢNG</span><span>BIỂU PHÍ</span><span>ĐƠN GIÁ (₫)</span><span style={{ textAlign: 'right' }}>THÀNH TIỀN</span>
          </div>
          {FEE_LINES.map((l) => (
            <div key={l.name} style={{ ...feeGridStyle, alignItems: 'center', marginBottom: 12 }}>
              <span style={{ fontWeight: 500 }}>{l.label}</span>
              <Form.Item name={l.name} noStyle>
                <InputNumber min={0} precision={0} placeholder={l.placeholder} style={{ width: '100%' }} />
              </Form.Item>
              <Form.Item name={`${l.name}TariffId`} noStyle>
                <Select allowClear placeholder="Chọn biểu phí" style={{ width: '100%', minWidth: 0 }} options={tariffs.filter((tariff) => (tariff.service_type ?? tariff.serviceType) === l.serviceType).map((tariff) => ({ value: tariff.id, label: `${tariff.code} · ${tariff.unit_price ?? tariff.unitPrice}` }))}
                  onChange={(id) => { const tariff = tariffs.find((row) => row.id === id); if (tariff) form.setFieldValue(l.priceName, Number(tariff.unit_price ?? tariff.unitPrice)) }} />
              </Form.Item>
              <Form.Item name={l.priceName} noStyle>
                <InputNumber min={0} precision={0} placeholder="Đơn giá" disabled={Boolean(values[`${l.name}TariffId`])} style={{ width: '100%' }} />
              </Form.Item>
              <div className="mono" style={{ background: '#e5eeff', borderRadius: 6, padding: '4px 10px', textAlign: 'right', fontWeight: 600, whiteSpace: 'nowrap' }}>
                {formatCurrency((values[l.name] || 0) * (values[l.priceName] || 0))}
              </div>
            </div>
          ))}
        </div>

        <div style={{ background: '#dce9ff', borderRadius: 8, padding: 16, textAlign: 'right' }}>
          <div>Tạm tính cước dịch vụ: <b className="mono">{formatCurrency(subtotal)}</b></div>
          <div>Thuế suất GTGT ({VAT_RATE}%): <b className="mono">{formatCurrency(vat)}</b></div>
          <div style={{ color: '#0057c2', fontWeight: 700, marginTop: 4 }}>
            <CheckCircleOutlined /> Tổng thanh toán: <span className="mono">{formatCurrency(total)}</span>
          </div>
        </div>
      </Form>
    </Drawer>
  )
}
