import axiosClient from './internalClient'
import { unwrapApi, unwrapPage } from './apiResponse'
export const getAll = async (params = {}) => unwrapPage(await axiosClient.get('/notifications/me', { params }))
export const getUnreadCount = async () => unwrapApi(await axiosClient.get('/notifications/me/unread-count'))
export const markRead = async (id) => unwrapApi(await axiosClient.patch(`/notifications/${id}/read`))
export const markAllRead = async () => unwrapApi(await axiosClient.patch('/notifications/me/read-all'))
export default { getAll, getUnreadCount, markRead, markAllRead }
