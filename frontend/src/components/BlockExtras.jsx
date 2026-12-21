import { useState } from 'react'
import '../extras.css'
import { useNotifications } from '../context/NotificationContext'

const OFFSETS = [0, 5, 10, 15, 30, 60, 120, 1440]

function offsetLabel(m, anchor = 'START') {
  if (m === 0) return anchor === 'END' ? 'At end' : 'At start'
  if (m >= 1440 && m % 1440 === 0) return `${m / 1440} day${m > 1440 ? 's' : ''}`
  if (m >= 60 && m % 60 === 0) return `${m / 60} hour${m > 60 ? 's' : ''}`
  return `${m} min`
}

export default function BlockExtras({ extras }) {
  const { notes, reminders, loading, error } = extras
  const { alertsActive, permission, openDialog } = useNotifications()
  const [draft, setDraft] = useState('')

  function commit() {
    if (!draft.trim()) return
    extras.addNote(draft.trim())
    setDraft('')
  }

  return (
    <>
      <div className="ex-group">
        <span className="ex-title">Block Notes &amp; Checklist</span>
        {loading && <p className="ex-note">Loading...</p>}
        {error && <p className="ex-note">Could not load notes: {error}</p>}
        <ul className="ex-list">
          {notes.map((n) => (
            <li className="ex-item" key={n.key}>
              <label>
                <input type="checkbox" checked={n.completed} onChange={() => extras.toggleNote(n.key)} />
                <span className={n.completed ? 'done' : ''}>{n.content}</span>
              </label>
              <button type="button" className="ex-x" aria-label={`Remove ${n.content}`} onClick={() => extras.removeNote(n.key)}>
                &times;
              </button>
            </li>
          ))}
        </ul>
        <div className="ex-add">
          <input
            className="ex-input"
            placeholder="+ Add item"
            aria-label="Add checklist item"
            value={draft}
            onChange={(e) => setDraft(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === 'Enter') {
                e.preventDefault() // don't submit the whole dialog
                commit()
              }
            }}
          />
          <button type="button" className="btn btn-outline" onClick={commit}>Add</button>
        </div>
      </div>

      <div className="ex-group">
        <span className="ex-title">Reminders</span>
        <p className="ex-note">Start and end alarms ring automatically for every block. Add optional early reminders below.</p>
        {reminders.map((r) => (
          <div className="ex-row" key={r.key}>
            <select className="ex-select" aria-label="Reminder time" value={r.offsetMinutes}
              onChange={(e) => extras.setOffset(r.key, Number(e.target.value))}>
              {[...new Set([...OFFSETS, r.offsetMinutes])].sort((a, b) => a - b).map((m) => (
                <option key={m} value={m}>{offsetLabel(m, r.anchor)}</option>
              ))}
            </select>
            <select
              className="ex-select ex-select-anchor"
              aria-label="Reminder anchor"
              value={r.anchor || 'START'}
              onChange={(e) => extras.setAnchor(r.key, e.target.value)}
            >
              <option value="START">{r.offsetMinutes === 0 ? 'When it starts' : 'Before start'}</option>
              <option value="END">{r.offsetMinutes === 0 ? 'When it ends' : 'Before end'}</option>
            </select>
            {r.sent && <span className="ex-sent">sent</span>}
            <button type="button" className="ex-x" aria-label="Remove reminder" onClick={() => extras.removeReminder(r.key)}>
              &times;
            </button>
          </div>
        ))}
        <button type="button" className="ex-link" onClick={extras.addReminder}>+ Add reminder</button>
        {reminders.length > 0 && !alertsActive && (
          <div className="ex-alert-prompt">
            <span>
              {permission === 'denied'
                ? 'Browser alerts are blocked — unblock them to receive reminders.'
                : permission === 'ios-install-required'
                  ? 'Add StudyFlow to your Home Screen to get iOS reminder alerts.'
                  : 'Alerts are currently off on this device.'}
            </span>
            <button type="button" className="link-button" onClick={openDialog}>
              Enable alerts
            </button>
          </div>
        )}
      </div>
    </>
  )
}