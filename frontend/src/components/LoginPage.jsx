import { useEffect, useRef, useState } from 'react'
import * as usersApi from '../api/users'
import { useAuth } from '../context/AuthContext'
import { isGoogleSignInConfigured, loadGoogleIdentityScript, signInWithGooglePopup } from '../lib/googleAuth'
import Logo from './Logo'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const CODE_RE = /^\d{6}$/

function validateForm(form, mode) {
  const errors = {}
  if (mode === 'register' && !form.fullName.trim()) {
    errors.fullName = 'Please enter your full name.'
  }
  if (!EMAIL_RE.test(form.email.trim())) {
    errors.email = 'Please enter a valid email address.'
  }
  if (mode === 'forgot') {
    return errors
  }
  if (mode === 'reset' && !CODE_RE.test(form.code.trim())) {
    errors.code = 'Enter the 6-digit code sent to your email.'
  }
  if (!form.password) {
    errors.password = mode === 'reset' ? 'Please enter a new password.' : 'Please enter your password.'
  } else if ((mode === 'register' || mode === 'reset') && form.password.length < 6) {
    errors.password = 'Password must be at least 6 characters.'
  }
  if (mode === 'register' || mode === 'reset') {
    if (!form.confirm) {
      errors.confirm = 'Please confirm your password.'
    } else if (form.password !== form.confirm) {
      errors.confirm = 'Passwords do not match.'
    }
  }
  return errors
}

