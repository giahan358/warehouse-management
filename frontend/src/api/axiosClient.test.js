import { afterEach, describe, expect, it, vi } from 'vitest'
import axiosClient from './axiosClient'
import { getAccessToken, setAccessToken } from './authToken'

afterEach(() => {
  sessionStorage.clear()
  vi.restoreAllMocks()
})

describe('session refresh failures', () => {
  it.each([500, undefined])('preserves the access token on temporary refresh failure %s', async status => {
    setAccessToken('existing-session')
    const refreshError = { response: status ? { status } : undefined, message: 'Temporary failure' }
    vi.spyOn(axiosClient, 'post').mockRejectedValue(refreshError)
    const handleError = axiosClient.interceptors.response.handlers[0].rejected
    await expect(handleError({ response: { status: 401 }, config: { url: '/auth/me' } })).rejects.toBe(refreshError)
    expect(getAccessToken()).toBe('existing-session')
  })

  it('clears this browser token when refresh credentials are rejected', async () => {
    setAccessToken('expired-session')
    vi.spyOn(axiosClient, 'post').mockRejectedValue({ response: { status: 401 } })
    const handleError = axiosClient.interceptors.response.handlers[0].rejected
    await expect(handleError({ response: { status: 401 }, config: { url: '/auth/me' } })).rejects.toMatchObject({ response: { status: 401 } })
    expect(getAccessToken()).toBeNull()
    expect(axiosClient.post).toHaveBeenCalledExactlyOnceWith('/auth/refresh')
  })
})
