import { useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useSchedules } from '../context/ScheduleContext'
import Logo from './Logo'
import ScheduleSwitcher from './ScheduleSwitcher'
import NewScheduleDialog from './NewScheduleDialog'

// Top bar: logo, schedule switcher, "+ New Schedule", then any extra buttons passed as children
// (the Import Schedule button goes there), then the user name and Log out.
export default function TopNavbar({ children }) {
  const { user, logout } = useAuth()
  const { error, clearError, reload } = useSchedules()
  const [showNew, setShowNew] = useState(false)

  const displayName = user.fullName || user.email

  return (
    <>
      <header className="topbar">
        <div className="brand">
          <Logo size={32} />
          <span>StudyFlow</span>
        </div>
        <span className="topbar-divider" aria-hidden="true" />
        <ScheduleSwitcher />
        <button type="button" className="btn btn-outline btn-new" onClick={() => setShowNew(true)}>
          + New Schedule
        </button>

        <div className="topbar-right">
          {children}
          <span className="user-chip" title={user.email}>
            <span className="avatar" aria-hidden="true">
              {displayName.charAt(0).toUpperCase()}
            </span>
            <span className="user-name">{displayName}</span>
          </span>
          <button type="button" className="btn btn-outline btn-logout" onClick={logout}>
            Log out
          </button>
        </div>
      </header>

      {error && (
        <div className="banner-error" role="alert">
          <span>{error}</span>
          <span className="banner-actions">
            <button type="button" className="link-button" onClick={reload}>
              Retry
            </button>
            <button type="button" className="link-button" onClick={clearError}>
              Dismiss
            </button>
          </span>
        </div>
      )}

      {showNew && <NewScheduleDialog onClose={() => setShowNew(false)} />}
    </>
  )
}
