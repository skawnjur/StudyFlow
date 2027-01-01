// Tiny fetch wrapper used by every API module.
// In dev, '' means "same origin" and Vite proxies /api to http://localhost:8080 (see vite.config.js).
// For a deployed build (Vercel), set VITE_API_URL to the backend URL, e.g. https://studyflow.onrender.com
const BASE = (import.meta.env?.VITE_API_URL ?? '').trim().replace(/\/+$/, '')
export const TOKEN_STORAGE_KEY = 'studyflow.token'

let unauthorizedHandler = null

export function getAuthToken() {
  try {
    return localStorage.getItem(TOKEN_STORAGE_KEY) || null
  } catch {
    return null
  }
}

export function setAuthToken(token) {
  try {
    if (token) localStorage.setItem(TOKEN_STORAGE_KEY, token)
    else localStorage.removeItem(TOKEN_STORAGE_KEY)
  } catch {
    // Ignore storage errors (private browsing)
  }
}

export function setUnauthorizedHandler(handler) {
  unauthorizedHandler = typeof handler === 'function' ? handler : null
}

export class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

// body = JSON object, form = FormData (the browser sets the multipart header itself)
export async function request(path, { method = 'GET', body, form, skipAuth = false } = {}) {
  const headers = {}
  if (body) {
    headers['Content-Type'] = 'application/json'
  }
  if (!skipAuth) {
    const token = getAuthToken()
    if (token) {
      headers.Authorization = `Bearer ${token}`
    }
  }

  let res
  try {
    res = await fetch(`${BASE}${path}`, {
      method,
      headers: Object.keys(headers).length > 0 ? headers : undefined,
      body: form ?? (body ? JSON.stringify(body) : undefined),
    })
  } catch {
    throw new ApiError('Cannot reach the server. Make sure the backend is running.', 0)
  }

  const text = await res.text()
  let data
  try {
    data = text ? JSON.parse(text) : null
  } catch {
    data = null // non-JSON body (e.g. an HTML error page)
  }

  if (res.status === 401 && !skipAuth && unauthorizedHandler) {
    unauthorizedHandler()
  }

  if (!res.ok) {
    throw new ApiError(data?.error ?? data?.errorMessage ?? `Request failed (${res.status})`, res.status)
  }
  return data
}
