import { useRef, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import Logo from './Logo'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function validateForm(form, isRegister) {
  const errors = {}
  if (isRegister && !form.fullName.trim()) {
    errors.fullName = 'Please enter your full name.'
  }
  if (!EMAIL_RE.test(form.email.trim())) {
    errors.email = 'Please enter a valid email address.'
  }
  if (!form.password) {
    errors.password = 'Please enter your password.'
  } else if (isRegister && form.password.length < 6) {
    errors.password = 'Password must be at least 6 characters.'
  }
  if (isRegister) {
    if (!form.confirm) {
      errors.confirm = 'Please confirm your password.'
    } else if (form.password !== form.confirm) {
      errors.confirm = 'Passwords do not match.'
    }
  }
  return errors
}

export default function LoginPage({ theme = 'light', onToggleTheme }) {
  const { login, register } = useAuth()
  const [mode, setMode] = useState('login') // 'login' | 'register'
  const [form, setForm] = useState({ fullName: '', email: '', password: '', confirm: '' })
  const [showPassword, setShowPassword] = useState(false)
  const [showResetHelp, setShowResetHelp] = useState(false)
  const [fieldErrors, setFieldErrors] = useState({})
  const [serverError, setServerError] = useState('')
  const [busy, setBusy] = useState(false)

  const nameRef = useRef(null)
  const emailRef = useRef(null)
  const passwordRef = useRef(null)
  const confirmRef = useRef(null)

  const isRegister = mode === 'register'
  const confirmMatches = isRegister && form.confirm.length > 0 && form.password === form.confirm
  const confirmMismatch = isRegister && form.confirm.length > 0 && form.password !== form.confirm

  const setField = (key) => (e) => {
    const value = e.target.value
    setForm((f) => ({ ...f, [key]: value }))
    if (fieldErrors[key]) {
      setFieldErrors((prev) => {
        const next = { ...prev }
        delete next[key]
        return next
      })
    }
    if (serverError) setServerError('')
  }

  function switchMode(next) {
    if (next === mode || busy) return
    setMode(next)
    setFieldErrors({})
    setServerError('')
    setShowPassword(false)
    setShowResetHelp(false)
    requestAnimationFrame(() => {
      if (next === 'register') {
        nameRef.current?.focus()
      } else if (!form.email.trim()) {
        emailRef.current?.focus()
      } else {
        passwordRef.current?.focus()
      }
    })
  }

  function focusFirstError(errors) {
    const order = [
      ['fullName', nameRef],
      ['email', emailRef],
      ['password', passwordRef],
      ['confirm', confirmRef],
    ]
    const hit = order.find(([key]) => errors[key])
    hit?.[1].current?.focus()
  }

  async function handleSubmit(e) {
    e.preventDefault()
    const errors = validateForm(form, isRegister)
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors)
      setServerError('')
      focusFirstError(errors)
      return
    }
    setBusy(true)
    setFieldErrors({})
    setServerError('')
    try {
      const email = form.email.trim()
      if (isRegister) await register(form.fullName.trim(), email, form.password)
      else await login(email, form.password)
      // on success AuthContext sets the user and App swaps to the dashboard
    } catch (err) {
      setServerError(err.message || 'Unable to sign in right now. Please try again.')
    } finally {
      setBusy(false)
    }
  }

  const lowerServerError = serverError.toLowerCase()
  const suggestLoginSwitch =
    isRegister && (lowerServerError.includes('already') || lowerServerError.includes('exists') || lowerServerError.includes('registered'))
  const suggestRegisterSwitch =
    !isRegister && (lowerServerError.includes('invalid') || lowerServerError.includes('not found') || lowerServerError.includes('credentials'))

  const passwordDescribedBy = [
    isRegister ? 'auth-password-hint' : '',
    fieldErrors.password ? 'auth-password-error' : '',
  ]
    .filter(Boolean)
    .join(' ') || undefined

  const confirmDescribedBy = [
    fieldErrors.confirm ? 'auth-confirm-error' : '',
    !fieldErrors.confirm && (confirmMatches || confirmMismatch) ? 'auth-confirm-status' : '',
  ]
    .filter(Boolean)
    .join(' ') || undefined

  return (
    <div className="auth-shell">
      <header className="topbar auth-topbar">
        <div className="brand">
          <Logo size={30} />
          <span>StudyFlow</span>
        </div>
        <div className="topbar-right auth-topbar-right">
          {onToggleTheme && (
            <button
              type="button"
              className="btn-theme"
              aria-label={theme === 'dark' ? 'Switch to light mode' : 'Switch to dark mode'}
              title={theme === 'dark' ? 'Light mode' : 'Dark mode'}
              onClick={onToggleTheme}
            >
              {theme === 'dark' ? (
                <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <circle cx="12" cy="12" r="4" />
                  <path d="M12 2v2M12 20v2M4.93 4.93l1.41 1.41M17.66 17.66l1.41 1.41M2 12h2M20 12h2M4.93 19.07l1.41-1.41M17.66 6.34l1.41-1.41" />
                </svg>
              ) : (
                <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
                  <path d="M21 12.79A9 9 0 1 1 11.21 3 7 7 0 0 0 21 12.79z" />
                </svg>
              )}
            </button>
          )}
        </div>
      </header>

      <main className="auth-page">
        <section className="auth-card" aria-labelledby="auth-title">
          <div className="auth-brand">
            <Logo size={40} />
            <h1 id="auth-title">StudyFlow</h1>
            <p>Plan your week. Own your semester.</p>
          </div>

          <div className="segmented" role="group" aria-label="Authentication mode">
            <button
              type="button"
              aria-pressed={!isRegister}
              className={!isRegister ? 'active' : ''}
              disabled={busy}
              onClick={() => switchMode('login')}
            >
              Log In
            </button>
            <button
              type="button"
              aria-pressed={isRegister}
              className={isRegister ? 'active' : ''}
              disabled={busy}
              onClick={() => switchMode('register')}
            >
              Create Account
            </button>
          </div>

          <form className="auth-form" onSubmit={handleSubmit} noValidate aria-busy={busy}>
            {isRegister && (
              <div className="field">
                <label htmlFor="auth-fullname">Full Name</label>
                <input
                  ref={nameRef}
                  id="auth-fullname"
                  type="text"
                  autoComplete="name"
                  autoCapitalize="words"
                  placeholder="Juan Dela Cruz"
                  value={form.fullName}
                  onChange={setField('fullName')}
                  disabled={busy}
                  aria-required="true"
                  aria-invalid={Boolean(fieldErrors.fullName)}
                  aria-describedby={fieldErrors.fullName ? 'auth-fullname-error' : undefined}
                  className={fieldErrors.fullName ? 'is-invalid' : undefined}
                />
                {fieldErrors.fullName && (
                  <p id="auth-fullname-error" className="field-error" role="alert">
                    {fieldErrors.fullName}
                  </p>
                )}
              </div>
            )}

            <div className="field">
              <label htmlFor="auth-email">Email Address</label>
              <input
                ref={emailRef}
                id="auth-email"
                type="email"
                inputMode="email"
                autoComplete="email"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="name@university.edu or personal email"
                value={form.email}
                onChange={setField('email')}
                disabled={busy}
                aria-required="true"
                aria-invalid={Boolean(fieldErrors.email)}
                aria-describedby={fieldErrors.email ? 'auth-email-error' : undefined}
                className={fieldErrors.email ? 'is-invalid' : undefined}
              />
              {fieldErrors.email && (
                <p id="auth-email-error" className="field-error" role="alert">
                  {fieldErrors.email}
                </p>
              )}
            </div>

            <div className="field">
              <div className="field-label-row">
                <label htmlFor="auth-password">Password</label>
                {!isRegister && (
                  <button
                    type="button"
                    className="link-button auth-forgot-link"
                    aria-expanded={showResetHelp}
                    aria-controls="auth-reset-help"
                    onClick={() => setShowResetHelp((v) => !v)}
                  >
                    Forgot password?
                  </button>
                )}
              </div>
              <div className={`input-with-action${fieldErrors.password ? ' is-invalid' : ''}`}>
                <input
                  ref={passwordRef}
                  id="auth-password"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete={isRegister ? 'new-password' : 'current-password'}
                  placeholder={isRegister ? 'Create a password' : 'Enter your password'}
                  value={form.password}
                  onChange={setField('password')}
                  disabled={busy}
                  aria-required="true"
                  aria-invalid={Boolean(fieldErrors.password)}
                  aria-describedby={passwordDescribedBy}
                />
                <button
                  type="button"
                  className="link-button auth-toggle-pw"
                  aria-label={showPassword ? 'Hide password' : 'Show password'}
                  aria-pressed={showPassword}
                  disabled={busy}
                  onClick={() => setShowPassword((v) => !v)}
                >
                  {showPassword ? 'Hide' : 'Show'}
                </button>
              </div>
              {isRegister && (
                <p id="auth-password-hint" className="form-hint muted">
                  At least 6 characters.
                </p>
              )}
              {fieldErrors.password && (
                <p id="auth-password-error" className="field-error" role="alert">
                  {fieldErrors.password}
                </p>
              )}
              {!isRegister && showResetHelp && (
                <p id="auth-reset-help" className="auth-help">
                  Self-service password reset is not available yet. Contact your StudyFlow administrator or create a new account if needed.
                </p>
              )}
            </div>

            {isRegister && (
              <div className="field">
                <label htmlFor="auth-confirm">Confirm Password</label>
                <input
                  ref={confirmRef}
                  id="auth-confirm"
                  type={showPassword ? 'text' : 'password'}
                  autoComplete="new-password"
                  placeholder="Re-enter your password"
                  value={form.confirm}
                  onChange={setField('confirm')}
                  disabled={busy}
                  aria-required="true"
                  aria-invalid={Boolean(fieldErrors.confirm || confirmMismatch)}
                  aria-describedby={confirmDescribedBy}
                  className={fieldErrors.confirm || confirmMismatch ? 'is-invalid' : undefined}
                />
                {fieldErrors.confirm && (
                  <p id="auth-confirm-error" className="field-error" role="alert">
                    {fieldErrors.confirm}
                  </p>
                )}
                {!fieldErrors.confirm && confirmMatches && (
                  <p id="auth-confirm-status" className="field-ok">
                    Passwords match.
                  </p>
                )}
                {!fieldErrors.confirm && confirmMismatch && (
                  <p id="auth-confirm-status" className="field-error" role="status">
                    Passwords do not match yet.
                  </p>
                )}
              </div>
            )}

            {serverError && (
              <div className="form-error" role="alert">
                <p>{serverError}</p>
                {suggestLoginSwitch && (
                  <button type="button" className="link-button auth-error-action" onClick={() => switchMode('login')}>
                    Switch to Log In
                  </button>
                )}
                {suggestRegisterSwitch && (
                  <button type="button" className="link-button auth-error-action" onClick={() => switchMode('register')}>
                    Create an account instead
                  </button>
                )}
              </div>
            )}

            <button type="submit" className="btn btn-primary btn-lg" disabled={busy}>
              {busy ? (isRegister ? 'Creating account...' : 'Logging in...') : isRegister ? 'Create Account' : 'Log In'}
            </button>
          </form>

          <p className="auth-footnote">Built for university students. Your schedule stays private.</p>
        </section>
      </main>
    </div>
  )
}
