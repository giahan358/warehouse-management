import { useState } from 'react'
import { Form, Input, Modal, message } from 'antd'
import { changePassword, internalError, sendTestEmail } from '../../api/internalApi'
export default function InternalAccountModal({ mode, onClose }) {
  const [form] = Form.useForm()
  const [busy, setBusy] = useState(false)
  const save = async () => {
    const values = await form.validateFields()
    setBusy(true)
    try { if (mode === 'password') await changePassword({currentPassword:values.currentPassword,newPassword:values.newPassword}); else await sendTestEmail(values.email); message.success(mode === 'password' ? 'Đã đổi mật khẩu' : 'Đã gửi yêu cầu email thử'); form.resetFields(); onClose() }
    catch(e) { message.error(internalError(e)) } finally { setBusy(false) }
  }
  return <Modal open={!!mode} title={mode === 'password' ? 'Đổi mật khẩu' : 'Gửi email thử'} onCancel={onClose} onOk={save} confirmLoading={busy} okText="Xác nhận" afterClose={() => form.resetFields()}>
    <Form form={form} layout="vertical">{mode === 'password' ? <>
      <Form.Item name="currentPassword" label="Mật khẩu hiện tại" rules={[{required:true}]}><Input.Password autoComplete="current-password" /></Form.Item>
      <Form.Item name="newPassword" label="Mật khẩu mới" rules={[{required:true},{min:8,max:72}]}><Input.Password autoComplete="new-password" /></Form.Item>
      <Form.Item name="confirmPassword" label="Nhập lại mật khẩu mới" dependencies={['newPassword']} rules={[{required:true},({getFieldValue})=>({validator:(_,value)=>value===getFieldValue('newPassword')?Promise.resolve():Promise.reject(new Error('Mật khẩu xác nhận không khớp'))})]}><Input.Password autoComplete="new-password" /></Form.Item>
    </> : <Form.Item name="email" label="Email nhận" rules={[{required:true},{type:'email'}]}><Input maxLength={255} /></Form.Item>}</Form>
  </Modal>
}
