const TOKEN_KEY = 'warehouse_access_token'
const LOGOUT_KEY = 'warehouse_signed_out'
let sessionVersion = 0

export function isSignedOut() {
  return localStorage.getItem(LOGOUT_KEY) !== null
}

export function getSessionVersion() {
  return `${sessionVersion}:${localStorage.getItem(LOGOUT_KEY) ?? ''}`
}

export function markSignedOut() {
  sessionVersion += 1
  localStorage.setItem(LOGOUT_KEY, String(Date.now()))
  clearAccessToken()
  localStorage.removeItem('logistorage_user')
  window.dispatchEvent(new Event('warehouse:logout'))
}

export function startSession(token) {
  sessionVersion += 1
  localStorage.removeItem(LOGOUT_KEY)
  setAccessToken(token)
}

export function getAccessToken() {
  try {
    return isSignedOut() ? null : sessionStorage.getItem(TOKEN_KEY)
  } catch {
    return null
  }
}

export function setAccessToken(token) {
  if (!token) return
  sessionStorage.setItem(TOKEN_KEY, token)
}

export function clearAccessToken() {
  sessionStorage.removeItem(TOKEN_KEY)
}

export function consumeOAuthToken() {
  const params = new URLSearchParams(window.location.hash.slice(1))
  const token = params.get('access_token')
  if (!token) return
  startSession(token)
  window.history.replaceState(null, '', `${window.location.pathname}${window.location.search}`)
}
