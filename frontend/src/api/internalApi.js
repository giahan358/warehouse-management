import client from './axiosClient'
import { unwrapApi } from './apiResponse'

export const internalError = (error) => error?.response?.data?.error?.message ?? error?.response?.data?.message ?? error.message ?? 'Không thực hiện được yêu cầu.'
export const getRecord = async (path) => unwrapApi(await client.get(path))
export const saveRecord = async (path, payload) => unwrapApi(await client.put(path, payload))
export const changePassword = async (payload) => unwrapApi(await client.patch('/auth/change-password', payload))
export const setProductStatus = async (id, status) => unwrapApi(await client.patch(`/products/${id}/status`, { status }))
export const cancelOutbound = async (id, reason) => unwrapApi(await client.patch(`/outbound-orders/${id}/cancel`, { reason }))
export const sendOutbound = async (id) => unwrapApi(await client.post(`/email-notifications/outbound-orders/${id}/send`))
export const sendTestEmail = async (recipientEmail) => unwrapApi(await client.post('/email-notifications/test', { recipientEmail }))
