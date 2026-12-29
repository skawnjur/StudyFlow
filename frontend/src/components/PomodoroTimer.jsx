import { useEffect, useRef, useState } from 'react'
import '../pomodoro.css'
import * as notesApi from '../api/notes'
import { usePomodoro } from '../context/PomodoroContext'
import { useDialogFocus } from '../hooks/useDialogFocus'
import { PRESETS, canFinishEarly, formatMMSS } from '../lib/pomodoro'

const RING_CIRCUMFERENCE = 2 * Math.PI * 52

function PomodoroChecklist({ blockId, onFinishEarly }) {
  const [notes, setNotes] = useState([])
  const [loadError, setLoadError] = useState('')
  const [toggleError, setToggleError] = useState('')
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!blockId) return undefined
    let cancelled = false
    notesApi
      .listNotes(blockId)
      .then((list) => {
        if (cancelled || !Array.isArray(list)) return
        setLoadError('')
        setNotes(
          list.map((x) => ({
            noteID: x.noteID,
            content: x.content,
            completed: Boolean(x.completed ?? x.isCompleted),
          })),
        )
      })
      .catch((err) => {
        if (cancelled) return
        setLoadError(err?.message || 'Could not load checklist.')
      })
    return () => {
      cancelled = true
    }
  }, [blockId, reloadKey])

  if (!blockId) return null
  if (loadError) {
    return (
      <div className="pomo-checklist">
        <div className="pomo-checklist-error" role="alert">
          <span>{loadError}</span>
          <button
            type="button"
            className="link-button"
            onClick={() => {
              setLoadError('')
              setReloadKey((k) => k + 1)
            }}
          >
            Retry
          </button>
        </div>
      </div>
    )
  }
  if (notes.length === 0) return null

  const doneCount = notes.filter((n) => n.completed).length
  const readyToFinish = canFinishEarly(notes)

  async function handleToggle(note) {
    const prevCompleted = note.completed
    const nextCompleted = !prevCompleted
    setToggleError('')
    setNotes((prev) =>
      prev.map((n) => (n.noteID === note.noteID ? { ...n, completed: nextCompleted } : n)),
    )
    try {
      await notesApi.toggleNote(note.noteID)
    } catch (err) {
      // Revert optimistic toggle if the backend request failed so UI stays honest.
      setNotes((prev) =>
        prev.map((n) => (n.noteID === note.noteID ? { ...n, completed: prevCompleted } : n)),
      )
      setToggleError(err?.message || 'Could not update item. Please try again.')
    }
  }

  return (
    <div className="pomo-checklist">
      <div className="pomo-checklist-head">
        <span>Block Checklist</span>
        <span>
          {doneCount}/{notes.length} done
        </span>
      </div>
      {toggleError && (
        <p className="pomo-checklist-error" role="alert">
          {toggleError}
        </p>
      )}
      <ul>
        {notes.map((n) => (
          <li key={n.noteID}>
            <label>
              <input type="checkbox" checked={n.completed} onChange={() => handleToggle(n)} />
              <span className={n.completed ? 'done' : ''}>{n.content}</span>
            </label>
          </li>
        ))}
      </ul>
      {readyToFinish && (
        <button type="button" className="pomo-finish-early" onClick={onFinishEarly}>
          All tasks checked — Finish early
        </button>
      )}
    </div>
  )
}

