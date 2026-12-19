import { afterEach, describe, expect, it, vi } from 'vitest'
import axiosClient, { logoutSession } from './axiosClient'
import { getAccessToken, setAccessToken, startSession, isSignedOut } from './authToken'

afterEach(() => {
  sessionStorage.clear()
  localStorage.clear()
  vi.restoreAllMocks()
})

describe('logout revocation', () => {
  it('allows cookie-based logout without attaching an expired bearer token', async () => {
    startSession('expired-access')
    const config = await axiosClient.interceptors.request.handlers[0].fulfilled({
      url: '/auth/logout', headers: { Authorization: 'Bearer expired-access' },
    })
    expect(config.headers.Authorization).toBeUndefined()
    vi.spyOn(axiosClient, 'post')
    const error = { response: { status: 401 }, config }
    await expect(axiosClient.interceptors.response.handlers[0].rejected(error)).rejects.toBe(error)
    expect(axiosClient.post).not.toHaveBeenCalled()
  })

  it('blocks stored tokens and protected requests when reopening after logout', async () => {
    localStorage.setItem('warehouse_signed_out', 'saved-logout')
    sessionStorage.setItem('warehouse_access_token', 'stale-tab-token')
    expect(getAccessToken()).toBeNull()
    await expect(axiosClient.interceptors.request.handlers[0].fulfilled({
      url: '/auth/me', headers: {},
    })).rejects.toMatchObject({ code: 'ERR_CANCELED' })
  })

  it('clears the local session immediately and waits for server revocation', async () => {
    startSession('old-access')
    let completeLogout
    vi.spyOn(axiosClient, 'post').mockImplementation(() => new Promise(resolve => { completeLogout = resolve }))
    const logout = logoutSession()
    expect(getAccessToken()).toBeNull()
    expect(isSignedOut()).toBe(true)
    await Promise.resolve()
    expect(axiosClient.post).toHaveBeenCalledWith('/auth/logout')
    completeLogout({ data: { success: true } })
    await logout
  })

  it('discards refresh responses arriving after logout and revokes the replacement cookie', async () => {
    startSession('old-access')
    let completeRefresh
    vi.spyOn(axiosClient, 'post').mockImplementation(path => path === '/auth/refresh'
      ? new Promise(resolve => { completeRefresh = resolve })
      : Promise.resolve({ data: { success: true } }))
    const handleError = axiosClient.interceptors.response.handlers[0].rejected
    const refreshing = handleError({ response: { status: 401 }, config: { url: '/auth/me' } })
    const refreshResult = expect(refreshing).rejects.toMatchObject({ code: 'ERR_CANCELED' })
    const logout = logoutSession()
    completeRefresh({ data: { data: { accessToken: 'late-access' } } })
    await refreshResult
    await logout
    expect(getAccessToken()).toBeNull()
    expect(axiosClient.post).toHaveBeenLastCalledWith('/auth/logout')
    await expect(handleError({ response: { status: 401 }, config: { url: '/auth/me' } })).rejects.toMatchObject({ response: { status: 401 } })
    expect(axiosClient.post).toHaveBeenCalledTimes(2)
  })

  it('keeps automatic login blocked after a logout network error', async () => {
    startSession('old-access')
    vi.spyOn(axiosClient, 'post').mockRejectedValue(new Error('Offline'))
    await expect(logoutSession()).rejects.toThrow('Offline')
    expect(isSignedOut()).toBe(true)
    expect(getAccessToken()).toBeNull()
    startSession('new-login')
    expect(isSignedOut()).toBe(false)
    expect(getAccessToken()).toBe('new-login')
  })

  it('preserves a new login when an older refresh request fails', async () => {
    startSession('old-access')
    let failRefresh
    vi.spyOn(axiosClient, 'post').mockImplementation(() => new Promise((resolve, reject) => { failRefresh = reject }))
    const refreshing = axiosClient.interceptors.response.handlers[0].rejected({
      response: { status: 401 }, config: { url: '/auth/me' },
    })
    const refreshResult = expect(refreshing).rejects.toMatchObject({ response: { status: 401 } })
    startSession('new-login')
    failRefresh({ response: { status: 401 } })
    await refreshResult
    expect(getAccessToken()).toBe('new-login')
  })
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
