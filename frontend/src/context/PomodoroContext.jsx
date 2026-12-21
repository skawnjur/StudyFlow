import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { toMinutes } from '../lib/blockUtils'
import { showLocalNotification } from '../lib/notifications'
import { PRESETS, createSession, getPreset, getProgress } from '../lib/pomodoro'
import { playReminderChime, unlockAudio } from '../lib/soundAlert'

const PomodoroContext = createContext(null)

const SESSION_STORAGE_KEY = 'studyflow.pomodoroSession'
const PRESET_STORAGE_KEY = 'studyflow.pomodoroPreset'

function readSavedPreset() {
  try {
    const raw = localStorage.getItem(PRESET_STORAGE_KEY)
    return raw && raw in PRESETS ? raw : '25-5'
  } catch {
    return '25-5'
  }
}

function readSavedSession() {
  try {
    const raw = localStorage.getItem(SESSION_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    return parsed && Array.isArray(parsed.plan) && parsed.plan.length > 0 ? parsed : null
  } catch {
    return null
  }
}

function persistSession(session) {
  try {
    if (session) {
      localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session))
    } else {
      localStorage.removeItem(SESSION_STORAGE_KEY)
    }
  } catch {
    // Ignore storage quota / private mode errors
  }
}

function computeBlockDurationAndEnd(block) {
  const startMin = toMinutes(block?.startTime)
  const endMin = toMinutes(block?.endTime)
  if (Number.isNaN(startMin) || Number.isNaN(endMin) || endMin <= startMin) {
    return { durationMinutes: null, endsAt: null }
  }
  const now = new Date()
  const nowMin = now.getHours() * 60 + now.getMinutes()
  // If we're currently inside the block's scheduled window, fit the remaining time and set endsAt.
  if (nowMin >= startMin && nowMin < endMin) {
    const endDate = new Date(
      now.getFullYear(),
      now.getMonth(),
      now.getDate(),
      Math.floor(endMin / 60),
      endMin % 60,
      0,
      0,
    )
    return { durationMinutes: Math.max(1, endMin - nowMin), endsAt: endDate.getTime() }
  }
  return { durationMinutes: endMin - startMin, endsAt: null }
}

