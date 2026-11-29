import axiosClient from './internalClient'

export const getProducts = (params) => axiosClient.get('/products', { params })
export default { getProducts }
