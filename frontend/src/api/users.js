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

// POST /api/users/google -> 200 { token, user } | 401/503 { error }
// Accepts { credential } (GIS ID token) or { accessToken } (GIS OAuth2 popup token).
export async function loginWithGoogle({ credential, accessToken } = {}) {
  const data = await request('/api/users/google', {
    method: 'POST',
    body: { credential, accessToken },
    skipAuth: true,
  })
  return { token: data.token, user: toSafeUser(data.user) }
}

// POST /api/users/forgot-password -> 200 { message }
export async function forgotPassword(email) {
  return request('/api/users/forgot-password', {
    method: 'POST',
    body: { email },
    skipAuth: true,
  })
}

// POST /api/users/reset-password -> 200 { message } | 400 { error }
export async function resetPassword({ email, code, newPassword }) {
  return request('/api/users/reset-password', {
    method: 'POST',
    body: { email, code, newPassword },
    skipAuth: true,
  })
}

// GET /api/users/me -> 200 { userID, email, fullName } | 401 if token expired/invalid
export async function getCurrentUser() {
  const user = await request('/api/users/me')
  return toSafeUser(user)
}
