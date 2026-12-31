import { useEffect, useRef, useState } from 'react'
import BlockExtras from './BlockExtras'
import { usePomodoro } from '../context/PomodoroContext'
import { useBlockExtras } from '../hooks/useBlockExtras'
import { useDialogFocus } from '../hooks/useDialogFocus'
import {
  DAYS,
  END_HOUR,
  PRIORITIES,
  START_HOUR,
  SWATCHES,
  SWATCH_NAMES,
  TYPES,
  blockDuration,
  isQuickBlock,
  minutesToInput,
  safeColor,
  toInputTime,
  toMinutes,
  typeInfo,
} from '../lib/blockUtils'

const MIN_TIME = minutesToInput(START_HOUR * 60) // "07:00"
const MAX_TIME = minutesToInput(END_HOUR * 60) // "22:00"
const MAX_OVERNIGHT_MINUTES = 12 * 60 // guard against accidental reversed daytime times

// Add / edit / delete one time block.
//   block    -> the block being edited, or null to add a new one
//   defaults -> { day, start, end } used for a new block (from the slot the user clicked)
//   onSave(payload) must return a promise; onDelete() is only used when editing.
export default function BlockDialog({ block, defaults = { day: 'MON', start: '09:00', end: '10:00' }, onSave, onDelete, onReschedule, onClose }) {
  const editing = Boolean(block)

  const initType = typeInfo(block?.blockType ?? defaults.type).key
  const initCode = block?.courseCode ?? ''
  const initTitle = block?.title ?? ''
  const initDay = block?.dayOfWeek ?? defaults.day
  const initStart = block ? toInputTime(block.startTime) : defaults.start
  const initEnd = block ? toInputTime(block.endTime) : defaults.end
  const initRoom = block?.roomLocation ?? ''
  const initPriority = block?.priorityLevel ?? 'MED'
  const initColor = safeColor(block?.colorHex, block?.blockType ?? defaults.type)

  const [type, setType] = useState(initType)
  const [code, setCode] = useState(initCode)
  const [title, setTitle] = useState(initTitle)
  const [day, setDay] = useState(initDay)
  const [start, setStart] = useState(initStart)
  const [end, setEnd] = useState(initEnd)
  const [room, setRoom] = useState(initRoom)
  const [priority, setPriority] = useState(initPriority)
  const [color, setColor] = useState(initColor)
  const [colorPicked, setColorPicked] = useState(Boolean(block?.colorHex)) // stop auto-changing color once the user chose one
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [confirmDiscard, setConfirmDiscard] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [extrasRetryOnly, setExtrasRetryOnly] = useState(false)
  const firstRef = useRef(null)
  const dialogRef = useRef(null)
  const savedBlockIdRef = useRef(block?.blockID ?? null)
  const extras = useBlockExtras(block?.blockID)
  const { startSession, startLiteSession } = usePomodoro()
  useDialogFocus(dialogRef)

  const fieldsDirty =
    type !== initType ||
    code !== initCode ||
    title !== initTitle ||
    day !== initDay ||
    start !== initStart ||
    end !== initEnd ||
    room !== initRoom ||
    priority !== initPriority ||
    color.toLowerCase() !== initColor.toLowerCase()

  const isDirty = fieldsDirty || extras.dirty

  function requestClose() {
    if (busy) return
    if (isDirty) {
      setConfirmDiscard(true)
      return
    }
    onClose()
  }

  useEffect(() => {
    firstRef.current?.focus()
  }, [])

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === 'Escape') {
        if (busy) return
        if (confirmDiscard) {
          setConfirmDiscard(false)
        } else if (isDirty) {
          setConfirmDiscard(true)
        } else {
          onClose()
        }
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [busy, confirmDiscard, isDirty, onClose])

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
      return setError('Class times must be between 7:00 AM and 10:00 PM.')
    }

    setBusy(true)
    setError('')
    try {
      let targetBlockId = savedBlockIdRef.current
      if (!extrasRetryOnly) {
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
        targetBlockId = saved?.blockID ?? block?.blockID ?? targetBlockId
        savedBlockIdRef.current = targetBlockId
      }
      try {
        await extras.save(targetBlockId)
        setExtrasRetryOnly(false)
        onClose()
      } catch (err) {
        setExtrasRetryOnly(true)
        setError(`Block saved, but checklist/reminders could not be saved: ${err.message}. Try saving again to retry.`)
        setBusy(false)
      }
    } catch (err) {
      setError(err.message)
      setBusy(false)
    }
  }

  async function handleLaunchPomodoro(lite = false) {
    if (busy || !block?.blockID) return
    if (extras.dirty) {
      setBusy(true)
      setError('')
      try {
        await extras.save(block.blockID)
      } catch (err) {
        setError(`Could not save checklist/reminders before starting: ${err.message}`)
        setBusy(false)
        return
      }
    }
    if (lite) {
      startLiteSession(block)
    } else {
      startSession(block)
    }
    onClose()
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
        if (e.target === e.currentTarget) requestClose()
      }}
    >
      <form
        ref={dialogRef}
        className="dialog dialog-scroll"
        role="dialog"
        aria-modal="true"
        aria-labelledby="block-dialog-title"
        onSubmit={handleSubmit}
        noValidate
      >
        <div className="dialog-header">
          <h2 id="block-dialog-title">{editing ? 'Edit Block' : 'Add Block'}</h2>
          <button type="button" className="icon-button" aria-label="Close" onClick={requestClose}>
            &times;
          </button>
        </div>

        {extrasRetryOnly && (
          <p className="muted form-hint">
            Block already saved — retry below to finish saving checklist items and reminders.
          </p>
        )}

        <fieldset disabled={extrasRetryOnly} style={{ border: 0, padding: 0, margin: 0, display: 'contents' }}>

        <div className="field">
          <span>Type</span>
          <div className="segmented" role="group" aria-label="Block type">
            {TYPES.map((t) => (
              <button
                key={t.key}
                type="button"
                className={type === t.key ? 'active' : ''}
                aria-pressed={type === t.key}
                onClick={() => pickType(t.key)}
              >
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
          <p className="muted form-hint">
            {end === '00:00'
              ? 'Ends at midnight (12:00 AM).'
              : blockDuration(toMinutes(start), toMinutes(end)) > MAX_OVERNIGHT_MINUTES
                ? 'Overnight blocks cannot exceed 12 hours — check if start and end are swapped.'
                : 'Crosses midnight — ends the next day.'}
          </p>
        )}

        {!isClass &&
          start &&
          end &&
          start !== end &&
          blockDuration(toMinutes(start), toMinutes(end)) <= MAX_OVERNIGHT_MINUTES &&
          isQuickBlock({ blockType: type, startTime: start, endTime: end }) && (
            <p className="muted form-hint">
              Will appear in the Quick strip above the grid (30 min or less, or outside 7 AM–10 PM).
            </p>
          )}

        <label className="field">
          <span>Room / Location (optional)</span>
          <input type="text" maxLength={100} placeholder="e.g. NGE 204" value={room} onChange={(e) => setRoom(e.target.value)} />
        </label>

        <div className="field">
          <span>Priority</span>
          <div className="segmented" role="group" aria-label="Priority">
            {PRIORITIES.map((p) => (
              <button
                key={p}
                type="button"
                className={priority === p ? 'active' : ''}
                aria-pressed={priority === p}
                onClick={() => setPriority(p)}
              >
                {p}
              </button>
            ))}
          </div>
        </div>

        <div className="field">
          <span>Color</span>
          <div className="swatches">
            {SWATCHES.map((c) => {
              const name = SWATCH_NAMES[c.toUpperCase()] ?? c
              return (
                <button
                  key={c}
                  type="button"
                  className={`swatch${color.toLowerCase() === c.toLowerCase() ? ' selected' : ''}`}
                  style={{ background: c }}
                  title={name}
                  aria-label={`Color ${name}`}
                  aria-pressed={color.toLowerCase() === c.toLowerCase()}
                  onClick={() => {
                    setColor(c)
                    setColorPicked(true)
                  }}
                />
              )
            })}
          </div>
        </div>
        </fieldset>
        <BlockExtras extras={extras} />
        {error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}

        {confirmDiscard ? (
          <div className="dialog-footer" role="alert">
            <span className="confirm-text">
              {extrasRetryOnly
                ? 'Block is saved — discard unsaved checklist/reminder changes?'
                : 'Discard unsaved changes?'}
            </span>
            <button type="button" className="btn btn-ghost" onClick={() => setConfirmDiscard(false)}>
              Keep editing
            </button>
            <button type="button" className="btn btn-danger" onClick={onClose}>
              Discard
            </button>
          </div>
        ) : confirmDelete ? (
          <div className="dialog-footer">
            <span className="confirm-text">Delete this recurring block?</span>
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
                {isDirty && (
                  <p className="muted form-hint">
                    {fieldsDirty
                      ? 'Save or discard your changes before starting a session or rescheduling.'
                      : 'Save or discard checklist/reminder changes before rescheduling.'}
                  </p>
                )}
                <div className="block-pomo-actions">
                  <button
                    type="button"
                    className="btn btn-outline btn-block-pomo"
                    disabled={busy || fieldsDirty}
                    onClick={() => handleLaunchPomodoro(false)}
                  >
                    Start Pomodoro
                  </button>
                  <button
                    type="button"
                    className="btn btn-outline btn-block-lite"
                    disabled={busy || fieldsDirty}
                    onClick={() => handleLaunchPomodoro(true)}
                  >
                    Lite Mode (20m)
                  </button>
                </div>
                {onReschedule && (
                  <button
                    type="button"
                    className="btn btn-outline btn-block-reschedule"
                    disabled={busy || isDirty}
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
              <button type="button" className="btn btn-ghost" onClick={requestClose}>
                Cancel
              </button>
              <button type="submit" className="btn btn-primary" disabled={busy}>
                {busy ? 'Saving...' : extrasRetryOnly ? 'Retry saving items' : editing ? 'Save Changes' : 'Add Block'}
              </button>
            </div>
          </>
        )}
      </form>
    </div>
  )
}
