import { useEffect, useRef, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useDialogFocus } from '../hooks/useDialogFocus'

export default function LogoutConfirmDialog({ onClose }) {
  const { logout } = useAuth()
  const [loggingOut, setLoggingOut] = useState(false)
  const dialogRef = useRef(null)
  useDialogFocus(dialogRef)

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === 'Escape' && !loggingOut) onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [loggingOut, onClose])

  async function handleConfirm() {
    if (loggingOut) return
    setLoggingOut(true)
    try {
      await logout()
    } finally {
      setLoggingOut(false)
      onClose()
    }
  }

  return (
    <div
      className="dialog-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget && !loggingOut) onClose()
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
            onClick={onClose}
          >
            &times;
          </button>
        </div>

        <p style={{ margin: 0, color: 'var(--text-2)', fontSize: 14 }}>
          Log out of StudyFlow? You can sign back in anytime to view your schedules.
        </p>

        <div className="dialog-footer">
          <button type="button" className="btn btn-ghost" disabled={loggingOut} onClick={onClose}>
            Cancel
          </button>
          <button type="button" className="btn btn-danger" disabled={loggingOut} onClick={handleConfirm}>
            {loggingOut ? 'Logging out...' : 'Log out'}
          </button>
        </div>
      </div>
    </div>
  )
}
