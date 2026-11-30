import axiosClient from './internalClient'
import { unwrapApi } from './apiResponse'

export const getOptions = async () => {
  
  return unwrapApi(await axiosClient.get('/meta/options'))
}

export default { getOptions }
