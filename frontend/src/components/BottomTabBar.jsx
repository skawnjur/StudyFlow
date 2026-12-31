import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useDialogFocus } from '../hooks/useDialogFocus'

function LogoutConfirmDialog({ loggingOut, onCancel, onConfirm }) {
  const dialogRef = useRef(null)
  useDialogFocus(dialogRef)

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === 'Escape' && !loggingOut) onCancel()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [loggingOut, onCancel])

  return (
    <div
      className="dialog-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget && !loggingOut) onCancel()
      }}
    >
      <div
        ref={dialogRef}
        className="dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="logout-confirm-title"
      >
        <div className="dialog-header">
          <h2 id="logout-confirm-title">Log out?</h2>
          <button
            type="button"
            className="icon-button"
            aria-label="Close"
            disabled={loggingOut}
            onClick={onCancel}
          >
            &times;
          </button>
        </div>

        <p style={{ margin: 0, color: 'var(--text-2)', fontSize: 14 }}>
          Log out of StudyFlow? You can sign back in anytime to view your schedules.
        </p>

        <div className="dialog-footer">
          <button type="button" className="btn btn-ghost" disabled={loggingOut} onClick={onCancel}>
            Cancel
          </button>
          <button type="button" className="btn btn-danger" disabled={loggingOut} onClick={onConfirm}>
            {loggingOut ? 'Logging out...' : 'Log out'}
          </button>
        </div>
      </div>
    </div>
  )
}

// NEW: phone-only bottom bar from the Figma mobile design: Week / Pomodoro / Import (AI) / Logout.
export default function BottomTabBar({ activeTab = 'week', pomodoroActive = false, onWeek, onPomodoro, onImport }) {
  const { logout } = useAuth()
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const isWeek = activeTab === 'week'
  const isImport = activeTab === 'import'

  async function handleConfirmLogout() {
    setLoggingOut(true)
    try {
      await logout()
    } finally {
      setLoggingOut(false)
      setConfirmOpen(false)
    }
  }

  return (
    <>
      <nav className="tabbar" aria-label="Main">
        <button
          type="button"
          className={`tabbar-item${isWeek ? ' active' : ''}`}
          aria-current={isWeek ? 'page' : undefined}
          onClick={onWeek ?? (() => window.scrollTo({ top: 0, behavior: 'smooth' }))}
        >
          <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <rect x="3" y="4" width="18" height="17" rx="3" />
            <path d="M3 10h18" />
          </svg>
          <span>Week</span>
        </button>

        {onPomodoro && (
          <button
            type="button"
            className={`tabbar-item${pomodoroActive ? ' active' : ''}`}
            onClick={onPomodoro}
          >
            <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <circle cx="12" cy="13" r="8" />
              <path d="M12 9v4l2.5 1.5" />
              <path d="M9 2h6" />
            </svg>
            <span>Pomodoro</span>
          </button>
        )}

        <button
          type="button"
          className={`tabbar-item${isImport ? ' active' : ''}`}
          aria-current={isImport ? 'page' : undefined}
          onClick={onImport}
          disabled={!onImport}
          title={onImport ? undefined : 'Create a schedule first'}
        >
          <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M12 3l2.2 6.3L21 12l-6.8 2.7L12 21l-2.2-6.3L3 12l6.8-2.7z" />
          </svg>
          <span>Import (AI)</span>
        </button>

        <button
          type="button"
          className="tabbar-item"
          onClick={() => setConfirmOpen(true)}
        >
          <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
            <path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4" />
            <polyline points="16 17 21 12 16 7" />
            <line x1="21" y1="12" x2="9" y2="12" />
          </svg>
          <span>Logout</span>
        </button>
      </nav>

      {confirmOpen && (
        <LogoutConfirmDialog
          loggingOut={loggingOut}
          onCancel={() => setConfirmOpen(false)}
          onConfirm={handleConfirmLogout}
        />
      )}
    </>
  )
}
