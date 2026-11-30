import axiosClient from './internalClient'
import { unwrapApi } from './apiResponse'

export const getVehicles = async (params = { activeOnly: true }) =>
  unwrapApi(await axiosClient.get('/vehicles', { params })) ?? []

export const createVehicle = async (payload) => unwrapApi(await axiosClient.post('/vehicles', payload))
export const updateVehicle = async (id, payload) => unwrapApi(await axiosClient.put(`/vehicles/${id}`, payload))
export const setVehicleStatus = async (id, status) =>
  unwrapApi(await axiosClient.patch(`/vehicles/${id}/status`, { status }))

export default { getVehicles, createVehicle, updateVehicle, setVehicleStatus }
