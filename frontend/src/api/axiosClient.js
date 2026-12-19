import axios from "axios";
import { clearAccessToken, getAccessToken, setAccessToken, getSessionVersion, isSignedOut, markSignedOut } from "./authToken";

const axiosClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api/v1",
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

let refreshInFlight = null;
let logoutInFlight = null;

export function logoutSession() {
  if (logoutInFlight) return logoutInFlight;
  markSignedOut();
  logoutInFlight = (async () => {
    // Wait for any replacement cookie before clearing and revoking its session.
    try { await refreshInFlight; } catch { /* Logout still revokes the cookie. */ }
    try {
      return await axiosClient.post('/auth/logout');
    } finally {
      clearAccessToken();
      logoutInFlight = null;
    }
  })();
  return logoutInFlight;
}

axiosClient.interceptors.request.use(async (config) => {
  const path = String(config.url ?? '').split('?')[0].replace(/\/+$/, '')
  const publicEndpoints = new Set([
    '/service-plans',
    '/auth/login',
    '/auth/register',
    '/auth/resend-verification',
    '/auth/verify-email',
    '/auth/setup-password',
    '/auth/dev-login',
    '/auth/refresh',
    '/auth/logout',
    '/payments/vnpay/return',
    '/payments/vnpay/ipn',
  ])
  if (publicEndpoints.has(path)) {
    if (['/auth/login', '/auth/dev-login'].includes(path)) {
      if (logoutInFlight) await logoutInFlight
      config._sessionVersion = getSessionVersion()
    }
    if (path === '/auth/refresh' && isSignedOut()) throw new axios.CanceledError('Phiên đăng nhập đã kết thúc.')
    delete config.headers.Authorization
    return config
  }
  if (isSignedOut()) throw new axios.CanceledError('Bạn đã đăng xuất. Vui lòng đăng nhập lại.')
  config._sessionVersion = getSessionVersion()
  const token = getAccessToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

export const USE_MOCK = import.meta.env.VITE_USE_MOCK !== "false";
export const mockResolve = (value, delay = 150) =>
  new Promise((resolve) => setTimeout(() => resolve(value), delay));

axiosClient.interceptors.response.use(
  (response) => {
    if (response.config?._sessionVersion !== undefined && response.config._sessionVersion !== getSessionVersion()) {
      throw new axios.CanceledError('Phản hồi thuộc phiên đăng nhập đã kết thúc.');
    }
    return response;
  },
  async (error) => {
    const original = error.config;
    const path = String(original?.url ?? '').split('?')[0].replace(/\/+$/, '');
    const excluded = ['/auth/login', '/auth/dev-login', '/auth/refresh', '/auth/logout', '/auth/register', '/auth/setup-password'];
    if (isSignedOut() || error.response?.status !== 401 || !original || original._refreshRetried || excluded.includes(path)
        || (original._sessionVersion !== undefined && original._sessionVersion !== getSessionVersion())) {
      return Promise.reject(error);
    }

    original._refreshRetried = true;
    const version = getSessionVersion();
    try {
      if (!refreshInFlight) {
        refreshInFlight = axiosClient.post('/auth/refresh')
          .then((response) => {
            const payload = response?.data?.data ?? response?.data;
            if (!payload?.accessToken) throw new Error('Refresh response did not include an access token.');
            if (isSignedOut() || version !== getSessionVersion()) throw new axios.CanceledError('Phiên đăng nhập đã kết thúc.');
            setAccessToken(payload.accessToken);
            return payload.accessToken;
          })
          .finally(() => { refreshInFlight = null; });
      }
      const accessToken = await refreshInFlight;
      if (isSignedOut()) throw new axios.CanceledError('Phiên đăng nhập đã kết thúc.');
      original.headers = original.headers ?? {};
      original.headers.Authorization = `Bearer ${accessToken}`;
      return axiosClient(original);
    } catch (refreshError) {
      // A temporary server/network failure does not invalidate this browser's token.
      if (version === getSessionVersion() && [401, 403].includes(refreshError.response?.status)) clearAccessToken();
      return Promise.reject(refreshError);
    }
  },
);

export default axiosClient;