export function PomodoroProvider({ children }) {
  const [presetKey, setPresetKeyState] = useState(readSavedPreset)
  const [session, setSession] = useState(readSavedSession)
  const [minimized, setMinimized] = useState(false)
  const [banner, setBanner] = useState(null) // { title, body }
  const [now, setNow] = useState(() => Date.now())

  const lastPhaseIndexRef = useRef(null)
  const sessionRef = useRef(session)

  useEffect(() => {
    sessionRef.current = session
    persistSession(session)
  }, [session])

  const setPresetKey = useCallback((nextKey) => {
    const valid = getPreset(nextKey).key
    setPresetKeyState(valid)
    try {
      localStorage.setItem(PRESET_STORAGE_KEY, valid)
    } catch {
      // Ignore storage errors
    }
    // If a session is currently active, restart its plan cleanly with the newly chosen preset.
    setSession((prev) => {
      if (!prev) return prev
      const totalMin = prev.plan.reduce((sum, p) => sum + p.minutes, 0)
      return createSession(
        { blockID: prev.blockId, title: prev.blockTitle },
        valid,
        totalMin,
        prev.endsAt,
        Date.now(),
      )
    })
    lastPhaseIndexRef.current = 0
  }, [])

  const notifyPhase = useCallback((title, body) => {
    setBanner({ title, body })
    playReminderChime({ force: true })
    if (document.visibilityState !== 'visible') {
      showLocalNotification({ title, body, tag: 'studyflow-pomodoro' })
    }
  }, [])

  // 1-second tick updates `now` and checks for phase transitions, completion, or block-end stop.
  useEffect(() => {
    if (!session || session.pausedAt) return undefined
    const id = window.setInterval(() => {
      const ts = Date.now()
      const current = sessionRef.current
      if (!current || current.pausedAt) return

      if (current.endsAt && ts >= current.endsAt) {
        notifyPhase('🏁 Block time reached', `Pomodoro for "${current.blockTitle}" stopped at block end.`)
        lastPhaseIndexRef.current = null
        setSession(null)
        return
      }

      const nextProgress = getProgress(current, ts)
      if (!nextProgress) return

      if (nextProgress.isFinished) {
        notifyPhase('🎉 Pomodoro complete!', `Great focus on "${current.blockTitle}".`)
        lastPhaseIndexRef.current = null
        setSession(null)
        return
      }

      const prevIdx = lastPhaseIndexRef.current
      if (prevIdx !== null && nextProgress.phaseIndex !== prevIdx) {
        const nextPhase = nextProgress.phase
        if (nextPhase.type === 'FOCUS') {
          notifyPhase('☕ Break over!', `Back to ${nextPhase.label}.`)
        } else {
          notifyPhase('🍅 Focus done!', `Take a ${nextPhase.minutes} min ${nextPhase.label.toLowerCase()}.`)
        }
      }
      lastPhaseIndexRef.current = nextProgress.phaseIndex
      setNow(ts)
    }, 1000)
    return () => clearInterval(id)
  }, [session, notifyPhase])

  const progress = useMemo(() => (session ? getProgress(session, now) : null), [session, now])

  // Auto-hide the small Pomodoro status banner after 6 seconds.
  useEffect(() => {
    if (!banner) return undefined
    const id = window.setTimeout(() => setBanner(null), 6000)
    return () => clearTimeout(id)
  }, [banner])

  const startSession = useCallback(
    (block) => {
      unlockAudio()
      const { durationMinutes, endsAt } = computeBlockDurationAndEnd(block)
      const started = createSession(block, presetKey, durationMinutes, endsAt, Date.now())
      lastPhaseIndexRef.current = 0
      setSession(started)
      setMinimized(false)
      setNow(Date.now())
    },
    [presetKey],
  )

  const togglePause = useCallback(() => {
    const ts = Date.now()
    setSession((prev) => {
      if (!prev) return prev
      if (prev.pausedAt) {
        return {
          ...prev,
          pausedAt: null,
          pausedMs: (prev.pausedMs || 0) + (ts - prev.pausedAt),
        }
      }
      return { ...prev, pausedAt: ts }
    })
    setNow(ts)
  }, [])

  const skipPhase = useCallback(() => {
    const ts = Date.now()
    setSession((prev) => {
      if (!prev) return prev
      const current = getProgress(prev, ts)
      if (!current || current.isFinished) return null
      // Advance by shifting startedAt backwards by the remaining time in the current phase.
      return {
        ...prev,
        startedAt: prev.startedAt - current.remainingMs - 50,
      }
    })
    setNow(ts)
  }, [])

  const stopSession = useCallback(() => {
    setSession(null)
    setMinimized(false)
  }, [])

  const finishEarly = useCallback(() => {
    if (!session) return
    notifyPhase('🎉 Finished early!', `All tasks completed for "${session.blockTitle}".`)
    setSession(null)
    setMinimized(false)
  }, [session, notifyPhase])

  const value = useMemo(
    () => ({
      session,
      progress,
      presetKey,
      setPresetKey,
      minimized,
      setMinimized,
      banner,
      dismissBanner: () => setBanner(null),
      startSession,
      togglePause,
      skipPhase,
      stopSession,
      finishEarly,
    }),
    [
      session,
      progress,
      presetKey,
      setPresetKey,
      minimized,
      banner,
      startSession,
      togglePause,
      skipPhase,
      stopSession,
      finishEarly,
    ],
  )

  return <PomodoroContext.Provider value={value}>{children}</PomodoroContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function usePomodoro() {
  const ctx = useContext(PomodoroContext)
  if (!ctx) throw new Error('usePomodoro must be used inside <PomodoroProvider>')
  return ctx
}
