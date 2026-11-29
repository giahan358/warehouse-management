import axiosClient from './internalClient'
import { unwrapApi, unwrapPage } from './apiResponse'

export const getHistory = async (params = {}) => {
  
  return unwrapPage(await axiosClient.get('/email-notifications', { params }))
}

export const getById = async (id) => {
  
  return unwrapApi(await axiosClient.get(`/email-notifications/${id}`))
}

export const sendOutboundOrder = async (id) => {
  
  return unwrapApi(await axiosClient.post(`/email-notifications/outbound-orders/${id}/send`))
}

export default { getHistory, getById, sendOutboundOrder }
