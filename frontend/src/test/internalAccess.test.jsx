import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import { useAuth } from '../contexts/AuthContext';
import internalAuthApi from '../api/internalAuthApi';
import LoginPage from '../pages/auth/LoginPage';
import RoleRoute from '../routes/RoleRoute';

vi.mock('../contexts/AuthContext', () => ({ useAuth: vi.fn() }));

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe('internal login and role access', () => {
  it('keeps customer accounts out of the internal login portal', async () => {
    const user = userEvent.setup();
    useAuth.mockReturnValue({ isAuthenticated: false, isLoading: false, login: vi.fn() });
    vi.spyOn(internalAuthApi, 'login').mockResolvedValue({ role: 'CUSTOMER', name: 'Customer' });

    render(<MemoryRouter initialEntries={['/login']}><LoginPage /></MemoryRouter>);

    await user.type(await screen.findByLabelText('Email tài khoản nhân sự'), 'customer@example.com');
    await user.type(screen.getByLabelText('Mật khẩu hệ thống'), 'password123');
    await user.click(screen.getByText('Đăng nhập Hệ Thống Vận Hành'));

    expect(await screen.findByText(/tài khoản khách hàng vui lòng dùng cổng dành cho khách hàng/i)).toBeInTheDocument();
    expect(internalAuthApi.login).toHaveBeenCalledWith('customer@example.com', 'password123');
  });

  it('redirects Staff away from the Admin customer-management route', async () => {
    useAuth.mockReturnValue({ user: { role: 'STAFF' } });

    render(
      <MemoryRouter initialEntries={['/customers']}>
        <Routes>
          <Route element={<RoleRoute allow={['ADMIN']} />}>
            <Route path="/customers" element={<h1>Quản lý Khách hàng Doanh nghiệp</h1>} />
          </Route>
          <Route path="/" element={<h1>Bàn làm việc Nhân viên kho</h1>} />
        </Routes>
      </MemoryRouter>,
    );

    expect(await screen.findByRole('heading', { name: 'Bàn làm việc Nhân viên kho' })).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: 'Quản lý Khách hàng Doanh nghiệp' })).not.toBeInTheDocument();
  });
});
