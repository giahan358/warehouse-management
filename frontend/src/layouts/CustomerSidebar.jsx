import BrandLogo from '../components/common/BrandLogo';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { useLocation, useNavigate } from 'react-router-dom';
import {
  AppstoreOutlined,
  BankOutlined,
  BellOutlined,
  CreditCardOutlined,
  DownOutlined,
  MailOutlined,
  InboxOutlined,
  ShopOutlined,
  ShoppingCartOutlined,
  UserOutlined,
} from '@ant-design/icons';
import { Avatar, Badge, Dropdown, Menu, message, Progress, Spin, Typography } from 'antd';
import { customerApi, getApiErrorMessage } from '../api/customerPortalApi';
import notificationApi from '../api/notificationApi';
import InternalAccountModal from '../components/forms/InternalAccountModal';
import useApiData from '../utils/useApiData';
import { formatNumber } from '../utils/customerFormatters';

const navigation = [
  { key: '/customer/overview', icon: <AppstoreOutlined />, label: 'Tổng quan & Tồn kho' },
  { key: '/customer/inbound', icon: <InboxOutlined />, label: 'Đăng ký & Lịch nhập' },
  { key: '/customer/outbound', icon: <ShoppingCartOutlined />, label: 'Yêu cầu xuất kho' },
  { key: '/customer/products', icon: <ShopOutlined />, label: 'Danh mục sản phẩm' },
  { key: '/customer/invoices', icon: <CreditCardOutlined />, label: 'Hóa đơn dịch vụ kho' },
  { key: '/customer/emails', icon: <MailOutlined />, label: 'Thông báo email' },
  { key: '/customer/profile', icon: <BankOutlined />, label: 'Hồ sơ Doanh nghiệp' },
];

export default function CustomerSidebar({ user }) {
  const navigate = useNavigate();
  const location = useLocation();
  const { data: customer, loading, error } = useApiData(customerApi.profile.get);
  const selectedKey = useMemo(
    () => navigation.find((item) => location.pathname.startsWith(item.key))?.key || '/customer/overview',
    [location.pathname],
  );
  const capacityPercent = customer?.usedPercent;

  return (
    <aside className="customer-sidebar">
      <div className="customer-brand">
        <BrandLogo size={36} />
        <div><strong>LogiStorage</strong><span>Customer Portal</span></div>
      </div>
      <div className="customer-account">
        <span className="customer-account-label">KHÁCH HÀNG DOANH NGHIỆP</span>
        <Typography.Text strong ellipsis>{customer?.businessName || user?.businessName || user?.fullName}</Typography.Text>
        <span className="customer-code">{customer?.customerCode || user?.customerCode || '—'}</span>
      </div>
      <Menu
        className="customer-menu"
        mode="inline"
        selectedKeys={[selectedKey]}
        items={navigation}
        onClick={({ key }) => navigate(key)}
      />
      <div className="customer-sidebar-bottom">
        {loading ? <Spin size="small" /> : error ? (
          <Typography.Text type="danger" className="sidebar-error">Không tải được thông tin hạn mức</Typography.Text>
        ) : customer ? (
          <div className="capacity-widget">
            <div className="capacity-heading">
              <span>{customer.servicePackage || 'Gói dịch vụ'}</span>
              <strong>{capacityPercent == null ? '—' : `${capacityPercent}%`}</strong>
            </div>
            <div className="capacity-subtitle">Dung tích lưu kho</div>
            {capacityPercent == null
              ? <Typography.Text type="secondary">Chưa có tỷ lệ sử dụng.</Typography.Text>
              : <Progress percent={Number(capacityPercent)} showInfo={false} size="small" />}
            <div className="capacity-values">
              {formatNumber(customer.usedM3, 2)} / {formatNumber(customer.capacityM3, 2)} m³
            </div>
          </div>
        ) : null}
        <div className="customer-hotline"><UserOutlined /> Hồ sơ được bảo vệ theo tài khoản</div>
      </div>
    </aside>
  );
}

