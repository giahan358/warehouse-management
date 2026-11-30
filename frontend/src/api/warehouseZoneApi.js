import client from './internalClient'
import { unwrapApi } from './apiResponse'

export const getZones = async (params = {}) => unwrapApi(await client.get('/warehouse-zones', { params })) ?? []
export const createZone = async (payload) => unwrapApi(await client.post('/warehouse-zones', payload))
export const updateZone = async (id, payload) => unwrapApi(await client.put(`/warehouse-zones/${id}`, payload))
export const setZoneStatus = async (id, status) => unwrapApi(await client.patch(`/warehouse-zones/${id}/status`, { status }))

export default { getZones, createZone, updateZone, setZoneStatus }
