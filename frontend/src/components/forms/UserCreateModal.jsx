import { passwordCharacterRule } from '../../utils/passwordRules'
import { useEffect, useRef, useState } from 'react'
import servicePlanApi from '../../api/servicePlanApi'
import { Button, Form, Input, InputNumber, Modal, Select, message } from 'antd'
import {
  BankOutlined, CheckCircleOutlined, IdcardOutlined,
  ShopOutlined, TeamOutlined, UserAddOutlined,
} from '@ant-design/icons'
import userApi from '../../api/userApi'
import PopupHeader, { modalStyles } from '../common/PopupHeader'
import { ROLES } from '../../constants/roles'
import metaApi from '../../api/metaApi'
import { enumLabel } from '../../utils/enumLabels'

const required = (msg) => [{ required: true, message: msg }]
const passwordRules = [...required('Nhập mật khẩu'), { min: 8, message: 'Tối thiểu 8 ký tự' }, { max: 72, message: 'Mật khẩu quá dài.' }, passwordCharacterRule]
const internalEmailRules = [...required('Nhập email'), { type: 'email', message: 'Email không hợp lệ' }]

const ROLE_CARDS = [
  { value: ROLES.CUSTOMER, icon: <ShopOutlined />, title: 'Khách hàng', desc: 'Doanh nghiệp gửi hàng B2B', color: '#0057c2' },
  { value: ROLES.STAFF, icon: <TeamOutlined />, title: 'Nhân viên kho', desc: 'Vận hành kho, soạn hàng', color: '#466082' },
]

function RoleCards({ value, onChange, disabled }) {
  return (
    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(2, minmax(0, 1fr))', gap: 8 }}>
      {ROLE_CARDS.map((r) => {
        const active = value === r.value
        return (
          <button key={r.value} type="button" disabled={disabled} onClick={() => onChange?.(r.value)}
            style={{
              textAlign: 'left', cursor: 'pointer', padding: 10, borderRadius: 8, position: 'relative',
              border: `2px solid ${active ? '#0057c2' : '#c1c6d7'}`, background: active ? '#eff4ff' : '#fff',
            }}>
            <div style={{ color: r.color, fontSize: 18 }}>{r.icon}</div>
            {active && <span style={{ position: 'absolute', top: 12, right: 12, width: 8, height: 8, borderRadius: '50%', background: '#0057c2' }} />}
            <div style={{ fontWeight: 600 }}>{r.title}</div>
            <div className="text-muted">{r.desc}</div>
          </button>
        )
      })}
    </div>
  )
}

const Band = ({ icon, title, badge }) => (
  <div style={{ background: '#eff4ff', borderRadius: 8, padding: '8px 12px', display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 12 }}>
    <b style={{ fontSize: 12 }}><span style={{ color: '#0057c2', marginRight: 6 }}>{icon}</span>{title}</b>
    <span className="chip">{badge}</span>
  </div>
)

const grid = (cols) => ({ display: 'grid', gridTemplateColumns: cols, columnGap: 12 })