export function CustomerHeader({ user }) {
  const displayName = user?.fullName || user?.email || 'Tài khoản khách hàng';
  const navigate = useNavigate();
  const [accountMode, setAccountMode] = useState(null);
  const [recentEmails, setRecentEmails] = useState([]);
  const [emailCount, setEmailCount] = useState(0);
  const [notificationError, setNotificationError] = useState(false);

  const refreshNotifications = useCallback(() => Promise.all([
    notificationApi.getAll({ page: 0, size: 5 }),
    notificationApi.getUnreadCount(),
  ])
      .then(([result, count]) => {
        setRecentEmails(result.items || []);
        setEmailCount(count.unreadCount || 0);
        setNotificationError(false);
      })
      .catch(() => setNotificationError(true)), []);

  useEffect(() => {
    let active = true;
    const refresh = () => { if (active) refreshNotifications(); };
    refresh();
    const timer = window.setInterval(refresh, 30000);
    window.addEventListener('focus', refresh);
    return () => {
      active = false;
      window.clearInterval(timer);
      window.removeEventListener('focus', refresh);
    };
  }, [refreshNotifications]);

  const accountMenu = {
    items: [
      { key: 'password', label: 'Đổi mật khẩu' },
      { type: 'divider' },
      { key: 'logout', label: 'Đăng xuất', danger: true },
    ],
    onClick: async ({ key }) => {
      if (key === 'password') setAccountMode('password');
      if (key === 'logout') await logout();
    },
  };

  const notificationMenu = {
    items: [
      { key: 'history', label: 'Mở lịch sử thông báo' },
      { key: 'read-all', label: 'Đánh dấu tất cả đã đọc' },
      { type: 'divider' },
      ...(notificationError ? [{ key: 'retry', label: 'Không tải được thông báo · Thử lại' }] : recentEmails.length ? recentEmails.map((notice) => ({
        key: `notice-${notice.id}`,
        label: <div style={{ maxWidth: 300, whiteSpace: 'normal', lineHeight: 1.4 }}>
          <div>{notice.read_at ? '' : '● '}{notice.title}</div>
          {notice.body && <div style={{ color: '#788397', fontSize: 12 }}>{notice.body}</div>}
        </div>,
      })) : [{ key: 'empty', disabled: true, label: 'Chưa có thông báo' }]),
    ],
    onClick: async ({ key }) => {
      if (key === 'history') { navigate('/customer/emails'); return; }
      if (key === 'retry') { await refreshNotifications(); return; }
      if (key === 'read-all') { await notificationApi.markAllRead(); await refreshNotifications(); return; }
      const notice = recentEmails.find((item) => key === `notice-${item.id}`)
      if (!notice) return
      if (!notice.read_at) { await notificationApi.markRead(notice.id); await refreshNotifications(); }
      if (notice.reference_type === 'INVOICE') navigate('/customer/invoices')
      if (notice.reference_type === 'INBOUND_RECEIPT') navigate('/customer/inbound')
      if (notice.reference_type === 'OUTBOUND_ORDER') navigate('/customer/outbound')
    },
  };

  const logout = async () => {
    try {
      await customerApi.logout();
      window.location.assign('/customer/login');
    } catch (error) {
      message.error(getApiErrorMessage(error));
    }
  };

  return (
    <header className="customer-topbar">
      <InternalAccountModal mode={accountMode} onClose={() => setAccountMode(null)} />
      <div className="warehouse-label"><ShopOutlined /> Cổng thông tin khách hàng</div>
      <div className="topbar-spacer" />
      <Dropdown menu={notificationMenu} trigger={['click']} onOpenChange={(open) => { if (open) refreshNotifications(); }}>
        <button type="button" className="customer-notification-button" aria-label={`Thông báo, ${emailCount} chưa đọc`}>
          <Badge count={notificationError ? '!' : emailCount} showZero overflowCount={99} size="small"><BellOutlined /></Badge>
        </button>
      </Dropdown>
      <Dropdown menu={accountMenu} trigger={['click']}>
        <button type="button" className="customer-user customer-account-trigger">
          <Avatar className="customer-avatar" icon={<UserOutlined />} />
          <div><strong>{displayName}</strong><span>{user?.email}</span></div>
          <DownOutlined className="customer-account-chevron" />
        </button>
      </Dropdown>
    </header>
  );
}
