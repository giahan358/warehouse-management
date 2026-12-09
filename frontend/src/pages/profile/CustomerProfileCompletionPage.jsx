import { useCallback, useState } from 'react'
import { Alert, Button, Card, Form, Input, Select, Typography, message } from 'antd'
import { BankOutlined, SaveOutlined } from '@ant-design/icons'
import { useNavigate, useOutletContext } from 'react-router-dom'
import { customerApi, getApiErrorMessage } from '../../api/customerPortalApi'
import servicePlanApi from '../../api/servicePlanApi'
import useApiData from '../../utils/useApiData'
import ServicePlanDetails from '../../components/common/ServicePlanDetails'

export default function CustomerProfileCompletionPage() {
  const { user } = useOutletContext()
  const navigate = useNavigate()
  const [form] = Form.useForm()
  const [saving, setSaving] = useState(false)
  const loadPlans = useCallback(() => servicePlanApi.getAll(), [])
  const plans = useApiData(loadPlans)
  const selectedCode = Form.useWatch('servicePackage', form) ?? 'STANDARD'
  const selectedPlan = plans.data?.find(plan => plan.code === selectedCode)

  const onFinish = async (values) => {
    setSaving(true)
    try {
      await customerApi.profile.create({
        businessName: values.businessName.trim(),
        servicePackage: values.servicePackage,
        phone: values.phone.trim(),
        address: values.address.trim(),
        taxCode: values.taxCode.trim(),
        legalRepresentative: values.legalRepresentative?.trim() || undefined,
        billingEmail: values.billingEmail?.trim() || user?.email,
      })
      message.success('Đã lưu hồ sơ. Vui lòng xác nhận hợp đồng và thanh toán kỳ đầu để kích hoạt dịch vụ.')
      navigate('/customer/invoices', { replace: true })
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
          description={`Tài khoản ${user?.email || ''} đã được xác thực. Chọn gói dịch vụ phù hợp để hoàn thiện hồ sơ; Quý khách có thể đổi gói trước khi hoàn tất hồ sơ. Dung tích được cố định theo gói dịch vụ..`} />
        <Form form={form} layout="vertical" onFinish={onFinish} initialValues={{ servicePackage: ['STANDARD', 'PRO', 'ENTERPRISE'].includes(sessionStorage.getItem('selected_service_plan')) ? sessionStorage.getItem('selected_service_plan') : 'STANDARD', billingEmail: user?.email, legalRepresentative: user?.fullName }}>
          <Form.Item name="servicePackage" label="Gói dịch vụ" rules={[{ required: true, message: 'Vui lòng chọn gói dịch vụ.' }]}>
            <Select loading={plans.loading} disabled={plans.loading || !!plans.error} placeholder="Chọn gói dịch vụ"
              options={(plans.data ?? []).map(plan => ({ value: plan.code, label: plan.code }))} />
          </Form.Item>
          {plans.error && <Alert type="error" showIcon title="Không tải được thông tin gói dịch vụ" action={<Button onClick={plans.reload}>Thử lại</Button>} style={{ marginBottom: 16 }} />}
          <ServicePlanDetails plan={selectedPlan} />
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
          <Button type="primary" htmlType="submit" icon={<SaveOutlined />} loading={saving} disabled={plans.loading || !!plans.error || !selectedPlan}>Lưu hồ sơ và tiếp tục</Button>
        </Form>
      </Card>
    </main>
  )
}
