import client from './internalClient'
import { unwrapApi } from './apiResponse'

export const getLocations = async (params = { activeOnly: true }) =>
  unwrapApi(await client.get('/warehouse-locations', { params })) ?? []

export default { getLocations }
