import { createContext, useContext, useEffect, useMemo, useState } from 'react'
import { USE_MOCK } from '../api/axiosClient'
import authApi from '../api/authApi'
import internalAuthApi from '../api/internalAuthApi'
import { clearAccessToken, getSessionVersion, isSignedOut } from '../api/authToken'

const AuthContext = createContext(null)
const STORAGE_KEY = 'logistorage_user'

// Mock auth is persisted locally; backend auth is restored from the JWT.
function readStoredUser() {
  try {
    if (isSignedOut()) return null
    return JSON.parse(localStorage.getItem(STORAGE_KEY)) ?? null
  } catch {
    return null
  }
}

function CustomerAuthProvider({ children }) {
  const [user, setUser] = useState(() => USE_MOCK ? readStoredUser() : null)
  const [isLoading, setIsLoading] = useState(!USE_MOCK)

  useEffect(() => {
    if (USE_MOCK) return
    let active = true
    const version = getSessionVersion()
    authApi.me()
      .then((currentUser) => { if (active && version === getSessionVersion()) setUser(currentUser) })
      .catch((error) => {
        if (active && version === getSessionVersion()) {
          if (error?.response?.status === 401) clearAccessToken()
          setUser(null)
        }
      })
      .finally(() => { if (active) setIsLoading(false) })
    return () => { active = false }
  }, [])

  useEffect(() => {
    const onLogout = () => { if (isSignedOut()) { setUser(null); setIsLoading(false) } }
    window.addEventListener('warehouse:logout', onLogout)
    window.addEventListener('storage', onLogout)
    return () => {
      window.removeEventListener('warehouse:logout', onLogout)
      window.removeEventListener('storage', onLogout)
    }
  }, [])

  const value = useMemo(
    () => ({
      user,
      isLoading,
      isAuthenticated: !!user,
      login: (u) => {
        setUser(u)
        if (USE_MOCK) {
          try { localStorage.setItem(STORAGE_KEY, JSON.stringify(u)) } catch { /* bỏ qua */ }
        }
      },
      logout: async () => {
        setUser(null)
        if (USE_MOCK) {
          try { localStorage.removeItem(STORAGE_KEY) } catch { /* bỏ qua */ }
        }
        await authApi.logout()
      },
    }),
    [user, isLoading],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components -- Keep the public auth hook with its provider.
export const useAuth = () => useContext(AuthContext)

function InternalAuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [isLoading, setIsLoading] = useState(true)
  useEffect(() => {
    let active = true
    const version = getSessionVersion()
    internalAuthApi.me()
      .then(currentUser => {
        if (active && version === getSessionVersion()) setUser(currentUser)
      })
      .catch(error => {
        if (active && version === getSessionVersion()) {
          if (error?.response?.status === 401) clearAccessToken()
          setUser(null)
        }
      })
      .finally(() => { if (active) setIsLoading(false) })
    return () => { active = false }
  }, [])
  useEffect(() => {
    const onLogout = () => { if (isSignedOut()) { setUser(null); setIsLoading(false) } }
    window.addEventListener('warehouse:logout', onLogout)
    window.addEventListener('storage', onLogout)
    return () => {
      window.removeEventListener('warehouse:logout', onLogout)
      window.removeEventListener('storage', onLogout)
    }
  }, [])
  const value = useMemo(() => ({
    user,
    isLoading,
    isAuthenticated: !!user,
    login: setUser,
    logout: async () => {
      setUser(null)
      await internalAuthApi.logout()
    },
  }), [user, isLoading])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
export function AuthProvider({ children }) {
  return window.location.pathname.startsWith('/customer') ? <CustomerAuthProvider>{children}</CustomerAuthProvider> : <InternalAuthProvider>{children}</InternalAuthProvider>
}
