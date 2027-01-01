import { useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { useSchedules } from '../context/ScheduleContext'
import { useNotifications } from '../context/NotificationContext'
import Logo from './Logo'
import ScheduleSwitcher from './ScheduleSwitcher'
import NewScheduleDialog from './NewScheduleDialog'
import LogoutConfirmDialog from './LogoutConfirmDialog'

// Top bar: logo, schedule switcher, "+ New Schedule", then any extra buttons passed as children
// (the Import Schedule button goes there), notification bell, user name, and Log out.
export default function TopNavbar({ theme = 'light', onToggleTheme, children }) {
  const { user } = useAuth()
  const { error, clearError, reload } = useSchedules()
  const { permission, pushSubscribed, vapidConfigured, openDialog } = useNotifications()
  const [showNew, setShowNew] = useState(false)
  const [showLogoutConfirm, setShowLogoutConfirm] = useState(false)

  const displayName = user.fullName || user.email
  const bellTone =
    permission === 'granted' && pushSubscribed
      ? 'is-on'
      : permission === 'denied'
        ? 'is-danger'
        : permission === 'ios-install-required' || permission === 'granted'
          ? 'is-warn'
          : 'is-off'

  const bellTitle =
    permission === 'granted' && pushSubscribed
      ? 'Reminder alerts: Alerts on'
      : permission === 'denied'
        ? 'Reminder alerts: Alerts blocked'
        : permission === 'ios-install-required'
          ? 'Reminder alerts: Install app required'
          : permission === 'granted' && vapidConfigured === false
            ? 'Reminder alerts: Tab alerts only'
            : permission === 'granted'
              ? 'Reminder alerts: Not subscribed'
              : 'Reminder alerts'

  return (
    <>
      <header className="topbar">
        <div className="brand">
          <Logo size={32} />
          <span>StudyFlow</span>
        </div>
        <span className="topbar-divider" aria-hidden="true" />
        <div className="topbar-schedule">
          <ScheduleSwitcher />
          <button
            type="button"
            className="btn btn-outline btn-new"
            aria-label="New schedule"
            onClick={() => setShowNew(true)}
          >
            <span className="btn-new-full">+ New Schedule</span>
            <span className="btn-new-short">+ New</span>
          </button>
        </div>

        <div className="topbar-right">
          {children}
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
          <button
            type="button"
            className="btn-bell"
            aria-label={bellTitle}
            title={bellTitle}
            onClick={openDialog}
          >
            <svg viewBox="0 0 24 24" width="18" height="18" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">
              <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
              <path d="M13.73 21a2 2 0 0 1-3.46 0" />
            </svg>
            <span className={`bell-dot ${bellTone}`} aria-hidden="true" />
          </button>
          <span className="user-chip" title={user.email}>
            <span className="avatar" aria-hidden="true">
              {displayName.charAt(0).toUpperCase()}
            </span>
            <span className="user-name">{displayName}</span>
          </span>
          <button
            type="button"
            className="btn btn-outline btn-logout"
            onClick={() => setShowLogoutConfirm(true)}
          >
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
      {showLogoutConfirm && <LogoutConfirmDialog onClose={() => setShowLogoutConfirm(false)} />}
    </>
  )
}
