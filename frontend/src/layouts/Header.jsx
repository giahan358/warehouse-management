import InternalAccountModal from '../components/forms/InternalAccountModal'
import { useCallback, useEffect, useMemo, useState } from 'react'
import { Layout, Badge, Avatar, Dropdown, message } from 'antd'
import { BellOutlined, BankOutlined, DownOutlined } from '@ant-design/icons'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../contexts/AuthContext'
import { ROLES } from '../constants/roles'
import notificationApi from '../api/notificationApi'


export default function Header() {
  const { user, logout } = useAuth()
  const navigate = useNavigate()
  const [accountMode, setAccountMode] = useState(null)
  const [notifications, setNotifications] = useState([])
  const [unreadCount, setUnreadCount] = useState(0)
  const [notificationError, setNotificationError] = useState(false)

  const refreshNotifications = useCallback(() => Promise.all([
    notificationApi.getAll({ page: 0, size: 5 }),
    notificationApi.getUnreadCount(),
  ])
    .then(([recent, count]) => {
      setNotifications(recent.items ?? [])
      setUnreadCount(count.unreadCount ?? 0)
      setNotificationError(false)
    })
    .catch(() => setNotificationError(true)), [])

  useEffect(() => {
    let active = true
    const refresh = () => { if (active) refreshNotifications() }
    refresh()
    const timer = window.setInterval(refresh, 30000)
    window.addEventListener('focus', refresh)
    return () => { active = false; window.clearInterval(timer); window.removeEventListener('focus', refresh) }
  }, [refreshNotifications, user.role])

  const menu = {
    items: [
      { key: 'password', label: 'Đổi mật khẩu' },
      { key: 'logout', label: 'Đăng xuất', danger: true },
    ],
    onClick: async ({ key }) => {
      if (key === 'password') setAccountMode('password')
      if (key === 'logout') {
        try {
          await logout()
          navigate('/login', { replace: true })
        } catch {
          message.error('Đã thoát phiên trên trình duyệt nhưng chưa thu hồi được phiên trên máy chủ. Vui lòng thử đăng xuất lại khi kết nối ổn định.')
        }
      }
    },
  }

  const emailMenu = useMemo(() => ({
    items: [
      { key: 'history', label: 'Mở lịch sử thông báo' },
      { key: 'read-all', label: 'Đánh dấu tất cả đã đọc' },
      { type: 'divider' },
      ...(notificationError ? [{ key: 'retry', label: 'Không tải được thông báo · Thử lại' }] : notifications.length ? notifications.map((notice) => ({
        key: `notice-${notice.id}`,
        label: <div style={{ maxWidth: 300, whiteSpace: 'normal', lineHeight: 1.4 }}>
          <div>{notice.read_at ? '' : '● '}{notice.title}</div>
          {notice.body && <div style={{ color: '#788397', fontSize: 12 }}>{notice.body}</div>}
        </div>,
      })) : [{ key: 'empty', disabled: true, label: 'Chưa có thông báo' }]),
    ],
    onClick: async ({ key }) => {
      if (key === 'history') { navigate('/emails'); return }
      if (key === 'retry') { await refreshNotifications(); return }
      if (key === 'read-all') { await notificationApi.markAllRead(); await refreshNotifications(); return }
      const notice = notifications.find((item) => key === `notice-${item.id}`)
      if (!notice) return
      if (!notice.read_at) { await notificationApi.markRead(notice.id); await refreshNotifications() }
      if (notice.reference_type === 'INVOICE') navigate(user.role === ROLES.CUSTOMER ? '/customer/invoices' : `/invoices`)
      else if (notice.reference_type === 'INBOUND_RECEIPT') navigate(user.role === ROLES.CUSTOMER ? '/customer/inbound' : user.role === ROLES.STAFF ? '/staff/inbound' : '/inbound')
      else if (notice.reference_type === 'OUTBOUND_ORDER') navigate(user.role === ROLES.CUSTOMER ? '/customer/outbound' : user.role === ROLES.STAFF ? '/staff/outbound' : '/outbound')
    },
  }), [notifications, notificationError, navigate, user.role, refreshNotifications])

  return (
    <Layout.Header
      style={{
        height: 56, lineHeight: '56px', padding: '0 24px', display: 'flex', alignItems: 'center',
        gap: 16, background: '#f3f4f6', color: '#263238', borderBottom: '1px solid #dedfe3', position: 'sticky', top: 0, zIndex: 10,
      }}
    >
      <InternalAccountModal mode={accountMode} onClose={() => setAccountMode(null)} />
      <div style={{ flex: 1 }} />
      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, background: '#e9eaed', borderRadius: 6, padding: '0 12px', height: 36, fontSize: 13 }}>
        Kho SGU <BankOutlined style={{ color: '#7b8492' }} />
      </span>
      <Dropdown menu={emailMenu} trigger={['click']} onOpenChange={(open) => { if (open) refreshNotifications() }}>
        <span style={{ cursor: 'pointer' }} title={notificationError ? 'Không tải được số thông báo chưa đọc' : `Thông báo chưa đọc: ${unreadCount}`}>
          <Badge count={notificationError ? '!' : unreadCount} showZero offset={[-2, 4]}><BellOutlined style={{ fontSize: 18 }} /></Badge>
        </span>
      </Dropdown>
      <Dropdown menu={menu} trigger={['click']}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8, cursor: 'pointer', lineHeight: 1.3 }}>
          <Avatar style={{ background: '#0057c2' }}>{user.name[0]}</Avatar>
          <div>
            <div style={{ fontSize: 12, fontWeight: 600 }}>{user.name}</div>
            <div className="text-muted" style={{ fontSize: 11 }}>{user.org}</div>
          </div>
          <DownOutlined style={{ fontSize: 10 }} />
        </div>
      </Dropdown>
    </Layout.Header>
  )
}
