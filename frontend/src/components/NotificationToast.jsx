import '../notifications.css'
import '../alarm.css'
import { useNotifications } from '../context/NotificationContext'
import { usePomodoro } from '../context/PomodoroContext'
import { normalizeBlockType, typeInfo } from '../lib/blockUtils'

function BellIcon() {
  return (
    <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
      <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9" />
      <path d="M13.73 21a2 2 0 0 1-3.46 0" />
    </svg>
  )
}

export default function NotificationToast() {
  const { toasts, dismissToast, snoozeToast, maxSnoozes } = useNotifications()
  const { startSession } = usePomodoro()

  if (!toasts.length) return null

  return (
    <div className="toast-stack" aria-label="Reminder notifications">
      {toasts.map((toast) => {
        if (toast.sticky) {
          const snoozesLeft = Math.max(0, maxSnoozes - (toast.snoozeCount ?? 0))
          return (
            <div key={toast.id} className="toast-card toast-sticky" role="alert">
              <div className="toast-sticky-top">
                <span className="toast-icon" aria-hidden="true">
                  <BellIcon />
                </span>
                <div className="toast-body">
                  <div className="toast-sticky-head">
                    {toast.blockType && (
                      <span className="toast-type-tag">{typeInfo(toast.blockType).label}</span>
                    )}
                    <span className="toast-title">{toast.title}</span>
                  </div>
                  <span className="toast-text">{toast.body}</span>
                </div>
              </div>
              <div className="toast-actions">
                <button
                  type="button"
                  className="toast-btn-stop"
                  onClick={() => dismissToast(toast.id)}
                >
                  Stop
                </button>
                {snoozesLeft > 0 ? (
                  <button
                    type="button"
                    className="toast-btn-snooze"
                    onClick={() => snoozeToast(toast.id)}
                  >
                    Snooze 5 min ({snoozesLeft} left)
                  </button>
                ) : (
                  <span className="toast-snooze-limit">Max snoozes reached</span>
                )}
                {normalizeBlockType(toast.blockType) === 'STUDY' && toast.anchor !== 'END' && (
                  <button
                    type="button"
                    className="toast-btn-snooze"
                    onClick={() => {
                      startSession({
                        blockID: toast.blockId,
                        title: toast.title,
                        startTime: toast.startTime,
                        endTime: toast.endTime,
                        dayOfWeek: toast.dayOfWeek,
                      })
                      dismissToast(toast.id)
                    }}
                  >
                    Start Pomodoro
                  </button>
                )}
              </div>
            </div>
          )
        }

        return (
          <div key={toast.id} className="toast-card" role="status" aria-live="polite">
            <span className="toast-icon" aria-hidden="true">
              <BellIcon />
            </span>
            <div className="toast-body">
              <span className="toast-title">{toast.title}</span>
              <span className="toast-text">{toast.body}</span>
            </div>
            <button
              type="button"
              className="toast-dismiss"
              onClick={() => dismissToast(toast.id)}
            >
              Dismiss
            </button>
          </div>
        )
      })}
    </div>
  )
}
