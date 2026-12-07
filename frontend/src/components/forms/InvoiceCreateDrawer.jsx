import { useEffect, useMemo, useState } from 'react'
import { Alert, Button, DatePicker, Drawer, Form, InputNumber, Select, message } from 'antd'
import { CheckCircleOutlined, FileAddOutlined } from '@ant-design/icons'
import dayjs from 'dayjs'
import customerApi from '../../api/customerApi'
import invoiceApi from '../../api/invoiceApi'
import PopupHeader, { drawerStyles } from '../common/PopupHeader'
import { formatCurrency } from '../../utils/formatCurrency'
import tariffApi from '../../api/tariffApi'
import servicePlanApi from '../../api/servicePlanApi'

const FEE_LINES = [
  { name: 'qtyStorage', priceName: 'priceStorage', serviceType: 'STORAGE', planFee: 'monthlyFee', label: 'Thuê kho theo gói:', itemName: 'Phí thuê kho tháng', unit: 'tháng', placeholder: '1 tháng' },
  { name: 'qtyInbound', priceName: 'priceInbound', serviceType: 'INBOUND', planFee: 'inboundFee', label: 'Xử lý nhập hàng:', itemName: 'Phí xử lý nhập hàng', unit: 'đơn vị', placeholder: 'Số lượng nhập' },
  { name: 'qtyPacking', priceName: 'pricePacking', serviceType: 'OUTBOUND', planFee: 'outboundFee', label: 'Xử lý xuất hàng:', itemName: 'Phí xử lý xuất hàng', unit: 'đơn vị', placeholder: 'Số lượng xuất' },
]

const VAT_RATE = 8
const EMPTY_VALUES = {}
const feeGridStyle = {
  display: 'grid',
  gridTemplateColumns: '150px 100px minmax(230px, 1fr) 140px 160px',
  gap: 12,
  minWidth: 860,
}

const initialValues = () => ({
  periodMonth: dayjs(),
})

