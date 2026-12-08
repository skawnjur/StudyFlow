import { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react'
import * as schedulesApi from '../api/schedules'

const ScheduleContext = createContext(null)

const byId = (a, b) => a.scheduleID - b.scheduleID

// Shared schedule state for the logged-in user.
// Other screens (weekly grid, import, block popup) can call useSchedules() to read `activeSchedule`.
export function ScheduleProvider({ userId, children }) {
  const [schedules, setSchedules] = useState([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')

  useEffect(() => {
    let cancelled = false
    schedulesApi
      .listSchedules(userId)
      .then((list) => {
        if (cancelled) return
        setSchedules([...list].sort(byId))
        setLoading(false)
      })
      .catch((e) => {
        if (cancelled) return
        setError(e.message)
        setLoading(false)
      })
    return () => {
      cancelled = true
    }
  }, [userId])

  const reload = useCallback(async () => {
    setLoading(true)
    setError('')
    try {
      setSchedules([...(await schedulesApi.listSchedules(userId))].sort(byId))
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }, [userId])

  // If the backend ever reports more than one active schedule, the newest one wins.
  const activeSchedule = useMemo(() => {
    const active = schedules.filter((s) => s.active)
    return active.length ? active[active.length - 1] : null
  }, [schedules])

  const switchSchedule = useCallback(
    async (scheduleId) => {
      if (activeSchedule?.scheduleID === scheduleId) return
      const previous = schedules
      setError('')
      setSchedules(schedules.map((s) => ({ ...s, active: s.scheduleID === scheduleId })))
      try {
        await schedulesApi.activateSchedule(scheduleId)
      } catch (e) {
        setSchedules(previous)
        setError(e.message)
      }
    },
    [schedules, activeSchedule],
  )

  // Throws on failure so the "New Schedule" dialog can show the message.
  const createSchedule = useCallback(
    async (title) => {
      const created = await schedulesApi.createSchedule(userId, title)
      setError('')
      setSchedules((prev) =>
        [...prev.map((s) => ({ ...s, active: false })), created].sort(byId),
      )
      return created
    },
    [userId],
  )

  const deleteSchedule = useCallback(
    async (scheduleId) => {
      setError('')
      try {
        await schedulesApi.deleteSchedule(scheduleId)
        const remaining = schedules.filter((s) => s.scheduleID !== scheduleId)
        const deletedWasActive = activeSchedule?.scheduleID === scheduleId
        if (deletedWasActive && remaining.length) {
          // fall back to the newest remaining schedule
          const next = remaining[remaining.length - 1]
          await schedulesApi.activateSchedule(next.scheduleID)
          setSchedules(remaining.map((s) => ({ ...s, active: s.scheduleID === next.scheduleID })))
        } else {
          setSchedules(remaining)
        }
      } catch (e) {
        setError(e.message)
      }
    },
    [schedules, activeSchedule],
  )

  const value = useMemo(
    () => ({
      schedules,
      activeSchedule,
      loading,
      error,
      clearError: () => setError(''),
      reload,
      switchSchedule,
      createSchedule,
      deleteSchedule,
    }),
    [schedules, activeSchedule, loading, error, reload, switchSchedule, createSchedule, deleteSchedule],
  )

  return <ScheduleContext.Provider value={value}>{children}</ScheduleContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useSchedules() {
  const ctx = useContext(ScheduleContext)
  if (!ctx) throw new Error('useSchedules must be used inside <ScheduleProvider>')
  return ctx
}
