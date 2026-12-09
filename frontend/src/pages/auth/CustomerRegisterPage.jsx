import { passwordCharacterRule } from '../../utils/passwordRules'
import { useEffect, useState } from 'react'
import { Alert, Button, Divider, Form, Input, Typography, message } from 'antd'
import { IdcardOutlined, LockOutlined, PhoneOutlined, ShopOutlined, UserOutlined } from '@ant-design/icons'
import { Link, Navigate, useSearchParams } from 'react-router-dom'
import authApi from '../../api/authApi'
import axiosClient from '../../api/axiosClient'
import { useAuth } from '../../contexts/AuthContext'
import GoogleGIcon from '../../components/common/GoogleGIcon'

export default function CustomerRegisterPage() {
  const { isAuthenticated, isLoading } = useAuth()
  const [params] = useSearchParams()
  const selectedPlan = params.get('plan')
  useEffect(() => {
    if (['STANDARD', 'PRO', 'ENTERPRISE'].includes(selectedPlan)) sessionStorage.setItem('selected_service_plan', selectedPlan)
  }, [selectedPlan])
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [submittedEmail, setSubmittedEmail] = useState('')
  const [verificationRequired, setVerificationRequired] = useState(true)
  const [error, setError] = useState('')

  if (isLoading) return <div style={{ display: 'grid', minHeight: '50vh', placeItems: 'center' }}>Đang kiểm tra phiên đăng nhập...</div>
  if (isAuthenticated) return <Navigate to="/customer/overview" replace />

  const onFinish = async (values) => {
    setLoading(true)
    setError('')
    try {
      const result = await authApi.register({
        fullName: values.fullName.trim(),
        email: values.email.trim(),
        phone: values.phone?.trim() || undefined,
        password: values.password,
      })
      setSubmittedEmail(values.email.trim())
      setVerificationRequired(!result.emailVerified)
      message.success(result.emailVerified ? 'Tạo tài khoản thành công. Bạn có thể đăng nhập.' : 'Đã tạo tài khoản. Vui lòng xác minh email để đăng nhập.')
    } catch (requestError) {
      setError(requestError?.response?.data?.error?.message ?? requestError?.response?.data?.message ?? requestError?.message ?? 'Không thể đăng ký tài khoản.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <main style={{ minHeight: '100vh', width: '100%', display: 'grid', placeItems: 'center', padding: 24, background: '#f8f9ff' }}>
      <div style={{ width: '100%', maxWidth: 660 }}>
       <div style={{ background: '#fff', border: '1px solid #e5eeff', borderRadius: 12, padding: 32, boxShadow: '0 4px 16px rgba(11,28,48,.06)' }}>
        <div className="eyebrow" style={{ color: '#0057c2' }}><ShopOutlined /> Cổng thông tin khách hàng LogiStorage</div>
        <h1 style={{ margin: '8px 0 4px', fontSize: 26, fontWeight: 600 }}>Đăng ký tài khoản Customer</h1>
        <div className="text-muted" style={{ fontSize: 14, marginBottom: 16 }}>Tạo tài khoản doanh nghiệp để đăng ký và theo dõi dịch vụ kho.</div>

        {submittedEmail ? (
          <Alert showIcon type="success"
            message={verificationRequired ? 'Kiểm tra hộp thư để xác minh tài khoản' : 'Tài khoản đã sẵn sàng'}
            description={verificationRequired
              ? <>Liên kết xác minh đã được gửi đến <b>{submittedEmail}</b>. Sau khi xác minh, bạn có thể <Link to="/customer/login">đăng nhập</Link> và hoàn tất hồ sơ doanh nghiệp.</>
              : <>Môi trường phát triển không yêu cầu xác minh email. Bạn có thể <Link to="/customer/login">đăng nhập</Link> bằng tài khoản vừa tạo và hoàn tất hồ sơ doanh nghiệp.</>} />
        ) : <>
          <Button block size="large" icon={<GoogleGIcon />} style={{ background: '#eff4ff', border: 'none' }}
            onClick={() => window.location.assign(new URL('/oauth2/authorization/google', axiosClient.defaults.baseURL).href)}>
            Đăng ký bằng Google
          </Button>
          <Divider plain style={{ fontSize: 12, color: '#414755' }}>Hoặc đăng ký bằng email</Divider>
          {error && <Alert type="error" showIcon message={error} style={{ marginBottom: 16 }} />}
          <Form form={form} layout="vertical" requiredMark onFinish={onFinish}>
            <Form.Item name="fullName" label="Họ và tên người đại diện" rules={[{ required: true, message: 'Vui lòng nhập họ tên.' }, { max: 150 }]}>
              <Input size="large" prefix={<UserOutlined />} maxLength={150} autoComplete="name" />
            </Form.Item>
            <Form.Item name="email" label="Email đăng nhập" rules={[{ required: true, message: 'Vui lòng nhập email.' }, { type: 'email', message: 'Email không hợp lệ.' }, { max: 255 }]}>
              <Input size="large" prefix={<IdcardOutlined />} maxLength={255} autoComplete="email" />
            </Form.Item>
            <Form.Item name="phone" label="Số điện thoại (không bắt buộc)" rules={[{ max: 20 }]}>
              <Input size="large" prefix={<PhoneOutlined />} maxLength={20} autoComplete="tel" />
            </Form.Item>
            <Form.Item name="password" label="Mật khẩu" rules={[{ required: true, message: 'Vui lòng tạo mật khẩu.' }, { min: 8, message: 'Tối thiểu 8 ký tự' }, { max: 72, message: 'Mật khẩu quá dài.' }, passwordCharacterRule]}>
              <Input.Password size="large" prefix={<LockOutlined />} autoComplete="new-password" />
            </Form.Item>
            <Form.Item name="confirmPassword" label="Nhập lại mật khẩu" dependencies={['password']}
              rules={[{ required: true, message: 'Vui lòng nhập lại mật khẩu.' }, ({ getFieldValue }) => ({ validator(_, value) { return !value || getFieldValue('password') === value ? Promise.resolve() : Promise.reject(new Error('Mật khẩu nhập lại chưa khớp.')) } })]}>
              <Input.Password size="large" prefix={<LockOutlined />} autoComplete="new-password" />
            </Form.Item>
            <Button type="primary" htmlType="submit" size="large" block loading={loading}>Tạo tài khoản</Button>
          </Form>
        </>}
        <Typography.Text style={{ display: 'block', marginTop: 18, textAlign: 'center' }}>
          Đã có tài khoản? <Link to="/customer/login">Đăng nhập</Link>
        </Typography.Text>
       </div>
      </div>
    </main>
  )
}
