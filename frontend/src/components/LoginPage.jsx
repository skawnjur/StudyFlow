
import { useState } from 'react'
import { useAuth } from '../context/AuthContext'
import Logo from './Logo'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

export default function LoginPage() {
  const { login, register } = useAuth()
  const [mode, setMode] = useState('login') // 'login' | 'register'
  const [form, setForm] = useState({ fullName: '', email: '', password: '', confirm: '' })
  const [showPassword, setShowPassword] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  const isRegister = mode === 'register'
  const setField = (key) => (e) => setForm((f) => ({ ...f, [key]: e.target.value }))

  function switchMode(next) {
    setMode(next)
    setError('')
  }

  function validate() {
    if (isRegister && !form.fullName.trim()) return 'Please enter your full name.'
    if (!EMAIL_RE.test(form.email.trim())) return 'Please enter a valid email address.'
    if (!form.password) return 'Please enter your password.'
    if (isRegister && form.password.length < 6) return 'Password must be at least 6 characters.'
    if (isRegister && form.password !== form.confirm) return 'Passwords do not match.'
    return ''
  }

  async function handleSubmit(e) {
    e.preventDefault()
    const problem = validate()
    if (problem) {
      setError(problem)
      return
    }
    setBusy(true)
    setError('')
    try {
      const email = form.email.trim()
      if (isRegister) await register(form.fullName.trim(), email, form.password)
      else await login(email, form.password)
      // on success AuthContext sets the user and App swaps to the planner
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-card" aria-labelledby="auth-title">
        <div className="auth-brand">
          <Logo size={44} />
          <h1 id="auth-title">StudyFlow</h1>
          <p>Plan your week. Own your semester.</p>
        </div>

        <div className="segmented" role="tablist" aria-label="Log in or create account">
          <button
            type="button"
            role="tab"
            aria-selected={!isRegister}
            className={!isRegister ? 'active' : ''}
            onClick={() => switchMode('login')}
          >
            Log In
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={isRegister}
            className={isRegister ? 'active' : ''}
            onClick={() => switchMode('register')}
          >
            Create Account
          </button>
        </div>

        <form className="auth-form" onSubmit={handleSubmit} noValidate>
          {isRegister && (
            <label className="field">
              <span>Full Name</span>
              <input
                type="text"
                autoComplete="name"
                placeholder="Juan Dela Cruz"
                value={form.fullName}
                onChange={setField('fullName')}
              />
            </label>
          )}

          <label className="field">
            <span>Student Email</span>
            <input
              type="email"
              autoComplete="email"
              placeholder="you@university.edu.ph"
              value={form.email}
              onChange={setField('email')}
            />
          </label>

          <label className="field">
            <span>Password</span>
            <div className="input-with-action">
              <input
                type={showPassword ? 'text' : 'password'}
                autoComplete={isRegister ? 'new-password' : 'current-password'}
                placeholder={isRegister ? 'At least 6 characters' : 'Enter your password'}
                value={form.password}
                onChange={setField('password')}
              />
              <button
                type="button"
                className="link-button"
                onClick={() => setShowPassword((v) => !v)}
              >
                {showPassword ? 'Hide' : 'Show'}
              </button>
            </div>
          </label>

          {isRegister && (
            <label className="field">
              <span>Confirm Password</span>
              <input
                type={showPassword ? 'text' : 'password'}
                autoComplete="new-password"
                placeholder="Re-enter your password"
                value={form.confirm}
                onChange={setField('confirm')}
              />
            </label>
          )}

          {error && (
            <p className="form-error" role="alert">
              {error}
            </p>
          )}

          <button type="submit" className="btn btn-primary btn-lg" disabled={busy}>
            {busy ? 'Please wait...' : isRegister ? 'Create Account' : 'Sign In'}
          </button>
        </form>

        <p className="auth-footnote">Built for university students. Your schedule stays private.</p>
      </section>
    </main>
  )
}
