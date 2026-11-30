import { useState } from 'react'
import { Alert, Button, Divider, Form, Input, message } from 'antd'
import {
  GoogleOutlined, IdcardOutlined, LockOutlined, LoginOutlined, SafetyCertificateOutlined,
  StopOutlined, ClusterOutlined,
} from '@ant-design/icons'
import { Navigate, useNavigate } from 'react-router-dom'
import authApi from '../../api/internalAuthApi'


import axiosClient from '../../api/axiosClient'
import { clearAccessToken } from '../../api/authToken'
import { useAuth } from '../../contexts/AuthContext'
import { ROLES, ROLE_LABELS } from '../../constants/roles'

export default function LoginPage() {
  const { isAuthenticated, isLoading: authLoading, login } = useAuth()
  const navigate = useNavigate()
  const [form] = Form.useForm()
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState(null)
  const [resending, setResending] = useState(false)
  const [verificationEmail, setVerificationEmail] = useState('')

  // Đã đăng nhập thì vào thẳng trang chủ theo role
  if (authLoading) return <div style={{ display: 'grid', minHeight: '50vh', placeItems: 'center' }}>Đang kiểm tra phiên đăng nhập...</div>
  if (isAuthenticated) return <Navigate to="/" replace />

  const onFinish = async ({ email, password }) => {
    setLoading(true)
    setError(null)
    setVerificationEmail('')
    try {
      const user = await authApi.login(email.trim(), password)
      // Cổng này dành cho nhân sự nội bộ; khách hàng dùng cổng riêng
      if (user.role === ROLES.CUSTOMER) {
        clearAccessToken()
        setError('Đây là cổng đăng nhập nội bộ. Tài khoản khách hàng vui lòng dùng cổng dành cho khách hàng.')
        return
      }
      login(user)
      message.success(`Xin chào ${user.name}`)
      navigate('/', { replace: true })
    } catch (e) {
      setError(e?.response?.data?.error?.message ?? e?.response?.data?.message ?? e?.message ?? 'Không thể đăng nhập, vui lòng thử lại.')
      if ((e?.response?.data?.error?.code ?? e?.response?.data?.code) === 'EMAIL_NOT_VERIFIED') {
        setVerificationEmail(email.trim())
      }
    } finally {
      setLoading(false)
    }
  }

  const resendVerification = async () => {
    setResending(true)
    try {
      await authApi.resendVerification(verificationEmail)
      message.success('Nếu tài khoản chưa xác minh, hướng dẫn xác minh sẽ được gửi đến email.')
    } catch (e) {
      message.error(e?.response?.data?.error?.message ?? e?.response?.data?.message ?? e?.message ?? 'Không gửi lại được email xác minh.')
    } finally {
      setResending(false)
    }
  }

  return (
    <div style={{ width: '100%', maxWidth: 660 }}>
      <div style={{ background: '#fff', border: '1px solid #e5eeff', borderRadius: 12, padding: 32, boxShadow: '0 4px 16px rgba(11,28,48,.06)' }}>
        <div className="eyebrow" style={{ color: '#0057c2' }}><ClusterOutlined /> Hệ thống quản trị & vận hành kho trung ương</div>
        <h1 style={{ margin: '8px 0 4px', fontSize: 26, fontWeight: 600 }}>Cổng Đăng Nhập Nội Bộ</h1>
        <div className="text-muted" style={{ fontSize: 14, marginBottom: 16 }}>Xác thực danh tính số LogiStorage WMS Enterprise Cluster</div>

        <div style={{ background: '#eff4ff', borderRadius: 10, padding: 6, marginBottom: 16 }}>
          <div style={{ background: '#fff', borderRadius: 8, padding: '8px 0', textAlign: 'center', color: '#0057c2', fontWeight: 500, boxShadow: '0 1px 3px rgba(11,28,48,.08)' }}>
            <SafetyCertificateOutlined /> Quản trị viên / Nhân viên kho
          </div>
        </div>

        <Button block size="large" icon={<GoogleOutlined />} style={{ background: '#eff4ff', border: 'none' }}
        onClick={() => {
          
          window.location.assign(new URL('/oauth2/authorization/google', axiosClient.defaults.baseURL).href)
        }}>
          Đăng nhập nhanh qua Google
        </Button>
        <Divider plain style={{ fontSize: 12, color: '#414755' }}>Hoặc đăng nhập bằng Email nội bộ & Mật khẩu</Divider>

        {error && <Alert type="error" showIcon message={error}
          action={verificationEmail && <Button size="small" loading={resending} onClick={resendVerification}>Gửi lại email xác minh</Button>}
          style={{ marginBottom: 16 }} />}

        <Form form={form} layout="vertical" requiredMark onFinish={onFinish} onValuesChange={() => { setError(null); setVerificationEmail('') }}>
          <Form.Item
            name="email" label="Email tài khoản nhân sự"
            normalize={(value) => value?.trim()}
            rules={[{ required: true, message: 'Vui lòng nhập email' }, { type: 'email', message: 'Email không hợp lệ' }]}
          >
            <Input size="large" prefix={<IdcardOutlined />} placeholder="name@gmail.com" autoComplete="username" className="mono" />
          </Form.Item>

          <Form.Item
            name="password"
            label="Mật khẩu hệ thống"
            extra={<a onClick={() => message.info('Vui lòng liên hệ Admin IT Support để cấp lại mật khẩu')}>Quên mật khẩu? Liên hệ Admin IT Support</a>}
            rules={[{ required: true, message: 'Vui lòng nhập mật khẩu' }]}
          >
            <Input.Password size="large" prefix={<LockOutlined />} placeholder="••••••••" autoComplete="current-password" />
          </Form.Item>

          <Button type="primary" htmlType="submit" size="large" block loading={loading} icon={<LoginOutlined />}>
            Đăng nhập Hệ Thống Vận Hành
          </Button>
        </Form>

        <div style={{ display: 'flex', justifyContent: 'space-between', flexWrap: 'wrap', gap: 8, background: '#eff4ff', borderRadius: 8, padding: '10px 14px', marginTop: 24, fontSize: 12 }}>
          <span style={{ color: '#ba1a1a' }}><StopOutlined /> Khóa tự động sau {5} lần nhập sai</span>
        </div>

        {null}
      </div>
    </div>
  )
}