// Drawer "Lập hóa đơn cước dịch vụ mới" — POST /invoices
export default function InvoiceCreateDrawer({ open, onClose, onCreated, defaultCustomerId }) {
  const [form] = Form.useForm()
  const [customers, setCustomers] = useState([])
  const [submitting, setSubmitting] = useState(false)
  const [tariffs, setTariffs] = useState([])
  const [plans, setPlans] = useState([])
  const [billingPlan, setBillingPlan] = useState(null)
  const [billingLoading, setBillingLoading] = useState(false)
  const periodMonth = Form.useWatch('periodMonth', form)
  const customerId = Form.useWatch('customerId', form)
  const selectedCustomer = customers.find(row => row.id === customerId)
  const selectedPlan = billingPlan ?? plans.find(row => row.code === (selectedCustomer?.servicePackage ?? selectedCustomer?.plan))
  const billingDate = periodMonth?.startOf('month').format('YYYY-MM-DD')
  useEffect(() => {
    if (!open || !customerId || !billingDate) return
    let active = true
    setBillingLoading(true)
    servicePlanApi.forBilling(customerId, billingDate).then(plan => { if (active) setBillingPlan(plan) })
      .catch(() => { if (active) { setBillingPlan(null); message.error('Không tải được gói áp dụng cho tháng tính phí.') } })
      .finally(() => { if (active) setBillingLoading(false) })
    return () => { active = false }
  }, [open, customerId, billingDate])
  useEffect(() => { if (open) servicePlanApi.getAll().then(setPlans).catch(() => message.error('Không tải được gói dịch vụ.')) }, [open])
  useEffect(() => {
    if (!open || !selectedPlan) return
    const defaults = {}
    for (const line of FEE_LINES) {
      const fee = selectedPlan[line.planFee]
      defaults[`${line.name}TariffId`] = fee?.tariffId
      defaults[line.priceName] = fee ? Number(fee.unitPrice) : undefined
      defaults[line.name] = line.serviceType === 'STORAGE' && fee ? 1 : 0
    }
    form.setFieldsValue(defaults)
  }, [open, customerId, selectedPlan, form])

  useEffect(() => { if (open) { customerApi.getAll({ page: 0, size: 100 }).then(setCustomers).catch(() => message.error('Không tải được danh sách khách hàng.')); tariffApi.getAll({ status: 'ACTIVE', page: 0, size: 100 }).then(setTariffs).catch(() => setTariffs([])) } }, [open])

  useEffect(() => {
    if (open && defaultCustomerId) form.setFieldsValue({ customerId: defaultCustomerId })
  }, [open, defaultCustomerId, form])

  const values = Form.useWatch([], form) ?? EMPTY_VALUES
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
    if (!v.periodMonth) {
      message.warning('Chọn tháng cần lập hóa đơn')
      return
    }
    const customer = customers.find((c) => c.id === v.customerId)
    setSubmitting(true)
    try {
      const row = await invoiceApi.create({
        customerId: v.customerId,
        customerName: customer?.name,
        tax: customer?.tax,
        fromDate: v.periodMonth.startOf('month').format('YYYY-MM-DD'),
        toDate: v.periodMonth.endOf('month').format('YYYY-MM-DD'),
        vatRate: VAT_RATE,
        items: FEE_LINES.map((l) => ({ name: l.itemName, unit: tariffs.find(row => row.id === v[`${l.name}TariffId`])?.unit ?? l.unit, quantity: v[l.name] || 0, unitPrice: v[l.priceName] ?? 0, tariffId: v[`${l.name}TariffId`] }))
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
          <Button type="primary" loading={submitting} disabled={billingLoading || !billingPlan} onClick={handleSubmit}>Phát hành Hóa đơn</Button>
        </div>
      }
    >
      <Form form={form} layout="vertical" initialValues={initialValues()} requiredMark>
        <Form.Item name="customerId" label="Khách Hàng Doanh Nghiệp (Chủ Hàng B2B)" rules={[{ required: true, message: 'Vui lòng chọn khách hàng' }]}>
          <Select placeholder="Chọn khách hàng B2B" showSearch optionFilterProp="label"
            options={customers.filter((c) => c.account !== 'LOCKED').map((c) => ({ value: c.id, label: `${c.name} (${c.id})` }))} />
        </Form.Item>
        {Number(selectedCustomer?.debt) > 0 && <Alert type="warning" showIcon style={{ marginBottom: 16 }}
          title={`Doanh nghiệp còn ${formatCurrency(selectedCustomer.debt)} chưa thanh toán`}
          description="Bao gồm các hóa đơn chưa thanh toán hoặc quá hạn. Bạn vẫn có thể lập hóa đơn kỳ mới; công nợ cũ được theo dõi riêng, không tự cộng lại vào hóa đơn này." />}
        {selectedCustomer && <Alert type="info" showIcon style={{ marginBottom: 16 }}
          title={`Gói kỳ cước ${selectedPlan?.code ?? selectedCustomer.plan} · ${selectedPlan?.capacityM3 ?? selectedCustomer.capacity} m³`}
          description={selectedPlan?.monthlyFee ? 'Đã gợi ý phí thuê một tháng và biểu phí nhập/xuất. Nhập số lượng sử dụng thực tế trước khi phát hành.' : 'Chưa có phí thuê tháng phù hợp. Cấu hình biểu phí hoặc nhập đơn giá đã thống nhất với khách hàng.'} />}

        <Form.Item name="periodMonth" label="Tháng tính phí" rules={[{ required: true, message: 'Chọn tháng tính phí' }]}>
          <DatePicker picker="month" format="MM/YYYY" style={{ width: '100%' }} />
        </Form.Item>

        <div style={{ background: '#eff4ff', borderRadius: 8, padding: 16, marginBottom: 16, overflowX: 'auto' }}>
          <div style={{ fontWeight: 600, marginBottom: 12 }}>Hạng Mục Biểu Phí Dịch Vụ Cấu Thành</div>
          <div style={{ ...feeGridStyle, marginBottom: 8, fontSize: 11, color: '#727786' }}>
            <span>HẠNG MỤC</span><span>SỐ LƯỢNG</span><span>BIỂU PHÍ</span><span>ĐƠN GIÁ (₫)</span><span style={{ textAlign: 'right' }}>THÀNH TIỀN</span>
          </div>
          {FEE_LINES.map((l) => (
            <div key={l.name} style={{ ...feeGridStyle, alignItems: 'center', marginBottom: 12 }}>
              <span style={{ fontWeight: 500 }}>{l.label}</span>
              <Form.Item name={l.name} noStyle>
                <InputNumber min={l.serviceType === 'STORAGE' ? 1 : 0} max={l.serviceType === 'STORAGE' ? 1 : undefined}
                  precision={0} placeholder={l.placeholder} style={{ width: '100%' }} disabled={l.serviceType === 'STORAGE'} />
              </Form.Item>
              <Form.Item name={`${l.name}TariffId`} noStyle>
                <Select allowClear placeholder="Chọn biểu phí" style={{ width: '100%', minWidth: 0 }} options={tariffs.filter(tariff => {
                  const pack = tariff.service_package ?? tariff.servicePackage
                  return (tariff.service_type ?? tariff.serviceType) === l.serviceType && (!pack || pack === selectedPlan?.code)
                    && (l.serviceType !== 'STORAGE' || ['tháng', 'month'].includes(tariff.unit?.toLowerCase()))
                }).map((tariff) => ({ value: tariff.id, label: `${tariff.code} · ${tariff.unit_price ?? tariff.unitPrice}/${tariff.unit}` }))}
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