// Modal "Tạo tài khoản mới & cấp quyền hệ thống"
export default function UserCreateModal({ open, onClose, onCreated }) {
  const [form] = Form.useForm()
  const [submitting, setSubmitting] = useState(false)
  const submittingRef = useRef(false)
  const [servicePackageOptions, setServicePackageOptions] = useState([])
  const [plans, setPlans] = useState([])
  useEffect(() => {
    if (open) servicePlanApi.getAll().then(setPlans).catch(() => setPlans([]))
  }, [open])
  const [loadingServicePackages, setLoadingServicePackages] = useState(false)
  const role = Form.useWatch('role', form) ?? ROLES.CUSTOMER

  useEffect(() => {
    if (!open) return
    Promise.resolve().then(() => { setLoadingServicePackages(true); return metaApi.getOptions() })
      .then((options) => setServicePackageOptions((options?.servicePackages ?? []).map((value) => ({ value, label: enumLabel(value) }))))
      .catch(() => setServicePackageOptions([]))
      .finally(() => setLoadingServicePackages(false))
  }, [open])

  const handleSubmit = async () => {
    if (submittingRef.current) return
    submittingRef.current = true
    let v
    try { v = await form.validateFields() } catch { submittingRef.current = false; return }
    setSubmitting(true)
    try {
      const payload = role === ROLES.CUSTOMER
        ? {
            role, email: v.email, password: v.password, fullName: v.contactName, phone: v.phone,
            businessName: v.companyName, taxCode: v.taxCode, legalRepresentative: v.contactName,
            servicePackage: v.servicePlan, address: v.address,
          }
        : { role, fullName: v.fullName, email: v.email, password: v.password, phone: v.phone }
      const row = await userApi.create(payload)
      message.success(role === ROLES.CUSTOMER
        ? row.accountAlreadyExisted
          ? `Đã tạo hồ sơ doanh nghiệp cho tài khoản Customer ${row.email}; mật khẩu hiện tại được giữ nguyên.`
          : `Đã tạo tài khoản Customer và hồ sơ doanh nghiệp cho ${row.email}`
        : `Đã tạo tài khoản nhân viên kho ${row.email}`)
      await onCreated?.(row)
      onClose()
    } catch (e) {
      message.error(e?.response?.data?.error?.message ?? e?.response?.data?.message ?? e.message ?? 'Không thể tạo tài khoản, vui lòng thử lại.')
    } finally {
      submittingRef.current = false
      setSubmitting(false)
    }
  }

  return (
    <Modal open={open} onCancel={() => { if (!submittingRef.current) onClose() }} closable={!submitting} maskClosable={!submitting} keyboard={!submitting} width={720} centered afterClose={() => form.resetFields()}
      styles={{ ...modalStyles, body: { ...modalStyles.body, maxHeight: '68vh', overflowY: 'auto' } }}
      title={<PopupHeader icon={<UserAddOutlined />} title="Tạo tài khoản mới" />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <span className="text-muted">{role === ROLES.CUSTOMER ? 'Tạo tài khoản và hồ sơ doanh nghiệp cùng lúc' : 'Tạo tài khoản nhân viên kho'}</span>
          <div style={{ display: 'flex', gap: 8 }}>
            <Button disabled={submitting} onClick={onClose}>Hủy bỏ</Button>
            <Button type="primary" icon={<CheckCircleOutlined />} loading={submitting} onClick={handleSubmit}>{role === ROLES.CUSTOMER ? 'Tạo tài khoản & hồ sơ' : 'Xác nhận tạo tài khoản'}</Button>
          </div>
        </div>
      }>
      <Form form={form} disabled={submitting} layout="vertical" initialValues={{ role: ROLES.CUSTOMER }}>
        <Form.Item name="role" label="Chọn vai trò người dùng" rules={required('Chọn vai trò')}>
          <RoleCards disabled={submitting} />
        </Form.Item>

        {role === ROLES.CUSTOMER ? (
          <>
          <Band icon={<IdcardOutlined />} title="Thông tin tài khoản Customer" />
            <Form.Item name="contactName" label="Người đại diện liên hệ" rules={required('Nhập họ tên')}>
              <Input placeholder="Họ và tên" />
            </Form.Item>
            <div style={grid('1fr 1fr')}>
              <Form.Item name="email" label="Email đăng nhập" rules={[...required('Nhập email'), { type: 'email', message: 'Email không hợp lệ' }]}>
                <Input placeholder="corp.lead@company.vn" />
              </Form.Item>
              <Form.Item name="password" label="Mật khẩu khởi tạo" rules={passwordRules}>
                <Input.Password placeholder="Tối thiểu 8 ký tự" />
              </Form.Item>
            </div>
            <div className="text-muted" style={{ marginBottom: 16 }}>Nếu email đã có tài khoản Customer đang hoạt động và chưa có hồ sơ doanh nghiệp, hệ thống liên kết hồ sơ và giữ nguyên mật khẩu hiện tại.</div>
            <Band icon={<BankOutlined />} title="Hồ sơ khách hàng doanh nghiệp" />
            <div style={grid('1fr 1fr')}>
              <Form.Item name="companyName" label="Tên doanh nghiệp / Đơn vị" rules={required('Nhập tên doanh nghiệp')}>
                <Input placeholder="Công ty Cổ phần / TNHH..." />
              </Form.Item>
              <Form.Item name="taxCode" label="Mã số thuế (MST)" rules={[...required('Nhập MST'), { pattern: /^\d{10}(-?\d{3})?$/, message: '10 hoặc 13 số' }]}>
                <Input placeholder="0312xxxxxx" />
              </Form.Item>
            </div>
            <div style={grid('1fr 1fr')}>
              <Form.Item name="phone" label="Số điện thoại Hotline" rules={[...required('Nhập số điện thoại'), { pattern: /^(0|\+84)[\d\s]{9,12}$/, message: 'Số điện thoại không hợp lệ' }]}>
                <Input placeholder="090x xxx xxx" />
              </Form.Item>
            </div>
            <div style={grid('1fr 1fr')}>
              <Form.Item name="servicePlan" label="Gói dịch vụ hợp đồng" rules={required('Chọn gói dịch vụ')}>
                <Select options={servicePackageOptions} loading={loadingServicePackages} onChange={code => {
                  const plan = plans.find(row => row.code === code)
                  if (plan) form.setFieldValue('capacityM3', Number(plan.capacityM3))
                }} />
              </Form.Item>
              <Form.Item label="Dung tích kho đăng ký (m³)" extra="Dung tích tự động theo gói dịch vụ, không nhập tùy ý.">
                <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                  <Form.Item name="capacityM3" noStyle><InputNumber disabled min={0} precision={2} style={{ width: '100%' }} placeholder="Tự điền theo gói dịch vụ" /></Form.Item>
                  <span className="chip" style={{ padding: '4px 10px' }}>m³</span>
                </div>
              </Form.Item>
            </div>
            <Form.Item name="address" label="Địa chỉ trụ sở / Xuất hóa đơn VAT" rules={required('Nhập địa chỉ')} style={{ marginBottom: 0 }}>
              <Input placeholder="Địa chỉ đăng ký kinh doanh kèm mã tỉnh/thành..." />
            </Form.Item>
          </>
        ) : (
          <>
            <Band icon={<IdcardOutlined />} title="Thông tin nhân sự nội bộ" badge="Nhân viên kho" />
            <div style={grid('1fr 1fr')}>
              <Form.Item name="fullName" label="Họ và tên nhân sự" rules={required('Nhập họ tên')}>
                <Input placeholder="Nguyễn Văn A" />
              </Form.Item>
              <Form.Item name="email" label="Email nhân sự" rules={internalEmailRules}>
                <Input placeholder="staff@example.com" />
              </Form.Item>
              <Form.Item name="password" label="Mật khẩu khởi tạo" rules={passwordRules}>
                <Input.Password placeholder="Tối thiểu 8 ký tự" />
              </Form.Item>
              <Form.Item name="confirm" label="Xác nhận mật khẩu" dependencies={['password']}
                rules={[...required('Nhập lại mật khẩu'), ({ getFieldValue }) => ({
                  validator: (_, v) => (!v || v === getFieldValue('password') ? Promise.resolve() : Promise.reject(new Error('Mật khẩu không khớp'))),
                })]}>
                <Input.Password placeholder="Nhập lại mật khẩu" />
              </Form.Item>
            </div>
          </>
        )}
      </Form>
    </Modal>
  )
}
