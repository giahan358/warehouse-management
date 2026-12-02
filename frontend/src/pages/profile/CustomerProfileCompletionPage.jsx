import { useState } from 'react'
import { Alert, Button, Card, Form, Input, Typography, message } from 'antd'
import { BankOutlined, SaveOutlined } from '@ant-design/icons'
import { useNavigate, useOutletContext } from 'react-router-dom'
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi'

export default function CustomerProfileCompletionPage() {
  const { user } = useOutletContext()
  const navigate = useNavigate()
  const [form] = Form.useForm()
  const [saving, setSaving] = useState(false)

  const onFinish = async (values) => {
    setSaving(true)
    try {
      await customerApi.profile.create({
        businessName: values.businessName.trim(),
        phone: values.phone.trim(),
        address: values.address.trim(),
        taxCode: values.taxCode.trim(),
        legalRepresentative: values.legalRepresentative?.trim() || undefined,
        billingEmail: values.billingEmail?.trim() || user?.email,
        bankName: values.bankName?.trim() || undefined,
        bankAccountNumber: values.bankAccountNumber?.trim() || undefined,
        bankAccountHolder: values.bankAccountHolder?.trim() || undefined,
      })
      message.success('Đã lưu hồ sơ doanh nghiệp. Bạn có thể bắt đầu sử dụng dịch vụ kho.')
      navigate('/customer/overview', { replace: true })
    } catch (error) {
      message.error(getApiErrorMessage(error))
    } finally {
      setSaving(false)
    }
  }

  return (
    <main style={{ minHeight: '100vh', display: 'grid', placeItems: 'center', padding: 24, background: '#f5f7fc' }}>
      <Card style={{ width: '100%', maxWidth: 720 }}>
        <Typography.Title level={3}><BankOutlined /> Hoàn tất hồ sơ doanh nghiệp</Typography.Title>
        <Alert showIcon type="info" style={{ marginBottom: 20 }}
          message="Vui lòng nhập thông tin hồ sơ trước khi sử dụng dịch vụ."
          description={`Tài khoản ${user?.email || ''} đã được xác thực. Hồ sơ mới bắt đầu với gói STANDARD và hạn mức 100 m³; Admin có thể điều chỉnh hợp đồng sau.`} />
        <Form form={form} layout="vertical" onFinish={onFinish} initialValues={{ billingEmail: user?.email, legalRepresentative: user?.fullName }}>
          <Form.Item name="businessName" label="Tên doanh nghiệp" rules={[{ required: true, message: 'Vui lòng nhập tên doanh nghiệp.' }, { max: 200 }]}>
            <Input maxLength={200} />
          </Form.Item>
          <Form.Item name="phone" label="Số điện thoại doanh nghiệp" rules={[{ required: true, message: 'Vui lòng nhập số điện thoại.' }, { max: 20 }]}>
            <Input maxLength={20} />
          </Form.Item>
          <Form.Item name="address" label="Địa chỉ doanh nghiệp" rules={[{ required: true, message: 'Vui lòng nhập địa chỉ.' }, { max: 500 }]}>
            <Input.TextArea rows={3} maxLength={500} />
          </Form.Item>
          <Form.Item name="taxCode" label="Mã số thuế" rules={[{ required: true, whitespace: true, message: 'Vui lòng nhập mã số thuế.' }, { max: 20 }]}><Input maxLength={20} /></Form.Item>
          <Form.Item name="legalRepresentative" label="Người đại diện pháp luật" rules={[{ max: 150 }]}><Input maxLength={150} /></Form.Item>
          <Form.Item name="billingEmail" label="Email nhận hóa đơn" rules={[{ type: 'email', message: 'Email không hợp lệ.' }, { max: 255 }]}><Input maxLength={255} /></Form.Item>
          <Typography.Title level={5} style={{ marginTop: 20 }}>Thông tin nhận tiền thu hộ COD (không bắt buộc)</Typography.Title>
          <Form.Item name="bankName" label="Ngân hàng" rules={[{ max: 100 }]}><Input maxLength={100} /></Form.Item>
          <Form.Item name="bankAccountNumber" label="Số tài khoản" rules={[{ max: 30 }]}><Input maxLength={30} /></Form.Item>
          <Form.Item name="bankAccountHolder" label="Chủ tài khoản" rules={[{ max: 150 }]}><Input maxLength={150} /></Form.Item>
          <Button type="primary" htmlType="submit" icon={<SaveOutlined />} loading={saving}>Lưu hồ sơ và tiếp tục</Button>
        </Form>
      </Card>
    </main>
  )
}
