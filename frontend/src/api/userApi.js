import axiosClient from './internalClient'

import { unwrapApi, unwrapPage } from './apiResponse'

const normalizeUser = (user) => ({
  ...user,
  id: user.id,
  name: user.fullName ?? user.name ?? '—',
  provider: user.loginMethod === 'GOOGLE' ? 'Google' : user.loginMethod === 'EMAIL' ? 'Email' : user.provider,
  role: user.role === 'WAREHOUSE_STAFF' ? 'STAFF' : user.role,
  org: user.organization ?? user.org ?? '—',
  status: user.status,
})

export const getAll = async (params) => (await unwrapPage(await axiosClient.get('/users', { params }))).items.map(normalizeUser)

export const getSummary = async () => unwrapApi(await axiosClient.get('/users/summary'))
export const getPermissionMatrix = async () => unwrapApi(await axiosClient.get('/users/permission-matrix'))
export const getById = async (id) => normalizeUser(unwrapApi(await axiosClient.get(`/users/${id}`)))

export const create = async (payload) => {
  
  if (payload.role === 'STAFF') {
    const result = unwrapApi(await axiosClient.post('/users', {
      fullName: payload.fullName, email: payload.email, phone: payload.phone,
      role: 'WAREHOUSE_STAFF', password: payload.password,
    }))
    return normalizeUser(result)
  }

  if (payload.role === 'CUSTOMER') {
    const result = unwrapApi(await axiosClient.post('/users/customer-accounts', {
      fullName: payload.fullName, email: payload.email, password: payload.password,
      businessName: payload.businessName, taxCode: payload.taxCode,
      phone: payload.phone, address: payload.address, servicePackage: payload.servicePackage,
    }))
    return normalizeUser({
      ...result.account,
      accountAlreadyExisted: result.accountAlreadyExisted,
    })
  }

  throw new Error('Vai trò tài khoản không được BE hỗ trợ tạo.')
}

export const updateStatus = async (id, status, reason) => {
  
  return normalizeUser(unwrapApi(await axiosClient.patch(`/users/${id}/status`, { status, reason })))
}

// Backend has no role/scope mutation or delete endpoint; keep these calls explicit.
export const updatePermissions = () => Promise.reject(new Error('Backend hiện chưa có API cập nhật ma trận phân quyền.'))
export const remove = () => Promise.reject(new Error('Backend hiện chưa có API xóa tài khoản.'))

export default { getAll, getSummary, getPermissionMatrix, getById, create, updateStatus, updatePermissions, remove }
