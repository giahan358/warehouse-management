import { useEffect, useState } from 'react'
import { Avatar, Button, Checkbox, Modal, message } from 'antd'
import { SafetyCertificateOutlined } from '@ant-design/icons'
import userApi from '../../api/userApi'
import { permissionScopes } from '../../constants/internalOptions'
import { ROLE_LABELS } from '../../constants/roles'
import PopupHeader, { modalStyles } from '../common/PopupHeader'



const SCOPE_GROUP = {
  users: 'accountManagement', lock: 'accountManagement', internal: 'accountManagement', admin: 'accountManagement',
  contracts: 'customerManagement',
  inventory: 'productAndInventory',
  inbound: 'inboundOperations',
  outbound: 'outboundOperations',
  payment: 'invoicesAndPayments',
}

// Role permissions are fixed and enforced by backend; this modal only displays the static matrix.
export default function UserPermissionModal({ open, user, onClose, onSaved }) {
  const scopes = user ? permissionScopes[user.role] ?? [] : []
  const [checked, setChecked] = useState({})

  useEffect(() => {
    if (!open || !user) return
    
    userApi.getPermissionMatrix().then((matrix) => {
      const groups = new Map((matrix?.groups ?? []).map((group) => [group.name, group.roles]))
      const roleKey = user.role === 'STAFF' ? 'WAREHOUSE_STAFF' : user.role
      setChecked(Object.fromEntries(scopes.map((scope) => [
        scope.key,
        Boolean(groups.get(SCOPE_GROUP[scope.key])?.[roleKey]),
      ])))
    }).catch((error) => {
      setChecked({})
      message.error(error?.response?.data?.message ?? error.message ?? 'Không tải được ma trận quyền từ Backend')
    })
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, user])

  const initials = user?.name.split(' ').slice(-2).map((w) => w[0]).join('')

  return (
    <Modal open={open} onCancel={onClose} width={620} centered styles={modalStyles}
      title={<PopupHeader icon={<SafetyCertificateOutlined />} title="Quyền mặc định theo vai trò" />}
      footer={
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8 }}>
          <Button onClick={onClose}>Hủy bỏ</Button>
          <Button type="primary" disabled title="Quyền hiện được cố định theo vai trò">Quyền theo role cố định</Button>
        </div>
      }>
      {user && (
        <>
          <div style={{ display: 'flex', gap: 12, alignItems: 'center', background: '#eff4ff', borderRadius: 8, padding: 14, marginBottom: 16 }}>
            <Avatar size={44} style={{ background: '#dce9ff', color: '#0057c2', fontWeight: 600 }}>{initials}</Avatar>
            <div style={{ lineHeight: 1.4 }}>
              <b style={{ fontSize: 15 }}>{user.name}</b> <span className="chip">{ROLE_LABELS[user.role] ?? user.role}</span>
              <div className="text-muted">
                {user.role === 'CUSTOMER' ? 'Doanh nghiệp' : 'Đơn vị'}: {user.org} (Mã định danh: {user.id})
              </div>
            </div>
          </div>

          <div style={{ fontWeight: 600, marginBottom: 8 }}>Phạm vi truy cập hiện tại</div>
          <div className="text-muted" style={{ marginBottom: 12 }}>
            Tài liệu đề xuất phân quyền tùy chỉnh như một lựa chọn. Hiện hệ thống chỉ lưu vai trò Admin, Nhân viên kho và Customer; backend kiểm tra quyền theo vai trò nên ma trận này chỉ để xem.
          </div>
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            {scopes.map((s) => (
              <Checkbox disabled key={s.key} checked={!!checked[s.key]}
                onChange={(e) => setChecked((c) => ({ ...c, [s.key]: e.target.checked }))}>
                {s.label}
              </Checkbox>
            ))}
          </div>
        </>
      )}
    </Modal>
  )
}
