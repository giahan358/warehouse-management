import axiosClient from './internalClient'
import { unwrapApi } from './apiResponse'

export const requestUpgrade = async (servicePackage) => unwrapApi(await axiosClient.post(
  '/service-plan-change-requests/mine', { servicePackage },
))

export const getMine = async () => unwrapApi(await axiosClient.get('/service-plan-change-requests/mine')) ?? []
export const getPending = async () => unwrapApi(await axiosClient.get('/service-plan-change-requests')) ?? []
export const decide = async (id, decision) => unwrapApi(await axiosClient.patch(
  `/service-plan-change-requests/${id}`, { decision },
))

export default { requestUpgrade, getMine, getPending, decide }
