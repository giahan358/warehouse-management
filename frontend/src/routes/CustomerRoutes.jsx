import { Button, Result, Spin } from 'antd';
import { useEffect, useState } from 'react';
import { Navigate, Outlet, Route, Routes, useOutletContext } from 'react-router-dom';
import { customerApi } from '../api/customerPortalApi';
import CustomerLayout from '../layouts/CustomerLayout';
import CustomerDashboard from '../pages/dashboard/CustomerDashboard';
import CustomerInboundPage from '../pages/inbound/CustomerInboundPage';
import CustomerInvoicesPage from '../pages/invoices/CustomerInvoicesPage';
import CustomerOutboundPage from '../pages/outbound/CustomerOutboundPage';
import CustomerProductsPage from '../pages/inventory/CustomerProductsPage';
import CustomerProfilePage from '../pages/profile/CustomerProfilePage';
import CustomerEmailHistoryPage from '../pages/emails/CustomerEmailHistoryPage';
import CustomerRegisterPage from '../pages/auth/CustomerRegisterPage';
import CustomerProfileCompletionPage from '../pages/profile/CustomerProfileCompletionPage';
import useApiData from '../utils/useApiData';
import rentalApi from '../api/rentalApi';
import { getAccessToken, isSignedOut } from '../api/authToken';

function CustomerRoleRoute() {
  const { data: user, loading, error, errorStatus, reload } = useApiData(customerApi.getIdentity);
  const [signedOut, setSignedOut] = useState(isSignedOut);

  useEffect(() => {
    const onLogout = () => setSignedOut(isSignedOut());
    window.addEventListener('warehouse:logout', onLogout);
    window.addEventListener('storage', onLogout);
    return () => {
      window.removeEventListener('warehouse:logout', onLogout);
      window.removeEventListener('storage', onLogout);
    };
  }, []);

  if (signedOut) return <Navigate to="/customer/login" replace />;

  if (loading) {
    return <div className="customer-auth-loading"><Spin size="large" /></div>;
  }

  // A URL contains no login credentials. Redirect this browser without logging out other sessions.
  if (errorStatus === 401 || (!error && !user) || (error && !getAccessToken())) {
    return <Navigate to="/" replace />;
  }

  if (error) {
    return (
      <Result
        status="403"
        title="Không thể xác thực tài khoản"
        subTitle={`${error} Vui lòng kiểm tra trạng thái xác thực rồi thử lại.`}
        extra={<Button type="primary" onClick={reload}>Thử lại</Button>}
      />
    );
  }

  if (!user || user.role !== 'CUSTOMER') {
    return (
      <Result
        status="403"
        title="Không có quyền truy cập"
        subTitle="Các trang này chỉ dành cho tài khoản có vai trò CUSTOMER."
      />
    );
  }

  return <Outlet context={{ user }} />;
}

function CustomerProfileGate() {
  const outletContext = useOutletContext();
  const { data: customer, loading, error, reload } = useApiData(customerApi.profile.get);
  if (loading) return <div className="customer-auth-loading"><Spin size="large" /></div>;
  if (error) return <Result status="error" title="Không tải được hồ sơ doanh nghiệp" subTitle={error} extra={<Button type="primary" onClick={reload}>Thử lại</Button>} />;
  if (!customer) return <Navigate to="/customer/setup-profile" replace />;
  return <Outlet context={outletContext} />;
}

function CustomerRentalGate() {
  const context = useOutletContext();
  const rental = useApiData(rentalApi.mine);
  if (rental.loading) return <Spin />;
  if (rental.error) return <Result status="error" title="Không tải được trạng thái hợp đồng" subTitle={rental.error} extra={<Button onClick={rental.reload}>Thử lại</Button>} />;
  if (rental.data?.billing_mode === 'PREPAID' && !rental.data.operational) return <Navigate to="/customer/invoices" replace />;
  return <Outlet context={context} />;
}

export default function CustomerRoutes() {
  return (
    <Routes>
      <Route path="register" element={<CustomerRegisterPage />} />
      <Route element={<CustomerRoleRoute />}>
        <Route path="setup-profile" element={<CustomerProfileCompletionPage />} />
        <Route element={<CustomerProfileGate />}>
          <Route element={<CustomerLayout />}>
            <Route index element={<Navigate to="overview" replace />} />
            <Route element={<CustomerRentalGate />}>
            <Route path="overview" element={<CustomerDashboard />} />
            <Route path="inbound" element={<CustomerInboundPage />} />
            <Route path="outbound" element={<CustomerOutboundPage />} />
            <Route path="products" element={<CustomerProductsPage />} />
            </Route>
            <Route path="invoices" element={<CustomerInvoicesPage />} />
            <Route path="emails" element={<CustomerEmailHistoryPage />} />
            <Route path="profile" element={<CustomerProfilePage />} />
          </Route>
        </Route>
      </Route>
      <Route path="*" element={<Navigate to="/customer/overview" replace />} />
    </Routes>
  );
}
