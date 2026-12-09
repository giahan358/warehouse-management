import { passwordCharacterRule } from '../../utils/passwordRules'
import { useState } from 'react'
import { Form, Input, Modal, message } from 'antd'
import { changePassword, internalError } from '../../api/internalApi'
export default function InternalAccountModal({ mode, onClose }) {
  const [form] = Form.useForm()
  const [busy, setBusy] = useState(false)
  const save = async () => {
    let values
    try { values = await form.validateFields() } catch { return }
    setBusy(true)
    try { await changePassword({currentPassword:values.currentPassword,newPassword:values.newPassword}); message.success('Đã đổi mật khẩu'); form.resetFields(); onClose() }
    catch(e) { message.error(internalError(e)) } finally { setBusy(false) }
  }
  return <Modal open={mode === 'password'} title="Đổi mật khẩu" onCancel={onClose} onOk={save} confirmLoading={busy} okText="Xác nhận" afterClose={() => form.resetFields()}>
    <Form form={form} layout="vertical">{<>
      <Form.Item name="currentPassword" label="Mật khẩu hiện tại" rules={[{required:true}]}><Input.Password autoComplete="current-password" /></Form.Item>
      <Form.Item name="newPassword" label="Mật khẩu mới" rules={[{required:true},{min:8,message:'Tối thiểu 8 ký tự'},{max:72,message:'Mật khẩu quá dài.'},passwordCharacterRule]}><Input.Password autoComplete="new-password" /></Form.Item>
      <Form.Item name="confirmPassword" label="Nhập lại mật khẩu mới" dependencies={['newPassword']} rules={[{required:true},({getFieldValue})=>({validator:(_,value)=>value===getFieldValue('newPassword')?Promise.resolve():Promise.reject(new Error('Mật khẩu xác nhận không khớp'))})]}><Input.Password autoComplete="new-password" /></Form.Item>
    </>}</Form>
  </Modal>
}
