import { request } from './client'

// The backend stores the password in a field called "passwordHash" and returns it in the response.
// We only keep the safe fields so the password never ends up in localStorage or React state.
function toSafeUser(u) {
  return { userID: u.userID, email: u.email, fullName: u.fullName }
}

// POST /api/users/register  -> 400 { error: "Email already registered" } if the email exists
export async function register({ fullName, email, password }) {
  const user = await request('/api/users/register', {
    method: 'POST',
    body: { fullName, email, passwordHash: password },
  })
  return toSafeUser(user)
}

// POST /api/users/login  -> 401 { error: "Invalid credentials" } on a wrong email/password
export async function login({ email, password }) {
  const user = await request('/api/users/login', {
    method: 'POST',
    body: { email, passwordHash: password },
  })
  return toSafeUser(user)
}
