import { useEffect, useMemo, useRef, useState } from 'react'
import { useDialogFocus } from '../hooks/useDialogFocus'
import { getRecoverySlots } from '../api/blocks'
import { DAYS, formatTime, minutesToInput, toInputTime, toMinutes } from '../lib/blockUtils'

function getCurrentDayAndTime() {
  const now = new Date()
  // JS getDay(): 0=SUN..6=SAT -> DAYS index: 0=MON..6=SUN
  const dayIndex = (now.getDay() + 6) % 7
  const hh = String(now.getHours()).padStart(2, '0')
  const mm = String(now.getMinutes()).padStart(2, '0')
  return { fromDay: DAYS[dayIndex].key, fromTime: `${hh}:${mm}` }
}

function dayLongName(dayKey) {
  return DAYS.find((d) => d.key === dayKey)?.long ?? dayKey
}

function formatSlotRange(slot) {
  const start = toMinutes(slot.startTime)
  const end = toMinutes(slot.endTime)
  if (Number.isNaN(start) || Number.isNaN(end)) return `${slot.startTime} – ${slot.endTime}`
  return `${formatTime(start)} – ${formatTime(end)}`
}

function blockLabel(b) {
  return b?.courseCode || b?.title || 'another block'
}

// Displays conflict-free weekly slots to move a missed STUDY block into,
// plus a custom day & time picker that blocks overlaps with existing schedule blocks.
export default function RecoveryDialog({ block, blocks = [], onMove, onClose }) {
  const [selectedDay, setSelectedDay] = useState('ANY') // 'ANY' | 'MON'..'SUN'
  const [slots, setSlots] = useState([])
  const [loading, setLoading] = useState(true)
  const [movingKey, setMovingKey] = useState(null)
  const [error, setError] = useState('')

  // Custom time picker state (keeps the block's original duration so isQuickBlock() is never triggered)
  const [customDay, setCustomDay] = useState(() => block?.dayOfWeek ?? getCurrentDayAndTime().fromDay)
  const [customStart, setCustomStart] = useState(() => (block?.startTime ? toInputTime(block.startTime) : '09:00'))

  const durationMin = useMemo(() => {
    const s = toMinutes(block?.startTime)
    const e = toMinutes(block?.endTime)
    if (Number.isNaN(s) || Number.isNaN(e)) return 60
    const diff = e > s ? e - s : e + 24 * 60 - s
    return diff > 0 ? diff : 60
  }, [block?.startTime, block?.endTime])

  // Real-time overlap validation against every other block on `customDay` (CLASS, STUDY, PERS, PERSONAL).
  const customCheck = useMemo(() => {
    const startMin = toMinutes(customStart)
    if (!customStart || Number.isNaN(startMin)) {
      return { valid: false, startMin: null, endMin: null, message: 'Pick a valid start time.' }
    }
    const endMin = startMin + durationMin
    if (endMin > 24 * 60) {
      return {
        valid: false,
        startMin: null,
        endMin: null,
        message: 'This slot goes past midnight. Pick an earlier start time.',
      }
    }

    const isSameSlot =
      customDay === block?.dayOfWeek && startMin === toMinutes(block?.startTime)

    const customDayIdx = DAYS.findIndex(
      (d) => d.key === String(customDay).toUpperCase(),
    )
    const prevDayKey = customDayIdx >= 0 ? DAYS[(customDayIdx + 6) % 7].key : null

    const conflict = blocks.find((b) => {
      if (!b || b.blockID === block?.blockID) return false
      const otherDay = String(b.dayOfWeek).toUpperCase()
      const targetDay = String(customDay).toUpperCase()
      const otherStart = toMinutes(b.startTime)
      const rawEnd = toMinutes(b.endTime)
      if (Number.isNaN(otherStart) || Number.isNaN(rawEnd)) return false
      if (otherDay === targetDay) {
        const otherEnd = rawEnd > otherStart ? rawEnd : rawEnd + 24 * 60
        return startMin < otherEnd && endMin > otherStart
      }
      if (prevDayKey && otherDay === prevDayKey && rawEnd <= otherStart && rawEnd > 0) {
        return startMin < rawEnd && endMin > 0
      }
      return false
    })

    if (conflict) {
      const cStart = toMinutes(conflict.startTime)
      const cEnd = toMinutes(conflict.endTime)
      const cRange =
        !Number.isNaN(cStart) && !Number.isNaN(cEnd)
          ? `${formatTime(cStart)} – ${formatTime(cEnd)}`
          : `${conflict.startTime} – ${conflict.endTime}`
      return {
        valid: false,
        endMin,
        message: `Overlaps with ${blockLabel(conflict)} (${cRange}). Pick another time.`,
      }
    }

    if (isSameSlot) {
      return {
        valid: false,
        endMin,
        message: 'This is already the block’s current time.',
      }
    }

    return { valid: true, endMin, message: '' }
  }, [blocks, block?.blockID, block?.dayOfWeek, block?.startTime, customDay, customStart, durationMin])

  const dialogRef = useRef(null)
  useDialogFocus(dialogRef)

  useEffect(() => {
    const onKeyDown = (e) => {
      if (e.key === 'Escape') onClose()
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [onClose])

  function handleSelectDay(day) {
    if (day === selectedDay) return
    setSelectedDay(day)
    setLoading(true)
    setError('')
    if (day !== 'ANY') {
      setCustomDay(day)
    }
  }

  useEffect(() => {
    if (!block?.blockID) return undefined
    let cancelled = false

    const isSpecificDay = selectedDay !== 'ANY'
    const { fromDay, fromTime } = isSpecificDay
      ? { fromDay: selectedDay, fromTime: null }
      : getCurrentDayAndTime()

    getRecoverySlots(block.blockID, fromDay, fromTime, isSpecificDay)
      .then((list) => {
        if (cancelled) return
        setSlots(Array.isArray(list) ? list : [])
        setLoading(false)
      })
      .catch((err) => {
        if (cancelled) return
        setError(err.message || 'Could not load recovery slots.')
        setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [block?.blockID, selectedDay])

  async function handleSelect(slot, key) {
    setMovingKey(key)
    setError('')
    try {
      await onMove({
        dayOfWeek: slot.dayOfWeek,
        startTime: slot.startTime,
        endTime: slot.endTime,
      })
      onClose()
    } catch (err) {
      setError(err.message || 'Could not move block.')
      setMovingKey(null)
    }
  }

  async function handleCustomSubmit(e) {
    e.preventDefault()
    const startMin = toMinutes(customStart)
    if (!customCheck.valid || Number.isNaN(startMin) || customCheck.endMin === null) return
    const endTime = customCheck.endMin === 24 * 60 ? '00:00:00' : `${minutesToInput(customCheck.endMin)}:00`
    await handleSelect(
      {
        dayOfWeek: customDay,
        startTime: `${minutesToInput(startMin)}:00`,
        endTime,
      },
      'custom',
    )
  }

  return (
    <div
      className="dialog-backdrop"
      onMouseDown={(e) => {
        if (e.target === e.currentTarget) onClose()
      }}
    >
      <div ref={dialogRef} className="dialog dialog-scroll" role="dialog" aria-modal="true" aria-labelledby="recovery-dialog-title">
        <div className="dialog-header">
          <h2 id="recovery-dialog-title">Reschedule Block</h2>
          <button type="button" className="icon-button" aria-label="Close" onClick={onClose}>
            &times;
          </button>
        </div>

        <p className="recovery-intro">
          Pick a new conflict-free slot for <strong>{block?.title || block?.courseCode || 'this study block'}</strong>.
          This updates your weekly schedule and resets its reminders automatically.
        </p>

        <div className="recovery-days" role="group" aria-label="Filter recovery slots by day">
          <button
            type="button"
            className={selectedDay === 'ANY' ? 'active' : ''}
            aria-pressed={selectedDay === 'ANY'}
            onClick={() => handleSelectDay('ANY')}
          >
            Any
          </button>
          {DAYS.map((d) => (
            <button
              key={d.key}
              type="button"
              className={selectedDay === d.key ? 'active' : ''}
              aria-pressed={selectedDay === d.key}
              onClick={() => handleSelectDay(d.key)}
            >
              {d.short}
            </button>
          ))}
        </div>

        {loading && <p className="muted">Finding open slots...</p>}

        {!loading && error && (
          <p className="form-error" role="alert">
            {error}
          </p>
        )}

        {!loading && !error && slots.length === 0 && (
          <p className="grid-hint">
            {selectedDay === 'ANY'
              ? 'No conflict-free slots found in the next 7 days. Try freeing up space or shortening this block.'
              : `No open slots fit this block on ${dayLongName(selectedDay)}. Try another day.`}
          </p>
        )}

        {!loading && slots.length > 0 && (
          <div className="recovery-list">
            {slots.map((slot) => {
              const key = `${slot.dayOfWeek}-${slot.startTime}-${slot.endTime}`
              return (
                <button
                  key={key}
                  type="button"
                  className="recovery-option"
                  disabled={movingKey !== null}
                  onClick={() => handleSelect(slot, key)}
                >
                  <span className="recovery-option-main">
                    Move weekly block to {dayLongName(slot.dayOfWeek)}, {formatSlotRange(slot)}
                  </span>
                  <span className="recovery-option-sub">
                    {movingKey === key ? 'Moving...' : 'Reminders will update automatically'}
                  </span>
                </button>
              )
            })}
          </div>
        )}

        <form className="recovery-custom" onSubmit={handleCustomSubmit} noValidate>
          <div className="recovery-custom-head">Or choose your own time</div>
          <div className="field-row">
            <label className="field">
              <span>Day</span>
              <select value={customDay} onChange={(e) => setCustomDay(e.target.value)}>
                {DAYS.map((d) => (
                  <option key={d.key} value={d.key}>
                    {d.long}
                  </option>
                ))}
              </select>
            </label>
            <label className="field">
              <span>Start Time</span>
              <input
                type="time"
                step={900}
                value={customStart}
                onChange={(e) => setCustomStart(e.target.value)}
              />
            </label>
          </div>
          {customCheck.endMin !== null && (
            <p className="muted recovery-end-note">
              Ends at{' '}
              <strong>
                {customCheck.endMin === 24 * 60 ? '12:00 AM' : formatTime(customCheck.endMin)}
              </strong>{' '}
              ({durationMin} min kept intact)
            </p>
          )}
          {customCheck.message && (
            <p className="form-error recovery-conflict" role="alert">
              {customCheck.message}
            </p>
          )}
          {customCheck.valid && (
            <p className="recovery-available" role="status">
              Open slot — no conflicts
            </p>
          )}
          <button
            type="submit"
            className="btn btn-primary"
            disabled={!customCheck.valid || movingKey !== null}
          >
            {movingKey === 'custom'
              ? 'Moving...'
              : `Move to ${dayLongName(customDay)} ${customStart ? formatTime(toMinutes(customStart)) : ''}`}
          </button>
        </form>

        <div className="dialog-footer">
          <button type="button" className="btn btn-ghost" onClick={onClose}>
            Cancel
          </button>
        </div>
      </div>
    </div>
  )
}
