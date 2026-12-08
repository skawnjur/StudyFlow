import { createContext, useCallback, useContext, useMemo, useState } from 'react'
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

  const signIn = useCallback((u) => {
    storeUser(u)
    setUser(u)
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

  const logout = useCallback(() => signIn(null), [signIn])

  const value = useMemo(
    () => ({ user, login, register, logout }),
    [user, login, register, logout],
  )

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside <AuthProvider>')
  return ctx
}
