// Tiny fetch wrapper used by every API module.
// In dev, '' means "same origin" and Vite proxies /api to http://localhost:8080 (see vite.config.js).
// For a deployed build (Vercel), set VITE_API_URL to the backend URL, e.g. https://studyflow.onrender.com
const BASE = import.meta.env?.VITE_API_URL ?? ''

export class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

// body = JSON object, form = FormData (the browser sets the multipart header itself)
export async function request(path, { method = 'GET', body, form } = {}) {
  let res
  try {
    res = await fetch(`${BASE}${path}`, {
      method,
      headers: body ? { 'Content-Type': 'application/json' } : undefined,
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

  if (!res.ok) {
    throw new ApiError(data?.error ?? data?.errorMessage ?? `Request failed (${res.status})`, res.status)
  }
  return data
}