import axios from "axios";
import { clearAccessToken, getAccessToken, setAccessToken } from "./authToken";

const axiosClient = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api/v1",
  withCredentials: true,
  headers: {
    "Content-Type": "application/json",
  },
});

let refreshInFlight = null;

axiosClient.interceptors.request.use((config) => {
  const path = String(config.url ?? '').split('?')[0].replace(/\/+$/, '')
  const publicEndpoints = new Set([
    '/service-plans',
    '/auth/login',
    '/auth/register',
    '/auth/resend-verification',
    '/auth/setup-password',
    '/auth/dev-login',
    '/auth/refresh',
    '/payments/vnpay/return',
    '/payments/vnpay/ipn',
  ])
  if (publicEndpoints.has(path)) {
    delete config.headers.Authorization
    return config
  }
  const token = getAccessToken()
  if (token) config.headers.Authorization = `Bearer ${token}`
  return config
})

export const USE_MOCK = import.meta.env.VITE_USE_MOCK !== "false";
export const mockResolve = (value, delay = 150) =>
  new Promise((resolve) => setTimeout(() => resolve(value), delay));

axiosClient.interceptors.response.use(
  (response) => response,
  async (error) => {
    const original = error.config;
    const path = String(original?.url ?? '').split('?')[0].replace(/\/+$/, '');
    const excluded = ['/auth/login', '/auth/dev-login', '/auth/refresh', '/auth/register', '/auth/setup-password'];
    if (error.response?.status !== 401 || !original || original._refreshRetried || excluded.includes(path)) {
      return Promise.reject(error);
    }

    original._refreshRetried = true;
    try {
      if (!refreshInFlight) {
        refreshInFlight = axiosClient.post('/auth/refresh')
          .then((response) => {
            const payload = response?.data?.data ?? response?.data;
            if (!payload?.accessToken) throw new Error('Refresh response did not include an access token.');
            setAccessToken(payload.accessToken);
            return payload.accessToken;
          })
          .finally(() => { refreshInFlight = null; });
      }
      const accessToken = await refreshInFlight;
      original.headers = original.headers ?? {};
      original.headers.Authorization = `Bearer ${accessToken}`;
      return axiosClient(original);
    } catch (refreshError) {
      // A temporary server/network failure does not invalidate this browser's token.
      if ([401, 403].includes(refreshError.response?.status)) clearAccessToken();
      return Promise.reject(refreshError);
    }
  },
);

export default axiosClient;
