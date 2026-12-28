import { useEffect, useRef, useState } from 'react'
import BlockExtras from './BlockExtras'
import { usePomodoro } from '../context/PomodoroContext'
import { useBlockExtras } from '../hooks/useBlockExtras'
import {
  DAYS,
  END_HOUR,
  PRIORITIES,
  START_HOUR,
  SWATCHES,
  TYPES,
  blockDuration,
  minutesToInput,
  safeColor,
  toInputTime,
  toMinutes,
  typeInfo,
} from '../lib/blockUtils'

const MIN_TIME = minutesToInput(START_HOUR * 60) // "07:00"
const MAX_TIME = minutesToInput(END_HOUR * 60) // "21:00"
const MAX_OVERNIGHT_MINUTES = 12 * 60 // guard against accidental reversed daytime times

// Add / edit / delete one time block.
//   block    -> the block being edited, or null to add a new one
//   defaults -> { day, start, end } used for a new block (from the slot the user clicked)
//   onSave(payload) must return a promise; onDelete() is only used when editing.
export default function BlockDialog({ block, defaults = { day: 'MON', start: '09:00', end: '10:00' }, onSave, onDelete, onReschedule, onClose }) {
  const editing = Boolean(block)

  const [type, setType] = useState(typeInfo(block?.blockType ?? defaults.type).key)
  const [code, setCode] = useState(block?.courseCode ?? '')
  const [title, setTitle] = useState(block?.title ?? '')
  const [day, setDay] = useState(block?.dayOfWeek ?? defaults.day)
  const [start, setStart] = useState(block ? toInputTime(block.startTime) : defaults.start)
  const [end, setEnd] = useState(block ? toInputTime(block.endTime) : defaults.end)
  const [room, setRoom] = useState(block?.roomLocation ?? '')
  const [priority, setPriority] = useState(block?.priorityLevel ?? 'MED')
  const [color, setColor] = useState(safeColor(block?.colorHex, block?.blockType ?? defaults.type))
  const [colorPicked, setColorPicked] = useState(Boolean(block?.colorHex)) // stop auto-changing color once the user chose one
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const firstRef = useRef(null)
  const extras = useBlockExtras(block?.blockID)
  const { startSession, startLiteSession } = usePomodoro()

  useEffect(() => {
    firstRef.current?.focus()
    const onKeyDown = (e) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  const isClass = type === 'CLASS'

  function pickType(key) {
    setType(key)
    setError('')
    if (!colorPicked) setColor(typeInfo(key).color) // each category keeps its own default color
  }

  async function handleSubmit(e) {
    e.preventDefault()
    if (!title.trim() && !code.trim()) return setError('Please enter a title or course code.')
    if (!start || !end) return setError('Please set a start and end time.')
    if (end === start) return setError('End time must be different from start time.')
    if (isClass && end < start) return setError('End time must be after the start time.')
    if (!isClass && end < start && blockDuration(toMinutes(start), toMinutes(end)) > MAX_OVERNIGHT_MINUTES) {
      return setError('Overnight blocks cannot exceed 12 hours. Did you swap start and end time?')
    }
    if (isClass && (start < MIN_TIME || end > MAX_TIME)) {
      return setError('Class times must be between 7:00 AM and 9:00 PM.')
    }

    setBusy(true)
    setError('')
        try {
      const saved = await onSave({
        blockType: type,
        courseCode: type === 'CLASS' ? code.trim() : '',
        title: title.trim(),
        dayOfWeek: day,
        startTime: `${start}:00`,
        endTime: `${end}:00`,
        roomLocation: room.trim(),
        priorityLevel: priority,
        colorHex: color,
        verified: true, // typed in by hand, so no AI verification is needed
      })
      try {
        await extras.save(saved?.blockID ?? block?.blockID)
      } catch (err) {
        window.alert(`Block saved, but the checklist/reminders could not be saved: ${err.message}`)
      }
      onClose()
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }

  async function handleDelete() {
    setBusy(true)
    setError('')
    try {
      await onDelete()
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
        className="dialog dialog-scroll"
        role="dialog"
        aria-modal="true"
        aria-labelledby="block-dialog-title"
        onSubmit={handleSubmit}
        noValidate
      >
        <div className="dialog-header">
          <h2 id="block-dialog-title">{editing ? 'Edit Block' : 'Add Block'}</h2>
          <button type="button" className="icon-button" aria-label="Close" onClick={onClose}>
            &times;
          </button>
        </div>

        <div className="field">
          <span>Type</span>
          <div className="segmented">
            {TYPES.map((t) => (
              <button key={t.key} type="button" className={type === t.key ? 'active' : ''} onClick={() => pickType(t.key)}>
                {t.label}
              </button>
            ))}
          </div>
        </div>

        {type === 'CLASS' && (
          <label className="field">
            <span>Course Code</span>
            <input
              ref={firstRef}
              type="text"
              maxLength={20}
              placeholder="e.g. CSIT335"
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
          </label>
        )}

        <label className="field">
          <span>Title</span>
          <input
            ref={type === 'CLASS' ? undefined : firstRef}
            type="text"
            maxLength={100}
            placeholder={
              type === 'CLASS'
                ? 'e.g. Database Systems'
                : type === 'PERSONAL'
                  ? 'e.g. Gym, Errands, or BB Time'
                  : 'e.g. Review for finals'
            }
            value={title}
            onChange={(e) => setTitle(e.target.value)}
          />
        </label>

        <label className="field">
          <span>Day</span>
          <select value={day} onChange={(e) => setDay(e.target.value)}>
            {DAYS.map((d) => (
              <option key={d.key} value={d.key}>
                {d.long}
              </option>
            ))}
          </select>
        </label>

        <div className="field-row">
          <label className="field">
            <span>Start</span>
            <input
              type="time"
              step={isClass ? 900 : 60}
              min={isClass ? MIN_TIME : undefined}
              max={isClass ? MAX_TIME : undefined}
              value={start}
              onChange={(e) => setStart(e.target.value)}
            />
          </label>
          <label className="field">
            <span>End</span>
            <input
              type="time"
              step={isClass ? 900 : 60}
              min={isClass ? MIN_TIME : undefined}
              max={isClass ? MAX_TIME : undefined}
              value={end}
              onChange={(e) => setEnd(e.target.value)}
            />
          </label>
        </div>

        {!isClass && start && end && end < start && (
          <p className="muted" style={{ marginTop: '-6px', fontSize: '0.85rem' }}>
            {end === '00:00'
              ? 'Ends at midnight (12:00 AM).'
              : blockDuration(toMinutes(start), toMinutes(end)) > MAX_OVERNIGHT_MINUTES
                ? 'Overnight blocks cannot exceed 12 hours — check if start and end are swapped.'
                : 'Crosses midnight — ends the next day.'}
          </p>
        )}

        <label className="field">
          <span>Room / Location (optional)</span>
          <input type="text" maxLength={100} placeholder="e.g. NGE 204" value={room} onChange={(e) => setRoom(e.target.value)} />
        </label>

        <div className="field">
          <span>Priority</span>
          <div className="segmented">
            {PRIORITIES.map((p) => (
              <button key={p} type="button" className={priority === p ? 'active' : ''} onClick={() => setPriority(p)}>
                {p}
              </button>
            ))}
          </div>
        </div>

        <div className="field">
          <span>Color</span>
          <div className="swatches">
            {SWATCHES.map((c) => (
              <button
                key={c}
                type="button"
                className={`swatch${color.toLowerCase() === c.toLowerCase() ? ' selected' : ''}`}
                style={{ background: c }}
                aria-label={`Color ${c}`}
                aria-pressed={color.toLowerCase() === c.toLowerCase()}
                onClick={() => {
                  setColor(c)
                  setColorPicked(true)
                }}
              />
            ))}
          </div>
        </div>
              <BlockExtras extras={extras} />
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}

        {confirmDelete ? (
          <div className="dialog-footer">
            <span className="confirm-text">Delete this block?</span>
            <button type="button" className="btn btn-ghost" disabled={busy} onClick={() => setConfirmDelete(false)}>
              No
            </button>
            <button type="button" className="btn btn-danger" disabled={busy} onClick={handleDelete}>
              {busy ? 'Deleting...' : 'Yes, delete'}
            </button>
          </div>
        ) : (
          <>
            {editing && type === 'STUDY' && (
              <>
                <div className="block-pomo-actions">
                  <button
                    type="button"
                    className="btn btn-outline btn-block-pomo"
                    disabled={busy}
                    onClick={() => {
                      startSession(block)
                      onClose()
                    }}
                  >
                    Start Pomodoro
                  </button>
                  <button
                    type="button"
                    className="btn btn-outline btn-block-lite"
                    disabled={busy}
                    onClick={() => {
                      startLiteSession(block)
                      onClose()
                    }}
                  >
                    Lite Mode (20m)
                  </button>
                </div>
                {onReschedule && (
                  <button
                    type="button"
                    className="btn btn-outline btn-block-reschedule"
                    disabled={busy}
                    onClick={() => {
                      onReschedule(block)
                      onClose()
                    }}
                  >
                    Missed / Reschedule
                  </button>
                )}
              </>
            )}
            <div className="dialog-footer">
              {editing && (
                <button type="button" className="btn btn-outline btn-delete" disabled={busy} onClick={() => setConfirmDelete(true)}>
                  Delete
                </button>
              )}
              <button type="button" className="btn btn-ghost" onClick={onClose}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={busy}>
                {busy ? 'Saving...' : editing ? 'Save Changes' : 'Add Block'}
              </button>
            </div>
          </>
        )}
      </form>
    </div>
  )
}
