import client from './axiosClient'
import { unwrapPage } from './apiResponse'

// Internal lists retain their existing filters while loading every backend page.
// No response interceptor is installed on the shared customer client.
const internalClient = {
  ...client,
  async get(path, config = {}) {
    const first = await client.get(path, config)
    if (Number(config.params?.size) !== 100 || Number(config.params?.page ?? 0) !== 0) return first
    const page = unwrapPage(first)
    if (page.totalPages <= 1) return first
    const items = [...page.items]
    for (let index = 1; index < page.totalPages; index++) {
      const next = unwrapPage(await client.get(path, { ...config, params: { ...config.params, page: index } }))
      items.push(...next.items)
    }
    return { ...first, data: { success: true, data: { ...page, items } } }
  },
}
export default internalClient
