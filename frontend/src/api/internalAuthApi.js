import client from './axiosClient'
import { unwrapApi } from './apiResponse'
import { clearAccessToken, setAccessToken } from './authToken'
const normalize = (user) => ({ ...user, name: user.fullName ?? user.name, org: user.businessName ?? user.org, role: user.role === 'WAREHOUSE_STAFF' ? 'STAFF' : user.role })
export default {
  async login(email, password) {
    const result = unwrapApi(await client.post('/auth/login', { email: email.trim(), password }))
    if (!result?.accessToken || !result.user) throw new Error('Phản hồi đăng nhập không hợp lệ.')
    setAccessToken(result.accessToken)
    return normalize(result.user)
  },
  async me() { return normalize(unwrapApi(await client.get('/auth/me'))) },
  async setupPassword(token, password) {
    return unwrapApi(await client.post('/auth/setup-password', { token, password }))
  },
  async resendVerification(email) {
    return unwrapApi(await client.post('/auth/resend-verification', { email: email.trim() }))
  },
  async logout() {
    try { await client.post('/auth/logout') } finally { clearAccessToken() }
  },
}
