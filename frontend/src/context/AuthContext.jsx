import { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react'
import * as usersApi from '../api/users'

const STORAGE_KEY = 'studyflow.user'
const AuthContext = createContext(null)

function readStoredUser() {
  try {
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

export function AuthProvider({ children }) {
  const [user, setUser] = useState(readStoredUser)
  const beforeLogoutRef = useRef(new Set())

  const signIn = useCallback((u) => {
    storeUser(u)
    setUser(u)
  }, [])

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

  const logout = useCallback(async () => {
    const handlers = [...beforeLogoutRef.current]
    if (handlers.length > 0) {
      await Promise.race([
        Promise.allSettled(handlers.map((fn) => fn())),
        new Promise((resolve) => setTimeout(resolve, 2500)),
      ])
    }
    signIn(null)
  }, [signIn])

  const value = useMemo(
    () => ({ user, login, register, logout, registerBeforeLogout }),
    [user, login, register, logout, registerBeforeLogout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
