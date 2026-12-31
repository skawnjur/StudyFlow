import { useEffect, useRef, useState } from 'react'
import { useSchedules } from '../context/ScheduleContext'
import { useDialogFocus } from '../hooks/useDialogFocus'

// Small modal that asks for a schedule name, e.g. "1st Semester 2026" or "Finals Review".
export default function NewScheduleDialog({ onClose }) {
  const { createSchedule } = useSchedules()
  const [title, setTitle] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const inputRef = useRef(null)
  const dialogRef = useRef(null)
  useDialogFocus(dialogRef)

  useEffect(() => {
    inputRef.current?.focus()
    const onKeyDown = (e) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  async function handleSubmit(e) {
    e.preventDefault()
    const name = title.trim()
    if (!name) {
      setError('Please enter a schedule name.')
      return
    }
    setBusy(true)
    setError('')
    try {
      await createSchedule(name)
      onClose()
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }

  return (
    <div
      className="dialog-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <form
        ref={dialogRef}
        className="dialog"
        role="dialog"
        aria-modal="true"
        aria-labelledby="new-schedule-title"
        onSubmit={handleSubmit}
        noValidate
      >
        <div className="dialog-header">
          <h2 id="new-schedule-title">New Schedule</h2>
          <button type="button" className="icon-button" aria-label="Close" onClick={onClose}>
            &times;
          </button>
        </div>

        <label className="field">
          <span>Schedule Name</span>
          <input
            ref={inputRef}
            type="text"
            maxLength={100}
            placeholder="e.g. 1st Semester 2026"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>

        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}

        <div className="dialog-footer">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
          <button type="submit" className="btn btn-primary" disabled={busy}>
            {busy ? 'Creating...' : 'Create Schedule'}
          </button>
        </div>
      </form>
    </div>
  )
}
