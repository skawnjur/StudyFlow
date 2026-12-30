import { request } from './client'

function toSafeUser(u) {
  if (!u) return null
  return { userID: u.userID, email: u.email, fullName: u.fullName }
}

// POST /api/users/register  -> 200 { token, user } | 400 { error }
export async function register({ fullName, email, password }) {
  const data = await request('/api/users/register', {
    method: 'POST',
    body: { fullName, email, password },
    skipAuth: true,
  })
  return { token: data.token, user: toSafeUser(data.user) }
}

// POST /api/users/login  -> 200 { token, user } | 401 { error: "Invalid credentials" }
export async function login({ email, password }) {
  const data = await request('/api/users/login', {
    method: 'POST',
    body: { email, password },
    skipAuth: true,
  })
  return { token: data.token, user: toSafeUser(data.user) }
}

// GET /api/users/me -> 200 { userID, email, fullName } | 401 if token expired/invalid
export async function getCurrentUser() {
  const user = await request('/api/users/me')
  return toSafeUser(user)
}
