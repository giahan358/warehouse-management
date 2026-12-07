import { BrowserRouter, Navigate, Route, Routes } from 'react-router-dom';
import { ConfigProvider } from 'antd';
import theme from './theme';
import viVN from 'antd/locale/vi_VN';
import CustomerRoutes from './routes/CustomerRoutes';
import AppRoutes from './routes/AppRoutes';
import { AuthProvider, useAuth } from './contexts/AuthContext';
import LandingPage from './pages/public/LandingPage';
import AuthLayout from './layouts/AuthLayout';
import LoginPage from './pages/auth/LoginPage';
import CustomerLoginPage from './pages/auth/CustomerLoginPage';
import SetPasswordPage from './pages/auth/SetPasswordPage';
import './assets/styles/customer.css';

function HomeEntry() {
  const { user } = useAuth();
  return user && user.role !== 'CUSTOMER' ? <AppRoutes /> : <LandingPage />;
}

function App() {
  return (
    <ConfigProvider
      locale={viVN}
      theme={{
        token: {
          colorPrimary: '#075bc2',
          colorLink: '#075bc2',
          borderRadius: 4,
          fontFamily: theme.token.fontFamily,
          fontSize: 13,
        },
      }}
    >
      <AuthProvider>
        <BrowserRouter>
          <Routes>
            <Route path="/" element={<HomeEntry />} />
            <Route element={<AuthLayout />}>
              <Route path="/login" element={<LoginPage />} />
              <Route path="/set-password" element={<SetPasswordPage />} />
              <Route path="/customer/login" element={<CustomerLoginPage />} />
            </Route>
            <Route path="/customer/*" element={<CustomerRoutes />} />
            <Route path="/*" element={<AppRoutes />} />
            <Route path="*" element={<Navigate to="/customer/login" replace />} />
          </Routes>
        </BrowserRouter>
      </AuthProvider>
    </ConfigProvider>
  );
}

export default App;
