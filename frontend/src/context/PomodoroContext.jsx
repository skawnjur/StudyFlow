import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import * as notesApi from '../api/notes'
import { toMinutes } from '../lib/blockUtils'
import { showLocalNotification } from '../lib/notifications'
import { PRESETS, createSession, formatChecklistRecap, getPreset, getProgress } from '../lib/pomodoro'
import { playReminderChime, unlockAudio } from '../lib/soundAlert'
import { useAuth } from './AuthContext'

const PomodoroContext = createContext(null)

const SESSION_STORAGE_KEY = 'studyflow.pomodoroSession'
const PRESET_STORAGE_KEY = 'studyflow.pomodoroPreset'

const DAY_TO_JS_INDEX = {
  SUN: 0,
  SUNDAY: 0,
  MON: 1,
  MONDAY: 1,
  TUE: 2,
  TUES: 2,
  TUESDAY: 2,
  WED: 3,
  WEDS: 3,
  WEDNESDAY: 3,
  THU: 4,
  THUR: 4,
  THURS: 4,
  THURSDAY: 4,
  FRI: 5,
  FRIDAY: 5,
  SAT: 6,
  SATURDAY: 6,
}

function parseDayIndex(dayOfWeek) {
  if (typeof dayOfWeek !== 'string' || !dayOfWeek.trim()) return null
  const key = dayOfWeek.trim().toUpperCase()
  return key in DAY_TO_JS_INDEX ? DAY_TO_JS_INDEX[key] : null
}

function isBlockDayToday(dayOfWeek, now = new Date()) {
  const idx = parseDayIndex(dayOfWeek)
  return idx === null ? true : idx === now.getDay()
}

function isBlockDayYesterday(dayOfWeek, now = new Date()) {
  const idx = parseDayIndex(dayOfWeek)
  if (idx === null) return false
  return idx === (now.getDay() + 6) % 7
}

async function fetchChecklistRecap(blockId) {
  if (!blockId) return ''
  try {
    const notes = await notesApi.listNotes(blockId)
    return formatChecklistRecap(notes)
  } catch {
    return ''
  }
}

function readSavedPreset() {
  try {
    const raw = localStorage.getItem(PRESET_STORAGE_KEY)
    return raw && raw in PRESETS ? raw : '25-5'
  } catch {
    return '25-5'
  }
}

function readSavedSession(expectedUserId) {
  try {
    const raw = localStorage.getItem(SESSION_STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || !Array.isArray(parsed.plan) || parsed.plan.length === 0) return null
    // Shared-device guard: discard sessions belonging to another user (or untagged legacy sessions).
    if (expectedUserId != null && parsed.ownerUserId !== expectedUserId) {
      localStorage.removeItem(SESSION_STORAGE_KEY)
      return null
    }
    return parsed
  } catch {
    return null
  }
}

function persistSession(session, ownerUserId) {
  try {
    if (session) {
      const tagged = ownerUserId != null ? { ...session, ownerUserId } : session
      localStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(tagged))
    } else {
      localStorage.removeItem(SESSION_STORAGE_KEY)
    }
  } catch {
    // Ignore storage quota / private mode errors
  }
}

