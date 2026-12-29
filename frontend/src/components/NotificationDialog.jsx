import { useEffect, useRef, useState } from 'react'
import '../notifications.css'
import { useNotifications } from '../context/NotificationContext'
import { useDialogFocus } from '../hooks/useDialogFocus'

function getStatusInfo({ permission, pushSubscribed, vapidConfigured, capabilities }) {
  if (permission === 'granted' && pushSubscribed) {
    return {
      label: 'Enabled',
      tone: 'ok',
      description: 'Web Push and in-app reminder alerts are active for this device.',
    }
  }
  if (permission === 'granted' && vapidConfigured === false) {
    return {
      label: 'In-Tab Only',
      tone: 'warn',
      description:
        'Browser permission is granted, so reminders work while StudyFlow is open. Background Web Push is currently unavailable because server VAPID keys are not configured.',
    }
  }
  if (permission === 'granted') {
    return {
      label: 'Not Subscribed',
      tone: 'warn',
      description: 'Browser permission is granted, but this device is not subscribed to background Web Push yet.',
    }
  }
  if (permission === 'denied') {
    return {
      label: 'Blocked',
      tone: 'danger',
      description: 'Notifications are blocked in your browser settings for this site.',
    }
  }
  if (permission === 'ios-install-required') {
    return {
      label: 'Install Required',
      tone: 'warn',
      description: 'On iPhone and iPad, Safari requires installing StudyFlow to the Home Screen before enabling Web Push.',
    }
  }
  if (permission === 'unsupported') {
    return {
      label: 'Unavailable',
      tone: 'muted',
      description: !capabilities.isSecureContext
        ? 'Web Push notifications require a secure HTTPS connection (or localhost).'
        : capabilities.iosTooOld
          ? 'Web Push requires iOS 16.4 or newer.'
          : 'This browser does not support Web Push notifications.',
    }
  }
  return {
    label: 'Off',
    tone: 'muted',
    description: 'Enable alerts to receive class and study reminders before your scheduled blocks start.',
  }
}

export default function NotificationDialog() {
  const {
    capabilities,
    permission,
    pushSubscribed,
    vapidConfigured,
    soundEnabled,
    busy,
    dialogOpen,
    closeDialog,
    enableAlerts,
    disableAlerts,
    toggleSound,
    testSound,
    testPush,
  } = useNotifications()

  const [feedback, setFeedback] = useState(null) // { ok, message }
  const dialogRef = useRef(null)
  useDialogFocus(dialogRef, dialogOpen)

  useEffect(() => {
    if (!dialogOpen) return undefined
    const onKeyDown = (e) => {
      if (e.key === 'Escape') {
        e.stopPropagation()
        closeDialog()
      }
    }
    document.addEventListener('keydown', onKeyDown, true)
    return () => document.removeEventListener('keydown', onKeyDown, true)
  }, [dialogOpen, closeDialog])

  if (!dialogOpen) return null

  const status = getStatusInfo({ permission, pushSubscribed, vapidConfigured, capabilities })
  const isSubscribed = permission === 'granted' && pushSubscribed
  const isInTabOnly = permission === 'granted' && !pushSubscribed && vapidConfigured === false
  const canToggleAlerts =
    permission !== 'denied' &&
    permission !== 'unsupported' &&
    permission !== 'ios-install-required' &&
    !isInTabOnly

  async function handlePrimaryToggle() {
    setFeedback(null)
    const res = isSubscribed ? await disableAlerts() : await enableAlerts()
    setFeedback(res)
  }

  async function handleTestSound() {
    setFeedback(null)
    const res = await testSound()
    setFeedback(res)
  }

  async function handleTestPush() {
    setFeedback(null)
    const res = await testPush()
    setFeedback(res)
  }

  return (
    <div
      className="dialog-backdrop notif-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) closeDialog()
      }}
    >
      <div
        ref={dialogRef}
        className="dialog dialog-scroll"
        role="dialog"
        aria-modal="true"
        aria-labelledby="notif-dialog-title"
      >
        <div className="dialog-header">
          <h2 id="notif-dialog-title">Reminder Alerts</h2>
          <button type="button" className="icon-button" aria-label="Close" onClick={closeDialog}>
            &times;
          </button>
        </div>

        <div className="notif-status-card">
          <div className="notif-status-head">
            <span className="notif-status-label">Push Notification Status</span>
            <span className={`notif-badge notif-badge-${status.tone}`}>{status.label}</span>
          </div>
          <p className="notif-desc">{status.description}</p>
        </div>

        {permission === 'ios-install-required' && (
          <div className="notif-info-box">
            <strong>Add StudyFlow to your Home Screen (iOS 16.4+)</strong>
            <ol>
              <li>Tap the Safari <b>Share</b> button at the bottom of the screen.</li>
              <li>Scroll down and tap <b>Add to Home Screen</b>.</li>
              <li>Open <b>StudyFlow</b> from your Home Screen icon, then return here to enable alerts.</li>
            </ol>
          </div>
        )}

        {permission === 'denied' && (
          <div className="notif-info-box notif-info-warn">
            <strong>How to unblock notifications</strong>
            <ol>
              <li>Tap the lock or site-settings icon in your browser&apos;s address bar.</li>
              <li>Open <b>Permissions</b> or <b>Site Settings</b> and set <b>Notifications</b> to <b>Allow</b>.</li>
              <li>Reload StudyFlow and tap <b>Enable Alerts</b> again.</li>
            </ol>
          </div>
        )}

        {vapidConfigured === false && permission !== 'ios-install-required' && permission !== 'unsupported' && (
          <div className="notif-info-box notif-info-warn">
            <strong>Background Web Push not configured</strong>
            Server VAPID keys are missing, so background push testing is unavailable. Local sound and open-tab alerts still work.
          </div>
        )}

        <button
          type="button"
          className={`btn btn-lg ${isSubscribed ? 'btn-outline' : 'btn-primary'}`}
          disabled={!canToggleAlerts || busy}
          onClick={handlePrimaryToggle}
        >
          {busy
            ? 'Updating...'
            : isSubscribed
              ? 'Disable Alerts on This Device'
              : isInTabOnly
                ? 'In-Tab Alerts Active'
                : 'Enable Alerts'}
        </button>

        <div className="notif-row">
          <div className="notif-row-text">
            <span className="notif-row-title">Sound Alert</span>
            <span className="notif-row-sub">Play a soft chime when a reminder arrives while open</span>
          </div>
          <button
            type="button"
            role="switch"
            aria-checked={soundEnabled}
            aria-label="Toggle sound alert"
            className="notif-switch"
            onClick={() => toggleSound(!soundEnabled)}
          >
            <span className="notif-switch-thumb" aria-hidden="true" />
          </button>
        </div>

        <div className="notif-test-grid">
          <button type="button" className="btn btn-outline" disabled={busy} onClick={handleTestSound}>
            Test Sound
          </button>
          <button type="button" className="btn btn-outline" disabled={busy} onClick={handleTestPush}>
            Test Push Notification
          </button>
        </div>

        {feedback?.message && (
          <p
            className={`notif-feedback ${feedback.ok ? 'notif-feedback-ok' : 'notif-feedback-err'}`}
            role={feedback.ok ? 'status' : 'alert'}
          >
            {feedback.message}
          </p>
        )}

        <div className="dialog-footer">
          <button type="button" className="btn btn-ghost" onClick={closeDialog}>
            Done
          </button>
        </div>
      </div>
    </div>
  )
}
