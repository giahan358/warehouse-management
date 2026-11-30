import axiosClient from './internalClient'
import { unwrapApi } from './apiResponse'

export const getAll = async () => unwrapApi(await axiosClient.get('/inbound-receipt-drafts')) ?? []
export const create = async (payload) => unwrapApi(await axiosClient.post('/inbound-receipt-drafts', payload))
export const update = async (id, payload) => unwrapApi(await axiosClient.put(`/inbound-receipt-drafts/${id}`, payload))
export const getDetail = async (id) => unwrapApi(await axiosClient.get(`/inbound-receipt-drafts/${id}`))
export const remove = async (id) => unwrapApi(await axiosClient.delete(`/inbound-receipt-drafts/${id}`))
export const submit = async (id) => unwrapApi(await axiosClient.post(`/inbound-receipt-drafts/${id}/submit`))
export default { getAll, create, update, getDetail, remove, submit }
