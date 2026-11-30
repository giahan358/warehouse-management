import axiosClient from './internalClient'
import { unwrapApi, unwrapPage } from './apiResponse'

export const getAll = async (params = {}) => unwrapPage(await axiosClient.get('/service-tariffs', { params })).items
export const create = async (payload) => unwrapApi(await axiosClient.post('/service-tariffs', payload))
export const update = async (id, payload) => unwrapApi(await axiosClient.put(`/service-tariffs/${id}`, payload))
export const setStatus = async (id, status) => unwrapApi(await axiosClient.patch(`/service-tariffs/${id}/status`, { status }))
export default { getAll, create, update, setStatus }
