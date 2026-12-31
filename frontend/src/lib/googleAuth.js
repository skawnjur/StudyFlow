// Pure Google Identity Services (GIS) helper for custom or official "Continue with Google" buttons.
// Set VITE_GOOGLE_CLIENT_ID in frontend/.env (locally) and Vercel Environment Variables (in production).

const GSI_SCRIPT_SRC = 'https://accounts.google.com/gsi/client'

let scriptPromise = null

export function getGoogleClientId() {
  return (import.meta.env?.VITE_GOOGLE_CLIENT_ID ?? '').trim()
}

export function isGoogleSignInConfigured() {
  return getGoogleClientId().length > 0
}

export function loadGoogleIdentityScript() {
  if (typeof window === 'undefined') {
    return Promise.reject(new Error('Google Sign-In is only available in the browser.'))
  }
  if (window.google?.accounts) {
    return Promise.resolve(window.google.accounts)
  }
  if (scriptPromise) {
    return scriptPromise
  }

  scriptPromise = new Promise((resolve, reject) => {
    const existing = document.querySelector(`script[src="${GSI_SCRIPT_SRC}"]`)
    if (existing) {
      if (existing.dataset.gsiLoaded === 'true') {
        if (window.google?.accounts) {
          resolve(window.google.accounts)
          return
        }
        // Stale script tag finished loading without initializing GIS; remove and reload cleanly.
        existing.remove()
      } else if (existing.dataset.gsiFailed === 'true') {
        existing.remove()
      } else {
        existing.addEventListener(
          'load',
          () => {
            if (window.google?.accounts) {
              resolve(window.google.accounts)
            } else {
              existing.remove()
              scriptPromise = null
              reject(new Error('Google Sign-In failed to initialize.'))
            }
          },
          { once: true },
        )
        existing.addEventListener(
          'error',
          () => {
            existing.remove()
            scriptPromise = null
            reject(new Error('Could not reach Google Sign-In. Check your internet connection.'))
          },
          { once: true },
        )
        return
      }
    }

    const script = document.createElement('script')
    script.src = GSI_SCRIPT_SRC
    script.async = true
    script.defer = true
    script.onload = () => {
      script.dataset.gsiLoaded = 'true'
      if (window.google?.accounts) {
        resolve(window.google.accounts)
      } else {
        script.dataset.gsiFailed = 'true'
        script.remove()
        scriptPromise = null
        reject(new Error('Google Sign-In failed to initialize.'))
      }
    }
    script.onerror = () => {
      script.dataset.gsiFailed = 'true'
      script.remove()
      scriptPromise = null
      reject(new Error('Could not reach Google Sign-In. Check your internet connection.'))
    }
    document.head.appendChild(script)
  })

  return scriptPromise
}

/**
 * Opens Google's account chooser popup from ANY custom-styled "Continue with Google" button.
 * Resolves with `{ accessToken }` to pass straight into `useAuth().loginWithGoogle({ accessToken })`.
 */
export async function signInWithGooglePopup() {
  const clientId = getGoogleClientId()
  if (!clientId) {
    throw new Error('Google Sign-In is not configured (missing VITE_GOOGLE_CLIENT_ID).')
  }

  const accounts = await loadGoogleIdentityScript()
  if (!accounts?.oauth2?.initTokenClient) {
    throw new Error('Google Sign-In popup is unavailable in this browser.')
  }

  return new Promise((resolve, reject) => {
    let settled = false
    const tokenClient = accounts.oauth2.initTokenClient({
      client_id: clientId,
      scope: 'openid email profile',
      prompt: 'select_account',
      callback: (response) => {
        if (settled) return
        settled = true
        if (response?.error) {
          reject(new Error(response.error_description || 'Google sign-in was cancelled.'))
          return
        }
        if (!response?.access_token) {
          reject(new Error('Google did not return an access token.'))
          return
        }
        resolve({ accessToken: response.access_token })
      },
      error_callback: (err) => {
        if (settled) return
        settled = true
        if (err?.type === 'popup_closed') {
          reject(new Error('Google sign-in window was closed before completing.'))
        } else {
          reject(new Error('Could not open Google sign-in popup. Please allow popups and try again.'))
        }
      },
    })

    tokenClient.requestAccessToken()
  })
}

/**
 * Optional helper if you ever want Google's official pre-rendered button inside a container ref.
 * Calls `onCredential({ credential })` to pass into `useAuth().loginWithGoogle({ credential })`.
 */
export async function renderOfficialGoogleButton(containerEl, { onCredential, onError, theme = 'outline', text = 'continue_with', width } = {}) {
  const clientId = getGoogleClientId()
  if (!clientId || !containerEl) return

  try {
    const accounts = await loadGoogleIdentityScript()
    if (!accounts?.id) return

    accounts.id.initialize({
      client_id: clientId,
      callback: (response) => {
        if (response?.credential) {
          onCredential?.({ credential: response.credential })
        } else {
          onError?.(new Error('Google did not return a sign-in credential.'))
        }
      },
    })

    containerEl.innerHTML = ''
    accounts.id.renderButton(containerEl, {
      type: 'standard',
      theme,
      size: 'large',
      text,
      shape: 'rectangular',
      width,
    })
  } catch (err) {
    onError?.(err)
  }
}
