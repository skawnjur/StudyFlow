import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { ApiError, TOKEN_STORAGE_KEY, getAuthToken, setAuthToken, setUnauthorizedHandler } from '../api/client'
import * as usersApi from '../api/users'
import { unsubscribeLocalPushSubscription } from '../lib/notifications'

const STORAGE_KEY = 'studyflow.user'
const POMODORO_SESSION_KEY = 'studyflow.pomodoroSession'
const FIRED_REMINDERS_KEY = 'studyflow.firedReminders'
const AuthContext = createContext(null)

function isTokenExpired(token) {
  if (typeof token !== 'string') return true
  const parts = token.split('.')
  if (parts.length !== 3) return true
  try {
    const base64 = parts[1].replace(/-/g, '+').replace(/_/g, '/')
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4)
    const payload = JSON.parse(window.atob(padded))
    return typeof payload?.exp !== 'number' || payload.exp * 1000 <= Date.now()
  } catch {
    return true
  }
}

function readStoredUser() {
  try {
    const token = getAuthToken()
    // Only restore a stored user if a non-expired JWT token is also present.
    if (!token || isTokenExpired(token)) {
      setAuthToken(null)
      localStorage.removeItem(STORAGE_KEY)
      clearSharedDeviceStorage()
      return null
    }
    const raw = localStorage.getItem(STORAGE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

function readStoredUserSnapshot() {
  try {
    const token = getAuthToken()
    if (!token || isTokenExpired(token)) return null
    const raw = localStorage.getItem(STORAGE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

function storeUser(user) {
  try {
    if (user) localStorage.setItem(STORAGE_KEY, JSON.stringify(user))
    else localStorage.removeItem(STORAGE_KEY)
  } catch {
    // storage can be blocked (private mode); the session just won't survive a refresh
  }
}

function clearSharedDeviceStorage() {
  try {
    localStorage.removeItem(POMODORO_SESSION_KEY)
  } catch {
    // Ignore storage errors
  }
  try {
    sessionStorage.removeItem(FIRED_REMINDERS_KEY)
  } catch {
    // Ignore storage errors
  }
}

export function AuthProvider({ children }) {
  const [user, setUser] = useState(readStoredUser)
  const beforeLogoutRef = useRef(new Set())
  const signingOutRef = useRef(false)

  const clearSession = useCallback(() => {
    setAuthToken(null)
    storeUser(null)
    clearSharedDeviceStorage()
    setUser(null)
    // Shared-device guard: also stop local browser push delivery on 401 auto-logout.
    unsubscribeLocalPushSubscription()
  }, [])

  const signIn = useCallback(({ token, user: nextUser }) => {
    if (!token || !nextUser) {
      clearSession()
      return
    }
    setAuthToken(token)
    storeUser(nextUser)
    setUser(nextUser)
  }, [clearSession])

  // Auto-logout whenever any authenticated API call returns 401 Unauthorized.
  useEffect(() => {
    setUnauthorizedHandler(() => {
      if (signingOutRef.current) return
      clearSession()
    })
    return () => setUnauthorizedHandler(null)
  }, [clearSession])

  // Shared-device guard: when no user is signed in (e.g. expired JWT on startup),
  // ensure no leftover PushManager subscription from a previous account remains active.
  useEffect(() => {
    if (!user) {
      unsubscribeLocalPushSubscription()
    }
  }, [user])

  // Sync logout and account switches across open browser tabs / PWA windows
  // so background tabs for a previous account immediately unmount and stop active alarms.
  useEffect(() => {
    function handleStorageChange(event) {
      if (
        event.key !== null &&
        event.key !== STORAGE_KEY &&
        event.key !== TOKEN_STORAGE_KEY
      ) {
        return
      }
      const nextUser = readStoredUserSnapshot()
      setUser((prev) => (prev?.userID === nextUser?.userID ? prev : nextUser))
    }
    window.addEventListener('storage', handleStorageChange)
    return () => window.removeEventListener('storage', handleStorageChange)
  }, [])

  // Validate any restored session against GET /api/users/me on initial mount.
  useEffect(() => {
    if (!getAuthToken()) return undefined
    let cancelled = false
    usersApi
      .getCurrentUser()
      .then((verifiedUser) => {
        if (cancelled || !verifiedUser) return
        storeUser(verifiedUser)
        setUser(verifiedUser)
      })
      .catch((err) => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 401) {
          clearSession()
        }
      })
    return () => {
      cancelled = true
    }
  }, [clearSession])

  const registerBeforeLogout = useCallback((handler) => {
    beforeLogoutRef.current.add(handler)
    return () => {
      beforeLogoutRef.current.delete(handler)
    }
  }, [])

  const login = useCallback(
    async (email, password) => signIn(await usersApi.login({ email, password })),
    [signIn],
  )

  // Registering also signs the new user in.
  const register = useCallback(
    async (fullName, email, password) =>
      signIn(await usersApi.register({ fullName, email, password })),
    [signIn],
  )

  // Sign in (or auto-register / auto-link) using a verified Google credential or access token.
  const loginWithGoogle = useCallback(
    async (payload) => signIn(await usersApi.loginWithGoogle(payload)),
    [signIn],
  )

  const logout = useCallback(async () => {
    if (signingOutRef.current) return
    signingOutRef.current = true
    try {
      // Run pre-logout hooks (such as push unsubscribe) while the JWT is still attached.
      const handlers = [...beforeLogoutRef.current]
      if (handlers.length > 0) {
        await Promise.race([
          Promise.allSettled(handlers.map((fn) => fn())),
          new Promise((resolve) => setTimeout(resolve, 2500)),
        ])
      }
    } finally {
      clearSession()
      signingOutRef.current = false
    }
  }, [clearSession])

  const value = useMemo(
    () => ({ user, login, register, loginWithGoogle, logout, registerBeforeLogout }),
    [user, login, register, loginWithGoogle, logout, registerBeforeLogout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