export default function LoginPage({ theme = 'light', onToggleTheme }) {
  const { login, register, loginWithGoogle } = useAuth()
  const [mode, setMode] = useState('login') // 'login' | 'register' | 'forgot' | 'reset'
  const [form, setForm] = useState({ fullName: '', email: '', code: '', password: '', confirm: '' })
  const [showPassword, setShowPassword] = useState(false)
  const [fieldErrors, setFieldErrors] = useState({})
  const [serverError, setServerError] = useState('')
  const [errorSource, setErrorSource] = useState(null) // 'submit' | 'google' | 'resend' | null
  const [statusMessage, setStatusMessage] = useState('')
  const [busyAction, setBusyAction] = useState(null) // 'submit' | 'google' | 'resend' | null
  const busy = busyAction !== null

  const nameRef = useRef(null)
  const emailRef = useRef(null)
  const codeRef = useRef(null)
  const passwordRef = useRef(null)
  const confirmRef = useRef(null)

  const isRegister = mode === 'register'
  const isForgot = mode === 'forgot'
  const isReset = mode === 'reset'
  const isPasswordResetFlow = isForgot || isReset
  const needsConfirm = isRegister || isReset
  const showGoogleSignIn = !isPasswordResetFlow && isGoogleSignInConfigured()

  // Preload Google Identity Services before click so popup blockers keep the user-gesture context.
  useEffect(() => {
    if (showGoogleSignIn) {
      loadGoogleIdentityScript().catch(() => {})
    }
  }, [showGoogleSignIn])

  const confirmMatches = needsConfirm && form.confirm.length > 0 && form.password === form.confirm
  const confirmMismatch = needsConfirm && form.confirm.length > 0 && form.password !== form.confirm

  const setField = (key) => (e) => {
    const raw = e.target.value
    const value = key === 'code' ? raw.replace(/\D/g, '').slice(0, 6) : raw
    setForm((f) => ({ ...f, [key]: value }))
    if (fieldErrors[key]) {
      setFieldErrors((prev) => {
        const next = { ...prev }
        delete next[key]
        return next
      })
    }
    if (serverError) {
      setServerError('')
      setErrorSource(null)
    }
  }

  function switchMode(next, { keepStatus = false } = {}) {
    if (next === mode || busy) return
    setMode(next)
    setFieldErrors({})
    setServerError('')
    setErrorSource(null)
    if (!keepStatus) setStatusMessage('')
    setShowPassword(false)
    if (next === 'forgot' || next === 'login') {
      setForm((f) => ({ ...f, code: '', password: '', confirm: '' }))
    }
    requestAnimationFrame(() => {
      if (next === 'register') {
        nameRef.current?.focus()
      } else if (next === 'reset') {
        codeRef.current?.focus()
      } else if (next === 'forgot' || !form.email.trim()) {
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
      ['code', codeRef],
      ['password', passwordRef],
      ['confirm', confirmRef],
    ]
    const hit = order.find(([key]) => errors[key])
    hit?.[1].current?.focus()
  }

  async function handleResendCode() {
    if (busy) return
    const email = form.email.trim()
    if (!EMAIL_RE.test(email)) {
      switchMode('forgot')
      return
    }
    setBusyAction('resend')
    setServerError('')
    setErrorSource(null)
    try {
      const res = await usersApi.forgotPassword(email)
      setStatusMessage(res?.message || 'A new 6-digit reset code has been sent if the account exists.')
      codeRef.current?.focus()
    } catch (err) {
      setServerError(err.message || 'Unable to resend code right now. Please try again.')
      setErrorSource('resend')
    } finally {
      setBusyAction(null)
    }
  }

  async function handleGoogleSignIn() {
    if (busy) return
    setBusyAction('google')
    setFieldErrors({})
    setServerError('')
    setErrorSource(null)
    setStatusMessage('')
    try {
      const payload = await signInWithGooglePopup()
      await loginWithGoogle(payload)
    } catch (err) {
      setServerError(err.message || 'Unable to sign in with Google right now. Please try again.')
      setErrorSource('google')
    } finally {
      setBusyAction(null)
    }
  }

  async function handleSubmit(e) {
    e.preventDefault()
    const errors = validateForm(form, mode)
    if (Object.keys(errors).length > 0) {
      setFieldErrors(errors)
      setServerError('')
      setErrorSource(null)
      focusFirstError(errors)
      return
    }
    setBusyAction('submit')
    setFieldErrors({})
    setServerError('')
    setErrorSource(null)
    try {
      const email = form.email.trim()
      if (isRegister) {
        await register(form.fullName.trim(), email, form.password)
      } else if (isForgot) {
        const res = await usersApi.forgotPassword(email)
        setStatusMessage(res?.message || 'If an account exists for that email, a 6-digit reset code has been sent.')
        setMode('reset')
        setForm((f) => ({ ...f, code: '', password: '', confirm: '' }))
        requestAnimationFrame(() => codeRef.current?.focus())
      } else if (isReset) {
        const res = await usersApi.resetPassword({
          email,
          code: form.code.trim(),
          newPassword: form.password,
        })
        setStatusMessage(res?.message || 'Your password has been reset. You can now log in.')
        setMode('login')
        setForm((f) => ({ ...f, code: '', password: '', confirm: '' }))
        requestAnimationFrame(() => passwordRef.current?.focus())
      } else {
        await login(email, form.password)
      }
    } catch (err) {
      setServerError(err.message || 'Unable to complete your request right now. Please try again.')
      setErrorSource('submit')
    } finally {
      setBusyAction(null)
    }
  }

  const lowerServerError = serverError.toLowerCase()
  const suggestLoginSwitch =
    errorSource === 'submit' &&
    isRegister &&
    (lowerServerError.includes('already') || lowerServerError.includes('exists') || lowerServerError.includes('registered'))
  const suggestRegisterSwitch =
    errorSource === 'submit' &&
    mode === 'login' &&
    (lowerServerError.includes('invalid') || lowerServerError.includes('not found') || lowerServerError.includes('credentials'))

  const passwordDescribedBy = [
    needsConfirm ? 'auth-password-hint' : '',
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

  const submitLabel =
    busyAction === 'submit'
      ? isRegister
        ? 'Creating account...'
        : isForgot
          ? 'Sending code...'
          : isReset
            ? 'Resetting password...'
            : 'Logging in...'
      : isRegister
        ? 'Create Account'
        : isForgot
          ? 'Send Reset Code'
          : isReset
            ? 'Reset Password'
            : 'Log In'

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
            <h1 id="auth-title">{isPasswordResetFlow ? 'Reset Password' : 'StudyFlow'}</h1>
            <p>
              {isForgot
                ? 'Enter your email and we will send a 6-digit reset code.'
                : isReset
                  ? `Enter the 6-digit code sent to ${form.email.trim() || 'your email'}.`
                  : 'Plan your week. Own your semester.'}
            </p>
          </div>

          {!isPasswordResetFlow && (
            <div className="segmented" role="group" aria-label="Authentication mode">
              <button
                type="button"
                aria-pressed={mode === 'login'}
                className={mode === 'login' ? 'active' : ''}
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
          )}

          {statusMessage && (
            <div className="auth-success" role="status">
              {statusMessage}
            </div>
          )}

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

            {!isReset && (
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
                  placeholder="name@university.edu"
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
            )}

            {isReset && (
              <div className="field">
                <label htmlFor="auth-reset-code">6-Digit Reset Code</label>
                <input
                  ref={codeRef}
                  id="auth-reset-code"
                  type="text"
                  inputMode="numeric"
                  autoComplete="one-time-code"
                  maxLength={6}
                  placeholder="000000"
                  value={form.code}
                  onChange={setField('code')}
                  disabled={busy}
                  aria-required="true"
                  aria-invalid={Boolean(fieldErrors.code)}
                  aria-describedby={fieldErrors.code ? 'auth-code-error' : undefined}
                  className={`auth-code-input${fieldErrors.code ? ' is-invalid' : ''}`}
                />
                {fieldErrors.code && (
                  <p id="auth-code-error" className="field-error" role="alert">
                    {fieldErrors.code}
                  </p>
                )}
              </div>
            )}

            {!isForgot && (
              <div className="field">
                <div className="field-label-row">
                  <label htmlFor="auth-password">{isReset ? 'New Password' : 'Password'}</label>
                  {mode === 'login' && (
                    <button
                      type="button"
                      className="link-button auth-forgot-link"
                      disabled={busy}
                      onClick={() => switchMode('forgot')}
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
                    autoComplete={needsConfirm ? 'new-password' : 'current-password'}
                    placeholder={isReset ? 'Choose a new password' : isRegister ? 'Create a password' : 'Enter your password'}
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
                {needsConfirm && (
                  <p id="auth-password-hint" className="form-hint muted">
                    At least 6 characters.
                  </p>
                )}
                {fieldErrors.password && (
                  <p id="auth-password-error" className="field-error" role="alert">
                    {fieldErrors.password}
                  </p>
                )}
              </div>
            )}

            {needsConfirm && (
              <div className="field">
                <label htmlFor="auth-confirm">{isReset ? 'Confirm New Password' : 'Confirm Password'}</label>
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
              {submitLabel}
            </button>

            {isPasswordResetFlow && (
              <div className="auth-sub-actions">
                <button type="button" className="link-button" disabled={busy} onClick={() => switchMode('login')}>
                  &larr; Back to Log In
                </button>
                {isReset && (
                  <button type="button" className="link-button" disabled={busy} onClick={handleResendCode}>
                    Resend code
                  </button>
                )}
              </div>
            )}
          </form>

          {showGoogleSignIn && (
            <>
              <div className="auth-divider" role="separator">
                <span>or</span>
              </div>
              <button
                type="button"
                className="btn btn-lg btn-google"
                disabled={busy}
                onClick={handleGoogleSignIn}
              >
                <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true" className="btn-google-icon">
                  <path
                    fill="#4285F4"
                    d="M23.745 12.27c0-.7-.06-1.4-.19-2.07H12v4.51h6.6c-.29 1.52-1.14 2.82-2.4 3.68v3.05h3.88c2.27-2.09 3.665-5.17 3.665-9.17Z"
                  />
                  <path
                    fill="#34A853"
                    d="M12 24c3.24 0 5.95-1.08 7.93-2.91l-3.88-3.05c-1.08.72-2.45 1.16-4.05 1.16-3.12 0-5.77-2.11-6.72-4.96H1.29v3.14A11.995 11.995 0 0 0 12 24Z"
                  />
                  <path
                    fill="#FBBC05"
                    d="M5.28 14.24a7.17 7.17 0 0 1 0-4.48V6.62H1.29a11.995 11.995 0 0 0 0 10.76l3.99-3.14Z"
                  />
                  <path
                    fill="#EA4335"
                    d="M12 4.75c1.77 0 3.35.61 4.6 1.8l3.42-3.42C17.95 1.19 15.24 0 12 0A11.995 11.995 0 0 0 1.29 6.62l3.99 3.14C6.23 6.86 8.88 4.75 12 4.75Z"
                  />
                </svg>
                <span>{busyAction === 'google' ? 'Signing in with Google...' : 'Continue with Google'}</span>
              </button>
            </>
          )}

          <p className="auth-footnote">Built for university students. Your schedule stays private.</p>
        </section>
      </main>
    </div>
  )
}