export default function PomodoroTimer() {
  const {
    session,
    progress,
    presetKey,
    setPresetKey,
    minimized,
    setMinimized,
    focused,
    setFocused,
    completedRecap,
    dismissRecap,
    extendSession,
    requestReschedule,
    banner,
    dismissBanner,
    togglePause,
    skipPhase,
    stopSession,
    finishEarly,
  } = usePomodoro()

  const [confirmStopFor, setConfirmStopFor] = useState(null)
  const focusRef = useRef(null)

  useEffect(() => {
    if (!focused) return undefined
    const onKeyDown = (e) => {
      if (e.key === 'Escape') setFocused(false)
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [focused, setFocused])

  const sessionToken = session ? `${session.blockId ?? 'quick'}:${session.startedAt ?? ''}` : null
  const confirmStop = Boolean(sessionToken && confirmStopFor === sessionToken)

  const showOverlay = focused && ((session && progress && !minimized) || completedRecap)
  useDialogFocus(focusRef, Boolean(showOverlay))

  if (!session && !completedRecap && !banner) return null

  const activePresetKey = session?.presetKey ?? presetKey
  const isLite = Boolean(session?.isLite || activePresetKey === 'lite-20')
  const isBreak = progress?.phase?.type !== 'FOCUS'
  const clockStr = progress ? formatMMSS(progress.remainingMs) : '00:00'
  const dashOffset = progress ? RING_CIRCUMFERENCE * (1 - progress.ratio) : 0

  const panelNode =
    session && progress && !minimized ? (
      <section className={`pomo-panel${focused ? ' is-focused' : ''}`} aria-label="Pomodoro timer">
        <div className="pomo-head">
          <div style={{ minWidth: 0 }}>
            <span className={`pomo-phase-badge${isBreak ? ' is-break' : isLite ? ' is-lite' : ''}`}>
              {progress.phase.label}
            </span>
            <div className="pomo-title">{session.blockTitle}</div>
          </div>
          <div className="pomo-head-actions">
            <button
              type="button"
              className="icon-button"
              aria-label={focused ? 'Exit Focus Mode' : 'Enter Focus Mode'}
              title={focused ? 'Exit Focus Mode' : 'Expand to Focus Mode'}
              onClick={() => setFocused(!focused)}
            >
              {focused ? '⤡' : '⤢'}
            </button>
            <button
              type="button"
              className="icon-button"
              aria-label="Minimize timer"
              title="Minimize to pill"
              onClick={() => setMinimized(true)}
            >
              &#9660;
            </button>
          </div>
        </div>

        <div className="pomo-presets" role="group" aria-label="Pomodoro preset">
          {Object.values(PRESETS).map((preset) => (
            <button
              key={preset.key}
              type="button"
              className={activePresetKey === preset.key ? 'active' : ''}
              aria-pressed={activePresetKey === preset.key}
              onClick={() => setPresetKey(preset.key)}
            >
              {preset.label}
            </button>
          ))}
        </div>

        {isLite && (
          <p className="pomo-lite-prompt">
            Low-energy win: finish 1 checklist item or a 20-min quick review. Your original slot stays intact.
          </p>
        )}

        <div className="pomo-ring-wrap">
          <svg className="pomo-ring-svg" viewBox="0 0 120 120" aria-hidden="true">
            <circle cx="60" cy="60" r="52" fill="none" stroke="#e2e8f0" strokeWidth="8" />
            <circle
              cx="60"
              cy="60"
              r="52"
              fill="none"
              stroke={isBreak ? '#4f46e5' : isLite ? '#0369a1' : '#047857'}
              strokeWidth="8"
              strokeLinecap="round"
              strokeDasharray={RING_CIRCUMFERENCE.toFixed(2)}
              strokeDashoffset={dashOffset.toFixed(2)}
            />
          </svg>
          <div className="pomo-ring-center">
            <span className="pomo-clock">{clockStr}</span>
            <span className="pomo-status">{progress.isPaused ? 'Paused' : 'Running'}</span>
          </div>
        </div>

        {confirmStop ? (
          <div className="pomo-controls-confirm" role="alert">
            <span className="pomo-confirm-label">End this session?</span>
            <button type="button" className="btn btn-outline btn-sm" onClick={() => setConfirmStopFor(null)}>
              Cancel
            </button>
            <button
              type="button"
              className="btn btn-danger btn-sm"
              onClick={() => {
                setConfirmStopFor(null)
                stopSession()
              }}
            >
              Yes, stop
            </button>
          </div>
        ) : (
          <div className="pomo-controls">
            <button type="button" className="btn btn-primary" onClick={togglePause}>
              {progress.isPaused ? 'Resume' : 'Pause'}
            </button>
            <button type="button" className="btn btn-outline" onClick={skipPhase}>
              Skip
            </button>
            <button type="button" className="btn btn-outline btn-delete" onClick={() => setConfirmStopFor(sessionToken)}>
              Stop
            </button>
          </div>
        )}

        <PomodoroChecklist key={session.blockId ?? 'quick'} blockId={session.blockId} onFinishEarly={finishEarly} />
      </section>
    ) : null

  const checkinNode =
    !session && completedRecap ? (
      <section className={`pomo-panel pomo-checkin${focused ? ' is-focused' : ''}`} aria-label="Post-session check-in">
        <div className="pomo-head">
          <div style={{ minWidth: 0 }}>
            <span className={`pomo-phase-badge${completedRecap.isLite ? ' is-lite' : ''}`}>
              {completedRecap.isLite ? 'Lite win' : 'Session complete'}
            </span>
            <div className="pomo-title">{completedRecap.blockTitle}</div>
          </div>
          <button
            type="button"
            className="icon-button"
            aria-label="Close check-in"
            onClick={dismissRecap}
          >
            &times;
          </button>
        </div>

        <div className="pomo-checkin-body">
          <h2 className="pomo-checkin-title">{completedRecap.title}</h2>
          <p className="pomo-checkin-text">{completedRecap.baseBody}</p>
          {completedRecap.checklistRecap && (
            <p className="pomo-checkin-recap">{completedRecap.checklistRecap}</p>
          )}
        </div>

        <div className="pomo-checkin-actions">
          <button type="button" className="btn btn-primary" onClick={dismissRecap}>
            Finished
          </button>
          <button type="button" className="btn btn-outline" onClick={() => extendSession(15)}>
            Continue +15m
          </button>
          <button
            type="button"
            className="btn btn-outline"
            onClick={() =>
              requestReschedule(
                completedRecap.block ?? { blockID: completedRecap.blockId, title: completedRecap.blockTitle },
              )
            }
          >
            Reschedule
          </button>
        </div>
      </section>
    ) : null

  const bannerNode = banner ? (
    <div className={`pomo-banner${showOverlay ? ' is-focused' : ''}`} role="status" aria-live="polite">
      <div>
        <span className="pomo-banner-title">{banner.title}</span>
        <span className="pomo-banner-body">{banner.body}</span>
      </div>
      <button type="button" className="icon-button" aria-label="Dismiss" onClick={dismissBanner}>
        &times;
      </button>
    </div>
  ) : null

  return (
    <>
      <div className="pomo-wrap">
        {!showOverlay && bannerNode}

        {session && progress && minimized && (
          <button type="button" className="pomo-pill" onClick={() => setMinimized(false)}>
            <span>{isBreak ? 'Break' : progress.phase.label}</span>
            <span className="pomo-pill-time">{clockStr}</span>
            <span aria-hidden="true">&#9650;</span>
          </button>
        )}

        {!showOverlay && (panelNode || checkinNode)}
      </div>

      {showOverlay && (
        <div
          ref={focusRef}
          className="pomo-focus-backdrop"
          role="dialog"
          aria-modal="true"
          aria-label="Focus mode timer"
          onMouseDown={(e) => {
            if (e.target === e.currentTarget) setFocused(false)
          }}
        >
          {bannerNode}
          {panelNode || checkinNode}
        </div>
      )}
    </>
  )
}
