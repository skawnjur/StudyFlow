import { useEffect, useRef, useState } from 'react'
import { useSchedules } from '../context/ScheduleContext'

// Dropdown in the top bar: shows the active schedule, lets the user switch or delete schedules.
export default function ScheduleSwitcher() {
  const { schedules, activeSchedule, loading, switchSchedule, deleteSchedule } = useSchedules()
  const [open, setOpen] = useState(false)
  const [confirmId, setConfirmId] = useState(null) // schedule currently asking "Delete?"
  const rootRef = useRef(null)
  const triggerRef = useRef(null)

  // close on outside click or Escape; move focus with ArrowUp/ArrowDown
  useEffect(() => {
    if (!open) return undefined
    const onPointerDown = (e) => {
      if (rootRef.current && !rootRef.current.contains(e.target)) setOpen(false)
    }
    const onKeyDown = (e) => {
      if (e.key === 'Escape') {
        if (confirmId !== null) {
          setConfirmId(null)
        } else {
          setOpen(false)
          triggerRef.current?.focus()
        }
        return
      }
      if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
        const items = Array.from(rootRef.current?.querySelectorAll('.switcher-pick') ?? [])
        if (items.length === 0) return
        e.preventDefault()
        const idx = items.indexOf(document.activeElement)
        const next = e.key === 'ArrowDown' ? (idx + 1) % items.length : (idx - 1 + items.length) % items.length
        items[next]?.focus()
      }
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open, confirmId])

  const label = loading
    ? 'Loading...'
    : activeSchedule?.title || (schedules.length ? 'Select a schedule' : 'No schedules yet')

  function toggle() {
    setOpen((o) => !o)
    setConfirmId(null)
  }

  async function pick(id) {
    setOpen(false)
    await switchSchedule(id)
  }

  return (
    <div className="switcher" ref={rootRef}>
      <button
        ref={triggerRef}
        type="button"
        className="switcher-button"
        aria-expanded={open}
        aria-controls="schedule-switcher-menu"
        disabled={loading || schedules.length === 0}
        onClick={toggle}
      >
        <span className="switcher-label">{label}</span>
        <span className="chevron" aria-hidden="true" />
      </button>

      {open && (
        <ul id="schedule-switcher-menu" className="switcher-menu" aria-label="Your schedules">
          {schedules.map((s) => {
            const isActive = s.scheduleID === activeSchedule?.scheduleID
            const confirming = confirmId === s.scheduleID
            return (
              <li key={s.scheduleID} className={`switcher-item${isActive ? ' is-active' : ''}`}>
                {confirming ? (
                  <div className="confirm-row confirm-row-stack">
                    <span>
                      Delete &ldquo;{s.title}&rdquo;? This permanently removes all its blocks, notes, and reminders.
                    </span>
                    <span className="confirm-actions">
                      <button
                        type="button"
                        className="btn btn-danger btn-sm"
                        onClick={() => {
                          setConfirmId(null)
                          deleteSchedule(s.scheduleID)
                        }}
                      >
                        Delete permanently
                      </button>
                      <button
                        type="button"
                        className="btn btn-ghost btn-sm"
                        onClick={() => setConfirmId(null)}
                      >
                        Keep
                      </button>
                    </span>
                  </div>
                ) : (
                  <>
                    <button
                      type="button"
                      aria-current={isActive ? 'true' : undefined}
                      className="switcher-pick"
                      onClick={() => pick(s.scheduleID)}
                    >
                      <span className="check" aria-hidden="true">
                        {isActive ? '\u2713' : ''}
                      </span>
                      <span className="switcher-title">{s.title}</span>
                      {isActive && <span className="badge-active">Active</span>}
                    </button>
                    <button
                      type="button"
                      className="icon-button"
                      aria-label={`Delete ${s.title}`}
                      onClick={() => setConfirmId(s.scheduleID)}
                    >
                      &times;
                    </button>
                  </>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