function computeBlockDurationAndEnd(block, now = new Date()) {
  const startMin = toMinutes(block?.startTime)
  const endMin = toMinutes(block?.endTime)
  if (Number.isNaN(startMin) || Number.isNaN(endMin) || startMin === endMin) {
    return { durationMinutes: null, endsAt: null }
  }

  const nowMin = now.getHours() * 60 + now.getMinutes()
  const isOvernight = endMin < startMin

  if (!isOvernight) {
    const totalDuration = endMin - startMin
    // If this block is scheduled for today and we're inside its window, fit remaining time and set endsAt.
    if (isBlockDayToday(block?.dayOfWeek, now) && nowMin >= startMin && nowMin < endMin) {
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
    return { durationMinutes: totalDuration, endsAt: null }
  }

  // Overnight or midnight-ending block (e.g. 22:00-00:00 or 23:00-01:00).
  const totalDuration = endMin + 24 * 60 - startMin
  if (isBlockDayToday(block?.dayOfWeek, now) && nowMin >= startMin) {
    const endDate = new Date(
      now.getFullYear(),
      now.getMonth(),
      now.getDate() + 1,
      Math.floor(endMin / 60),
      endMin % 60,
      0,
      0,
    )
    const remaining = 24 * 60 - nowMin + endMin
    return { durationMinutes: Math.max(1, remaining), endsAt: endDate.getTime() }
  }
  if (endMin > 0 && isBlockDayYesterday(block?.dayOfWeek, now) && nowMin < endMin) {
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
  return { durationMinutes: totalDuration, endsAt: null }
}

export function PomodoroProvider({ children, onRescheduleBlock }) {
  const { user } = useAuth()
  const ownerUserId = user?.userID ?? null
  const [presetKey, setPresetKeyState] = useState(readSavedPreset)
  const [session, setSession] = useState(() => readSavedSession(ownerUserId))
  const [minimized, setMinimized] = useState(false)
  const [focused, setFocused] = useState(false)
  const [completedRecap, setCompletedRecap] = useState(null)
  const [banner, setBanner] = useState(null) // { title, body }
  const [now, setNow] = useState(() => Date.now())

  const lastPhaseIndexRef = useRef(null)
  const sessionRef = useRef(session)
  const rescheduleHandlerRef = useRef(onRescheduleBlock ?? null)

  useEffect(() => {
    rescheduleHandlerRef.current = onRescheduleBlock ?? rescheduleHandlerRef.current
  }, [onRescheduleBlock])

  const registerRescheduleHandler = useCallback((fn) => {
    rescheduleHandlerRef.current = typeof fn === 'function' ? fn : null
  }, [])

  useEffect(() => {
    sessionRef.current = session
    persistSession(session, ownerUserId)
  }, [session, ownerUserId])

  const setPresetKey = useCallback((nextKey) => {
    const valid = getPreset(nextKey).key
    setPresetKeyState(valid)
    try {
      localStorage.setItem(PRESET_STORAGE_KEY, valid)
    } catch {
      // Ignore storage errors
    }
    const ts = Date.now()
    // If a session is currently active, restart its plan cleanly with the newly chosen preset.
    setSession((prev) => {
      if (!prev) return prev
      const nextIsLite = Boolean(getPreset(valid).isLite)
      let nextDurationMin
      if (nextIsLite) {
        nextDurationMin = PRESETS['lite-20'].focusMin
      } else if (!prev.blockId && !prev.endsAt) {
        // Quick session: let createSession use the new preset's full natural cycle.
        nextDurationMin = null
      } else if (prev.endsAt) {
        // In-progress scheduled block: fit the remaining minutes until block end.
        nextDurationMin = Math.max(1, Math.ceil((prev.endsAt - ts) / 60_000))
      } else {
        nextDurationMin = prev.plan.reduce((sum, p) => sum + p.minutes, 0)
      }
      return createSession(
        prev.block ?? { blockID: prev.blockId, title: prev.blockTitle },
        valid,
        nextDurationMin,
        nextIsLite ? null : prev.endsAt,
        ts,
      )
    })
    lastPhaseIndexRef.current = 0
    setNow(ts)
  }, [])

  const notifyPhase = useCallback((title, body) => {
    setBanner({ title, body })
    playReminderChime()
    if (document.visibilityState !== 'visible') {
      showLocalNotification({ title, body, tag: 'studyflow-pomodoro' })
    }
  }, [])

  const completeSessionWithRecap = useCallback(
    (completedSession, { title, baseBody }) => {
      lastPhaseIndexRef.current = null
      setSession(null)
      setMinimized(false)

      if (completedSession?.blockId) {
        // Keep a persistent Post-Session Check-In card open instead of auto-hiding after 6 seconds.
        setCompletedRecap({
          blockId: completedSession.blockId,
          blockTitle: completedSession.blockTitle,
          block: completedSession.block ?? null,
          isLite: Boolean(completedSession.isLite),
          title,
          baseBody,
          checklistRecap: '',
        })
        fetchChecklistRecap(completedSession.blockId).then((recap) => {
          setCompletedRecap((prev) =>
            prev && prev.blockId === completedSession.blockId ? { ...prev, checklistRecap: recap } : prev,
          )
          notifyPhase(title, recap ? `${baseBody} • ${recap}` : baseBody)
        })
      } else {
        setFocused(false)
        notifyPhase(title, baseBody)
      }
    },
    [notifyPhase],
  )

  // 1-second tick updates `now` and checks for phase transitions, completion, or block-end stop.
  useEffect(() => {
    if (!session || session.pausedAt) return undefined
    const id = window.setInterval(() => {
      const ts = Date.now()
      const current = sessionRef.current
      if (!current || current.pausedAt) return

      if (current.endsAt && ts >= current.endsAt) {
        completeSessionWithRecap(current, {
          title: '🏁 Block time reached',
          baseBody: `Pomodoro for "${current.blockTitle}" stopped at block end.`,
        })
        return
      }

      const nextProgress = getProgress(current, ts)
      if (!nextProgress) return

      if (nextProgress.isFinished) {
        completeSessionWithRecap(current, {
          title: '🎉 Pomodoro complete!',
          baseBody: `Great focus on "${current.blockTitle}".`,
        })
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
  }, [session, notifyPhase, completeSessionWithRecap])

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
      const ts = Date.now()
      const { durationMinutes, endsAt } = computeBlockDurationAndEnd(block)
      const started = createSession(block, presetKey, durationMinutes, endsAt, ts)
      lastPhaseIndexRef.current = 0
      setCompletedRecap(null)
      setSession(started)
      setMinimized(false)
      setNow(ts)
    },
    [presetKey],
  )

  // Starts a 20-minute single-sprint Lite session tied to `block` without modifying the saved block in MySQL.
  const startLiteSession = useCallback((block) => {
    unlockAudio()
    const ts = Date.now()
    const started = createSession(block, 'lite-20', PRESETS['lite-20'].focusMin, null, ts)
    lastPhaseIndexRef.current = 0
    setCompletedRecap(null)
    setSession(started)
    setMinimized(false)
    setNow(ts)
  }, [])

  const extendSession = useCallback(
    (minutes = 15) => {
      const recap = completedRecap
      if (!recap) return
      unlockAudio()
      const ts = Date.now()
      const safeMinutes = Math.max(1, Number(minutes) || 15)
      const blockInfo = recap.block ?? { blockID: recap.blockId, title: recap.blockTitle }
      const base = createSession(blockInfo, '25-5', safeMinutes, null, ts)
      const extended = {
        ...base,
        plan: [{ type: 'FOCUS', label: `Extra Focus +${safeMinutes}m`, minutes: safeMinutes }],
      }
      lastPhaseIndexRef.current = 0
      setCompletedRecap(null)
      setSession(extended)
      setMinimized(false)
      setNow(ts)
    },
    [completedRecap],
  )

  const dismissRecap = useCallback(() => {
    setCompletedRecap(null)
    setFocused(false)
  }, [])

  const requestReschedule = useCallback(
    (block) => {
      const target = block ?? completedRecap?.block ?? null
      setCompletedRecap(null)
      setFocused(false)
      if (!target) return
      if (!rescheduleHandlerRef.current) {
        setBanner({
          title: 'Return to your weekly schedule',
          body: 'Close the current screen and open your weekly grid to reschedule this block.',
        })
        return
      }
      const opened = rescheduleHandlerRef.current(target)
      if (opened === false) {
        setBanner({
          title: 'Block is in another schedule',
          body: 'Switch back to the schedule that owns this block to reschedule it.',
        })
      }
    },
    [completedRecap],
  )

  const setMinimizedSafe = useCallback((next) => {
    setMinimized((prev) => {
      const value = typeof next === 'function' ? next(prev) : Boolean(next)
      if (value) setFocused(false)
      return value
    })
  }, [])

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
    const currentSession = sessionRef.current
    if (!currentSession) return
    const ts = Date.now()
    const current = getProgress(currentSession, ts)
    if (!current || current.isFinished || current.phaseIndex >= currentSession.plan.length - 1) {
      completeSessionWithRecap(currentSession, {
        title: '🎉 Pomodoro complete!',
        baseBody: `Great focus on "${currentSession.blockTitle}".`,
      })
      return
    }
    // Update ref immediately so manually skipping doesn't trigger a surprise chime on the next tick.
    lastPhaseIndexRef.current = current.phaseIndex + 1
    setSession((prev) => {
      if (!prev) return prev
      // Advance by shifting startedAt backwards by the remaining time in the current phase.
      return {
        ...prev,
        startedAt: prev.startedAt - current.remainingMs - 50,
      }
    })
    setNow(ts)
  }, [completeSessionWithRecap])

  const stopSession = useCallback(() => {
    lastPhaseIndexRef.current = null
    setSession(null)
    setMinimized(false)
    setFocused(false)
  }, [])

  const finishEarly = useCallback(() => {
    if (!session) return
    completeSessionWithRecap(session, {
      title: '🎉 Finished early!',
      baseBody: `All tasks completed for "${session.blockTitle}".`,
    })
  }, [session, completeSessionWithRecap])

  const value = useMemo(
    () => ({
      session,
      progress,
      presetKey,
      setPresetKey,
      minimized,
      setMinimized: setMinimizedSafe,
      focused,
      setFocused,
      completedRecap,
      dismissRecap,
      extendSession,
      requestReschedule,
      registerRescheduleHandler,
      banner,
      dismissBanner: () => setBanner(null),
      startSession,
      startLiteSession,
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
      setMinimizedSafe,
      focused,
      completedRecap,
      dismissRecap,
      extendSession,
      requestReschedule,
      registerRescheduleHandler,
      banner,
      startSession,
      startLiteSession,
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
