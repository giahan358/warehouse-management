import { useEffect, useState } from 'react'
import { Button, Form, Input, InputNumber, Modal, Select, message } from 'antd'
import { CheckOutlined, ApartmentOutlined } from '@ant-design/icons'
import customerApi from '../../api/customerApi'
import PopupHeader, { modalStyles } from '../common/PopupHeader'
import { planOptions } from "../../constants/internalOptions"
import servicePlanApi from '../../api/servicePlanApi'

const required = (msg) => [{ required: true, message: msg }]

function customerCreateErrorMessage(error) {
  const apiError = error?.response?.data?.error
  const code = apiError?.code
  const knownMessages = {
    USER_NOT_FOUND: 'Không tìm thấy tài khoản Customer liên kết. Hãy kiểm tra tài khoản đã được đăng ký và email nhập vào có đúng email đăng nhập không.',
    CUSTOMER_PROFILE_EXISTS: 'Tài khoản này đã có hồ sơ doanh nghiệp.',
    INVALID_REQUEST: 'Thông tin gửi lên chưa hợp lệ. Hãy kiểm tra lại các trường trong biểu mẫu.',
    VALIDATION_ERROR: 'Dữ liệu chưa đúng định dạng. Hãy kiểm tra lại thông tin đã nhập.',
  }
  const details = Array.isArray(apiError?.details)
    ? apiError.details.map((item) => [item.field, item.message].filter(Boolean).join(': ')).filter(Boolean).join(' · ')
    : ''

  return details
    || knownMessages[code]
    || apiError?.message
    || error?.response?.data?.message
    || error?.message
    || 'Máy chủ không trả về lý do cụ thể. Vui lòng thử lại hoặc kiểm tra log Backend.'
}

// Modal "Thêm Khách Hàng Doanh Nghiệp Mới" — POST /customers
export default function CustomerCreateModal({ open, nextCode, onClose, onCreated }) {
  const [form] = Form.useForm()
  const [submitting, setSubmitting] = useState(false)
  const [plans, setPlans] = useState([])
  useEffect(() => {
    if (open) servicePlanApi.getAll().then(setPlans).catch(() => message.error('Không tải được dung tích mặc định của gói.'))
  }, [open])

  const handleSubmit = async () => {
    const v = await form.validateFields()
    setSubmitting(true)
    try {
      const row = await customerApi.create({
        taxCode: v.taxCode, name: v.name, representative: v.representative, phone: v.phone,
        email: v.email, plan: v.plan, capacity: v.capacity, address: v.address,
      })
      message.success(`Đã tạo hồ sơ khách hàng ${row.id}`)
      onCreated?.(row)
      onClose()
    } catch (e) {
      message.error(`Không thể tạo hồ sơ khách hàng: ${customerCreateErrorMessage(e)}`, 6)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <Modal open={open} onCancel={onClose} width={680} centered afterClose={() => form.resetFields()}
      styles={modalStyles}
      title={<PopupHeader icon={<ApartmentOutlined />} title="Thêm Khách Hàng Doanh Nghiệp Mới"
        subtitle="Khởi tạo hồ sơ khách hàng, hợp đồng dịch vụ và dung lượng lưu trữ tại Kho SGU." />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button onClick={onClose}>Hủy bỏ</Button>
          <Button type="primary" icon={<CheckOutlined />} loading={submitting} onClick={handleSubmit}>Lưu & Tạo Hồ Sơ Khách Hàng</Button>
        </div>
      }>
      <Form form={form} layout="vertical" initialValues={{ plan: 'STANDARD', capacity: 100 }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', columnGap: 16 }}>
          <Form.Item label="Mã Khách Hàng (Tự động sinh)">
            <Input readOnly value={nextCode} className="mono" style={{ color: '#0057c2', fontWeight: 600, background: '#eff4ff' }} />
          </Form.Item>
          <Form.Item name="taxCode" label="Mã Số Thuế (MST) Doanh Nghiệp" rules={[...required('Nhập MST'), { pattern: /^\d{10}(-?\d{3})?$/, message: 'MST gồm 10 hoặc 13 chữ số' }]}>
            <Input placeholder="VD: 0312345678" />
          </Form.Item>
          <Form.Item name="name" label="Tên Doanh Nghiệp" rules={required('Nhập tên doanh nghiệp')}>
            <Input placeholder="VD: Công ty TNHH SunTech Việt Nam" />
          </Form.Item>
          <Form.Item name="representative" label="Họ Tên Người Đại Diện Pháp Lý" rules={required('Nhập người đại diện')}>
            <Input placeholder="VD: Nguyễn Văn A" />
          </Form.Item>
          <Form.Item name="phone" label="Số Điện Thoại Trực Vận Hành" rules={[...required('Nhập số điện thoại'), { pattern: /^(0|\+84)[\d\s]{9,12}$/, message: 'Số điện thoại không hợp lệ' }]}>
            <Input placeholder="VD: 0908 123 456" />
          </Form.Item>
          <Form.Item name="email" label="Email tài khoản Customer / nhận hóa đơn" extra="Email này phải trùng tài khoản Customer đã đăng ký và chưa có hồ sơ doanh nghiệp." rules={[...required('Nhập email'), { type: 'email', message: 'Email không hợp lệ' }]}>
            <Input placeholder="ketoan@suntech.vn" />
          </Form.Item>
          <Form.Item name="plan" label="Gói Hợp Đồng Lưu Kho" rules={required('Chọn gói')}>
            <Select options={planOptions} onChange={code => {
              const plan = plans.find(row => row.code === code)
              if (plan) form.setFieldValue('capacity', Number(plan.capacityM3))
            }} />
          </Form.Item>
          <Form.Item name="capacity" label="Dung Lượng Thuê Cam Kết (m³)" extra="Dung tích được gán cố định theo gói dịch vụ.">
            <InputNumber min={1} precision={0} style={{ width: '100%' }} disabled />
          </Form.Item>
          <Form.Item name="address" label="Địa chỉ doanh nghiệp" rules={required('Nhập địa chỉ doanh nghiệp')} style={{ gridColumn: '1 / -1', marginBottom: 0 }}>
            <Input maxLength={500} placeholder="Địa chỉ đăng ký kinh doanh / xuất hóa đơn" />
          </Form.Item>
        </div>
      </Form>
    </Modal>
  )
}
