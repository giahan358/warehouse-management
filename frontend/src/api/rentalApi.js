import client from './axiosClient'
import { unwrapApi } from './apiResponse'

export default {
  mine: async () => unwrapApi(await client.get('/rentals/me')),
  accept: async () => unwrapApi(await client.post('/rentals/me/accept')),
  reserve: async () => unwrapApi(await client.post('/rentals/me/reserve')),
  preview: async (customerId) => unwrapApi(await client.get(`/rentals/${customerId}/next-period`)),
  issue: async (customerId, periodStart) => unwrapApi(await client.post(`/rentals/${customerId}/invoices`, { periodStart })),
}
