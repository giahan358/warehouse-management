import { passwordCharacterRule } from '../../utils/passwordRules'
import { useState } from 'react'
import { Alert, Button, Form, Input, message } from 'antd'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { LockOutlined, SafetyCertificateOutlined } from '@ant-design/icons'
import internalAuthApi from '../../api/internalAuthApi'

export default function SetPasswordPage() {
  const [form] = Form.useForm()
  const [searchParams] = useSearchParams()
  const navigate = useNavigate()
  const [loading, setLoading] = useState(false)
  const [complete, setComplete] = useState(false)
  const token = searchParams.get('token') ?? ''

  const submit = async ({ password }) => {
    setLoading(true)
    try {
      await internalAuthApi.setupPassword(token, password)
      setComplete(true)
      message.success('Thiết lập mật khẩu thành công. Bạn có thể đăng nhập.')
    } catch (error) {
      message.error(error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không thiết lập được mật khẩu.')
    } finally {
      setLoading(false)
    }
  }

  return (
    <div style={{ width: '100%', maxWidth: 520 }}>
      <div style={{ background: '#fff', border: '1px solid #e5eeff', borderRadius: 12, padding: 32, boxShadow: '0 4px 16px rgba(11,28,48,.06)' }}>
        <div className="eyebrow" style={{ color: '#0057c2' }}><SafetyCertificateOutlined /> TÀI KHOẢN NỘI BỘ</div>
        <h1 style={{ margin: '8px 0 16px', fontSize: 24, fontWeight: 600 }}>Thiết lập mật khẩu</h1>
        {!token && <Alert type="warning" showIcon message="Liên kết thiếu mã thiết lập mật khẩu. Hãy mở liên kết trong email mời tài khoản." style={{ marginBottom: 16 }} />}
        {complete ? <>
          <Alert type="success" showIcon message="Mật khẩu đã được thiết lập." style={{ marginBottom: 16 }} />
          <Button type="primary" block onClick={() => navigate('/login')}>Đến trang đăng nhập nội bộ</Button>
        </> : <Form form={form} layout="vertical" onFinish={submit}>
          <Form.Item name="password" label="Mật khẩu mới" rules={[{ required: true, message: 'Nhập mật khẩu mới.' }, { min: 8, message: 'Tối thiểu 8 ký tự' }, { max: 72, message: 'Mật khẩu quá dài.' }, passwordCharacterRule]}>
            <Input.Password prefix={<LockOutlined />} autoComplete="new-password" />
          </Form.Item>
          <Form.Item name="confirmPassword" label="Nhập lại mật khẩu" dependencies={['password']} rules={[{ required: true, message: 'Nhập lại mật khẩu.' }, ({ getFieldValue }) => ({ validator(_, value) { return !value || getFieldValue('password') === value ? Promise.resolve() : Promise.reject(new Error('Hai mật khẩu không khớp.')) } })]}>
            <Input.Password prefix={<LockOutlined />} autoComplete="new-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={loading} disabled={!token}>Lưu mật khẩu</Button>
        </Form>}
        {!complete && <div style={{ marginTop: 16, textAlign: 'center' }}><Link to="/login">Quay lại đăng nhập</Link></div>}
      </div>
    </div>
  )
}
