import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { ApiError } from '../api/client'
import * as blocksApi from '../api/blocks'
import * as pushApi from '../api/push'
import { formatTime, toMinutes } from '../lib/blockUtils'
import {
  detectNotificationCapabilities,
  enableNotificationsForUser,
  getPermissionState,
  showLocalNotification,
  syncExistingSubscriptionForUser,
  unsubscribeDeviceForUser,
} from '../lib/notifications'
import {
  isSoundEnabled,
  playReminderChime,
  setSoundEnabled as persistSoundEnabled,
  startAlarmLoop,
  stopAlarmLoop,
  unlockAudio,
} from '../lib/soundAlert'
import { useAuth } from './AuthContext'
import { useSchedules } from './ScheduleContext'

const NotificationContext = createContext(null)

const DEDUPE_STORAGE_KEY = 'studyflow.firedReminders'
const POLL_INTERVAL_MS = 15_000
const GRACE_WINDOW_MS = 5 * 60_000
const PUSH_FALLBACK_DELAY_MS = 10_000
const TOAST_AUTO_DISMISS_MS = 12_000
const SNOOZE_DELAY_MS = 5 * 60_000
const MAX_SNOOZES = 3

// Pure rule: STUDY and PERSONAL reminders (start and end) keep ringing until tapped.
// CLASS reminders stay as normal notifications.
function shouldRingPersistently(blockType) {
  const normalizedType = typeof blockType === 'string' ? blockType.trim().toUpperCase() : ''
  return normalizedType === 'STUDY' || normalizedType === 'PERSONAL'
}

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

function pad2(n) {
  return String(n).padStart(2, '0')
}

function formatLocalDate(date) {
  return `${date.getFullYear()}-${pad2(date.getMonth() + 1)}-${pad2(date.getDate())}`
}

function normalizeDateString(value) {
  if (!value) return null
  if (typeof value === 'string') {
    const match = value.match(/^(\d{4}-\d{2}-\d{2})/)
    return match ? match[1] : null
  }
  if (Array.isArray(value) && value.length >= 3) {
    return `${value[0]}-${pad2(value[1])}-${pad2(value[2])}`
  }
  return null
}

function parseDayIndex(rawDay) {
  if (typeof rawDay !== 'string') return null
  const key = rawDay.trim().toUpperCase()
  return key in DAY_TO_JS_INDEX ? DAY_TO_JS_INDEX[key] : null
}

function formatOffsetLead(offsetMinutes, isEnd = false) {
  if (offsetMinutes === 0) return  isEnd ? 'Finished' : 'Starting now'
  const prefix = isEnd ? 'Ends in' : 'Starts in'
  if (offsetMinutes >= 1440 && offsetMinutes % 1440 === 0) {
    const days = offsetMinutes / 1440
    return `${prefix} ${days} ${days === 1 ? 'day' : 'days'}`
  }
  if (offsetMinutes >= 60 && offsetMinutes % 60 === 0) {
    const hours = offsetMinutes / 60
    return `${prefix} ${hours} ${hours === 1 ? 'hour' : 'hours'}`
  }
  return `${prefix} ${offsetMinutes} ${offsetMinutes === 1 ? 'minute' : 'minutes'}`
}

function buildReminderCopy(block, offsetMinutes, targetMinutes, isEnd = false) {
  const courseCode = (block.courseCode || '').trim()
  const blockTitle = (block.title || '').trim()

  let title
  if (
    courseCode &&
    blockTitle &&
    !blockTitle.toUpperCase().startsWith(courseCode.toUpperCase())
  ) {
    title = `${courseCode} — ${blockTitle}`
  } else if (blockTitle) {
    title = blockTitle
  } else if (courseCode) {
    title = courseCode
  } else {
    title = 'Upcoming StudyFlow Block'
  }

  const lead = formatOffsetLead(offsetMinutes, isEnd)
  const timeStr = formatTime(targetMinutes)
  const room = (block.roomLocation || '').trim()
  const body =
    !room || room.toUpperCase() === 'TBA'
      ? `${lead} at ${timeStr}`
      : `${lead} at ${timeStr} • ${room}`

  return { title, body }
}

function extractDedupeKeyFromPayload(payload) {
  const tag = typeof payload?.tag === 'string' ? payload.tag.trim() : ''
  const tagMatch = tag.match(/^studyflow-reminder-(\d+)-(\d{4}-\d{2}-\d{2})$/)
  if (tagMatch) {
    return `reminder:${tagMatch[1]}:${tagMatch[2]}`
  }

  if (payload?.reminderId != null) {
    let dateStr = null
    if (typeof payload.startsAt === 'string') {
      const parsed = new Date(payload.startsAt)
      if (!Number.isNaN(parsed.getTime())) {
        dateStr = formatLocalDate(parsed)
      } else {
        dateStr = normalizeDateString(payload.startsAt)
      }
    }
    if (!dateStr) {
      dateStr = formatLocalDate(new Date())
    }
    return `reminder:${payload.reminderId}:${dateStr}`
  }

  // Test or ad-hoc push: dedupe by tag + startsAt (or 5s bucket) so one push never plays twice.
  const bucket = payload?.startsAt || String(Math.floor(Date.now() / 5000))
  return `push:${tag || 'generic'}:${bucket}`
}

function readStoredDedupeKeys() {
  try {
    const raw = sessionStorage.getItem(DEDUPE_STORAGE_KEY)
    if (!raw) return new Map()
    const parsed = JSON.parse(raw)
    if (!parsed || typeof parsed !== 'object') return new Map()
    const cutoff = Date.now() - 48 * 60 * 60 * 1000
    const map = new Map()
    for (const [k, ts] of Object.entries(parsed)) {
      if (typeof ts === 'number' && ts > cutoff) {
        map.set(k, ts)
      }
    }
    return map
  } catch {
    return new Map()
  }
}

function persistDedupeKeys(map) {
  try {
    const obj = Object.fromEntries(map.entries())
    sessionStorage.setItem(DEDUPE_STORAGE_KEY, JSON.stringify(obj))
  } catch {
    // Ignore storage errors
  }
}

export function NotificationProvider({ children }) {
  const { user, registerBeforeLogout } = useAuth()
  const { activeSchedule } = useSchedules()
  const userId = user?.userID ?? null
  const scheduleId = activeSchedule?.scheduleID ?? null

  const [capabilities, setCapabilities] = useState(detectNotificationCapabilities)
  const [permission, setPermission] = useState(() => getPermissionState(detectNotificationCapabilities()))
  const [pushSubscribed, setPushSubscribed] = useState(false)
  const [vapidConfigured, setVapidConfigured] = useState(null)
  const [soundEnabled, setSoundEnabledState] = useState(isSoundEnabled)
  const [busy, setBusy] = useState(false)
  const [dialogOpen, setDialogOpen] = useState(false)
  const [toasts, setToasts] = useState([])

  const seenAlertsRef = useRef(readStoredDedupeKeys())
  const toastTimersRef = useRef(new Map())
  const snoozeTimersRef = useRef(new Set())
  const toastsRef = useRef(toasts)
  const pushSubscribedRef = useRef(pushSubscribed)
  const userIdRef = useRef(userId)

  useEffect(() => {
    toastsRef.current = toasts
  }, [toasts])

  useEffect(() => {
    pushSubscribedRef.current = pushSubscribed
  }, [pushSubscribed])

  useEffect(() => {
    userIdRef.current = userId
  }, [userId])

  const markSeen = useCallback((dedupeKey) => {
    const map = seenAlertsRef.current
    if (map.has(dedupeKey)) return false
    map.set(dedupeKey, Date.now())
    if (map.size > 200) {
      const oldestKey = map.keys().next().value
      if (oldestKey !== undefined) map.delete(oldestKey)
    }
    persistDedupeKeys(map)
    return true
  }, [])

  const dismissToast = useCallback((id) => {
    const timer = toastTimersRef.current.get(id)
    if (timer) {
      clearTimeout(timer)
      toastTimersRef.current.delete(id)
    }
    setToasts((prev) => prev.filter((t) => t.id !== id))
  }, [])

  const pushToast = useCallback(
    ({
      title,
      body,
      startsAt = null,
      blockId = null,
      reminderId = null,
      blockType = null,
      anchor = 'START',
      sticky = false,
      snoozeCount = 0,
    }) => {
      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`
      const nextToast = {
        id,
        title: title || 'StudyFlow Reminder',
        body: body || 'You have an upcoming scheduled block.',
        startsAt,
        blockId,
        reminderId,
        blockType,
        anchor,
        sticky: Boolean(sticky),
        snoozeCount,
      }
      setToasts((prev) => {
        // Never drop an active sticky alarm when normal toasts arrive.
        const stickyToasts = prev.filter((t) => t.sticky)
        const normalToasts = prev.filter((t) => !t.sticky)
        return sticky
          ? [...normalToasts.slice(-2), ...stickyToasts, nextToast]
          : [...stickyToasts, ...normalToasts.slice(-2), nextToast]
      })
      if (!sticky) {
        const timer = setTimeout(() => {
          toastTimersRef.current.delete(id)
          setToasts((prev) => prev.filter((t) => t.id !== id))
        }, TOAST_AUTO_DISMISS_MS)
        toastTimersRef.current.set(id, timer)
      }
    },
    [],
  )

  // Single decision point used by BOTH Service Worker pushes and the 30s foreground poll.
  const routeReminder = useCallback(
    (info) => {
      const sticky = shouldRingPersistently(info.blockType)
      pushToast({ ...info, sticky, snoozeCount: info.snoozeCount ?? 0 })
      if (!sticky) {
        playReminderChime()
      }
    },
    [pushToast],
  )

  const snoozeToast = useCallback(
    (id) => {
      const target = toastsRef.current.find((t) => t.id === id)
      setToasts((prev) => prev.filter((t) => t.id !== id))
      if (!target || target.snoozeCount >= MAX_SNOOZES) return

      const nextCount = target.snoozeCount + 1
      const snoozeTimer = window.setTimeout(() => {
        snoozeTimersRef.current.delete(snoozeTimer)
        pushToast({
          title: target.title,
          body: target.body,
          startsAt: target.startsAt,
          blockId: target.blockId,
          reminderId: target.reminderId,
          blockType: target.blockType,
          anchor: target.anchor,
          sticky: true,
          snoozeCount: nextCount,
        })
      }, SNOOZE_DELAY_MS)
      snoozeTimersRef.current.add(snoozeTimer)
    },
    [pushToast],
  )

  // Single source of truth for the looping alarm sound:
  // rings whenever at least one sticky toast is visible, stops the moment the last one closes.
  const hasStickyToast = toasts.some((t) => t.sticky)
  useEffect(() => {
    if (hasStickyToast) {
      startAlarmLoop()
    } else {
      stopAlarmLoop()
    }
    return () => stopAlarmLoop()
  }, [hasStickyToast])

  useEffect(() => {
    const timers = toastTimersRef.current
    const snoozes = snoozeTimersRef.current
    return () => {
      for (const timer of timers.values()) clearTimeout(timer)
      timers.clear()
      for (const timer of snoozes) clearTimeout(timer)
      snoozes.clear()
      stopAlarmLoop()
    }
  }, [])

  // Unlock Web Audio on the user's very first click/tap/keypress anywhere in the app,
  // so browser autoplay rules don't silently mute ringing alarms later.
  useEffect(() => {
    function handleFirstGesture() {
      unlockAudio()
    }
    window.addEventListener('pointerdown', handleFirstGesture, { once: true, passive: true })
    window.addEventListener('keydown', handleFirstGesture, { once: true, passive: true })
    return () => {
      window.removeEventListener('pointerdown', handleFirstGesture)
      window.removeEventListener('keydown', handleFirstGesture)
    }
  }, [])

  // Silently sync existing subscription & VAPID status on login (never triggers permission prompt).
  useEffect(() => {
    if (!userId) return undefined
    let cancelled = false

    const caps = detectNotificationCapabilities()
    const perm = getPermissionState(caps)

    if (perm === 'granted') {
      syncExistingSubscriptionForUser(userId).then((res) => {
        if (cancelled) return
        setCapabilities(caps)
        setPermission(res.permission)
        setPushSubscribed(Boolean(res.subscribed))
        setVapidConfigured(res.vapidConfigured)
      })
    } else if (caps.supported) {
      pushApi
        .getVapidPublicKey()
        .then((vapid) => {
          if (cancelled) return
          setCapabilities(caps)
          setPermission(perm)
          setPushSubscribed(false)
          setVapidConfigured(vapid.configured)
        })
        .catch(() => {
          // Keep null when backend is unreachable
        })
    }

    return () => {
      cancelled = true
    }
  }, [userId])

  // Register pre-logout cleanup so shared devices unsubscribe the current user's endpoint on logout.
  useEffect(() => {
    if (!userId || !registerBeforeLogout) return undefined
    return registerBeforeLogout(async () => {
      await unsubscribeDeviceForUser(userId)
      setPushSubscribed(false)
    })
  }, [userId, registerBeforeLogout])

  // Listen for Service Worker REMINDER_PUSH messages when the tab is in the foreground.
  useEffect(() => {
    if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) return undefined

    function handleSwMessage(event) {
      if (event.data?.type !== 'REMINDER_PUSH') return
      const payload = event.data.payload || {}
      const dedupeKey = extractDedupeKeyFromPayload(payload)
      if (!markSeen(dedupeKey)) return

      routeReminder({
        title: payload.title,
        body: payload.body,
        startsAt: payload.startsAt ?? null,
        blockId: payload.blockId ?? null,
        reminderId: payload.reminderId ?? null,
        blockType: payload.blockType ?? null,
        anchor: payload.anchor ?? 'START',
      })
    }

    navigator.serviceWorker.addEventListener('message', handleSwMessage)
    return () => {
      navigator.serviceWorker.removeEventListener('message', handleSwMessage)
    }
  }, [markSeen, routeReminder])

  // Lightweight foreground monitor:
  // Polls active schedule blocks + reminders every 15s while the tab is visible so in-app pop-ups
  // and ringing alarms always fire even if OS notification permission isn't granted yet.
  useEffect(() => {
    if (!userId || !scheduleId) return undefined

    let cancelled = false
    let intervalId = null
    let inFlight = false

    async function checkDueReminders() {
      if (cancelled || inFlight || document.visibilityState !== 'visible') return
      inFlight = true

      try {
        const [blocks, reminders] = await Promise.all([
          blocksApi.listBlocks(scheduleId),
          pushApi.listScheduleReminders(scheduleId),
        ])
        if (cancelled || !Array.isArray(blocks) || !Array.isArray(reminders)) return

        const blockById = new Map(blocks.map((b) => [b.blockID, b]))
        const now = new Date()
        const nowMs = now.getTime()
        const delayMs = pushSubscribedRef.current ? PUSH_FALLBACK_DELAY_MS : 0

        for (const reminder of reminders) {
          if (!reminder || reminder.reminderID == null || reminder.offsetMinutes < 0) continue
          const block = blockById.get(reminder.blockID)
          if (!block) continue

          // TODO(you) — Step 4: Mirror the backend's START vs END anchor logic here!
          // Check `const isEnd = (reminder.anchor || 'START').toUpperCase() === 'END'`
          // Pick `block.endTime` when `isEnd` is true, else `block.startTime`,
          // and pass `isEnd` into `buildReminderCopy(...)` so END reminders say "Finished" / "Ends in ...".
          const isEnd = (reminder.anchor || 'START').toUpperCase() === 'END'
          const targetDay = parseDayIndex(block.dayOfWeek)
          const targetMin = toMinutes(isEnd ? block.endTime : block.startTime)
          if (targetDay === null || Number.isNaN(targetMin)) continue

          const lastTriggeredDate = normalizeDateString(reminder.lastTriggeredForDate)

          // Match backend recurrence lookahead (today, +1 day, +2 days) for offsets up to 1440m+.
          for (let dayOffset = 0; dayOffset <= 2; dayOffset += 1) {
            const occDate = new Date(
              now.getFullYear(),
              now.getMonth(),
              now.getDate() + dayOffset,
            )
            if (occDate.getDay() !== targetDay) continue

            const occDateStr = formatLocalDate(occDate)
            const startsAt = new Date(
              occDate.getFullYear(),
              occDate.getMonth(),
              occDate.getDate(),
              Math.floor(targetMin / 60),
              targetMin % 60,
              0,
              0,
            )
            const triggerMs = startsAt.getTime() - reminder.offsetMinutes * 60_000
            const windowStart = triggerMs + delayMs
            const windowEnd = triggerMs + GRACE_WINDOW_MS

            if (nowMs < windowStart || nowMs >= windowEnd) continue

            const dedupeKey = `reminder:${reminder.reminderID}:${occDateStr}`
            const alreadyDispatchedByBackend = lastTriggeredDate === occDateStr
            const sticky = shouldRingPersistently(block.blockType)

            // If backend already pushed a normal (non-sticky) reminder, avoid double-notifying.
            // For sticky alarms, still show the in-tab ringing pop-up if this tab hasn't seen it yet.
            if (alreadyDispatchedByBackend && !sticky) {
              markSeen(dedupeKey)
              break
            }

            if (!markSeen(dedupeKey)) break

            const { title, body } = buildReminderCopy(block, reminder.offsetMinutes, targetMin, isEnd)
            const tag = `studyflow-reminder-${reminder.reminderID}-${occDateStr}`

            routeReminder({
              title,
              body,
              startsAt: startsAt.toISOString(),
              blockId: block.blockID,
              reminderId: reminder.reminderID,
              blockType: block.blockType ?? null,
              anchor: isEnd ? 'END' : 'START',
            })

            // Only show a local OS notification if the backend did NOT already send a Web Push.
            if (!alreadyDispatchedByBackend) {
              showLocalNotification({
                title,
                body,
                tag,
                url: '/',
                blockId: block.blockID,
                reminderId: reminder.reminderID,
                startsAt: startsAt.toISOString(),
                sticky,
              })
            }
            break
          }
        }
      } catch {
        // Silent fallback failure; next visible tick or visibilitychange will retry.
      } finally {
        inFlight = false
      }
    }

    function startPolling() {
      if (intervalId !== null) return
      checkDueReminders()
      intervalId = window.setInterval(checkDueReminders, POLL_INTERVAL_MS)
    }

    function stopPolling() {
      if (intervalId !== null) {
        clearInterval(intervalId)
        intervalId = null
      }
    }

    function handleVisibilityChange() {
      const caps = detectNotificationCapabilities()
      setCapabilities(caps)
      setPermission(getPermissionState(caps))

      if (document.visibilityState === 'visible') {
        startPolling()
      } else {
        stopPolling()
      }
    }

    if (document.visibilityState === 'visible') {
      startPolling()
    }

    document.addEventListener('visibilitychange', handleVisibilityChange)
    return () => {
      cancelled = true
      stopPolling()
      document.removeEventListener('visibilitychange', handleVisibilityChange)
    }
  }, [userId, scheduleId, markSeen, routeReminder])

  const enableAlerts = useCallback(async () => {
    if (!userIdRef.current) return { ok: false, message: 'Sign in first to enable alerts.' }
    await unlockAudio()
    setBusy(true)
    try {
      const result = await enableNotificationsForUser(userIdRef.current)
      const caps = detectNotificationCapabilities()
      setCapabilities(caps)
      setPermission(result.permission)
      setPushSubscribed(Boolean(result.subscribed))
      if (result.vapidConfigured !== null) {
        setVapidConfigured(result.vapidConfigured)
      }
      return {
        ok: result.permission === 'granted',
        subscribed: Boolean(result.subscribed),
        message: result.message,
      }
    } catch (err) {
      return {
        ok: false,
        subscribed: false,
        message: err?.message || 'Could not enable push notifications.',
      }
    } finally {
      setBusy(false)
    }
  }, [])

  const disableAlerts = useCallback(async () => {
    if (!userIdRef.current) return { ok: false, message: 'Not signed in.' }
    setBusy(true)
    try {
      await unsubscribeDeviceForUser(userIdRef.current)
      setPushSubscribed(false)
      return { ok: true, message: 'Push alerts disabled for this device.' }
    } catch (err) {
      return {
        ok: false,
        message: err?.message || 'Could not disable push alerts.',
      }
    } finally {
      setBusy(false)
    }
  }, [])

  const toggleSound = useCallback(async (nextValue) => {
    const enabled = typeof nextValue === 'boolean' ? nextValue : !isSoundEnabled()
    persistSoundEnabled(enabled)
    setSoundEnabledState(enabled)
    if (enabled) {
      await unlockAudio()
    }
  }, [])

  const testSound = useCallback(async () => {
    await unlockAudio()
    const played = await playReminderChime({ force: true })
    if (played) {
      return { ok: true, message: 'Played local reminder chime.' }
    }
    return {
      ok: false,
      message: 'Browser blocked audio playback. Try tapping again with device sound unmuted.',
    }
  }, [])

  const testPush = useCallback(async () => {
    if (!userIdRef.current) {
      return { ok: false, message: 'Sign in first to test push notifications.' }
    }
    const caps = detectNotificationCapabilities()
    const currentPerm = getPermissionState(caps)
    setCapabilities(caps)
    setPermission(currentPerm)

    if (currentPerm === 'ios-install-required') {
      return {
        ok: false,
        message: 'Install StudyFlow to your Home Screen on iOS before testing Web Push.',
      }
    }
    if (currentPerm === 'unsupported') {
      return {
        ok: false,
        message: caps.isSecureContext
          ? 'Web Push is not supported in this browser.'
          : 'Web Push requires HTTPS (or localhost).',
      }
    }
    if (currentPerm === 'denied') {
      return {
        ok: false,
        message: 'Notifications are blocked in browser settings. Unblock them first.',
      }
    }
    if (currentPerm !== 'granted' || !pushSubscribedRef.current) {
      if (vapidConfigured === false) {
        return {
          ok: false,
          message: 'Server Web Push (VAPID) is not configured. Configure VAPID keys on the backend to test push.',
        }
      }
      return {
        ok: false,
        message: 'Enable Alerts first so this device has an active push subscription.',
      }
    }

    await unlockAudio()
    setBusy(true)
    try {
      const summary = await pushApi.sendTestPush(userIdRef.current)
      if (!summary?.pushEnabled) {
        setVapidConfigured(false)
        return {
          ok: false,
          message: 'Server Web Push (VAPID) is not configured.',
        }
      }
      if (summary.delivered > 0) {
        return {
          ok: true,
          message: `Test push sent (${summary.delivered} device${summary.delivered === 1 ? '' : 's'} reached).`,
        }
      }
      if (summary.attempted === 0) {
        setPushSubscribed(false)
        return {
          ok: false,
          message: 'No active push subscription found on the server. Tap Enable Alerts to subscribe.',
        }
      }
      return {
        ok: false,
        message: 'Push delivery failed. Try disabling and re-enabling alerts on this device.',
      }
    } catch (err) {
      if (err instanceof ApiError && err.status === 503) {
        setVapidConfigured(false)
        return {
          ok: false,
          message: err.message || 'Server Web Push (VAPID) is not configured.',
        }
      }
      return {
        ok: false,
        message: err?.message || 'Failed to send test push notification.',
      }
    } finally {
      setBusy(false)
    }
  }, [vapidConfigured])

  const openDialog = useCallback(() => setDialogOpen(true), [])
  const closeDialog = useCallback(() => setDialogOpen(false), [])

  const alertsActive = permission === 'granted' && (pushSubscribed || vapidConfigured === false)

  const value = useMemo(
    () => ({
      capabilities,
      permission,
      pushSubscribed,
      vapidConfigured,
      soundEnabled,
      busy,
      dialogOpen,
      toasts,
      alertsActive,
      openDialog,
      closeDialog,
      enableAlerts,
      disableAlerts,
      toggleSound,
      testSound,
      testPush,
      dismissToast,
      snoozeToast,
      maxSnoozes: MAX_SNOOZES,
    }),
    [
      capabilities,
      permission,
      pushSubscribed,
      vapidConfigured,
      soundEnabled,
      busy,
      dialogOpen,
      toasts,
      alertsActive,
      openDialog,
      closeDialog,
      enableAlerts,
      disableAlerts,
      toggleSound,
      testSound,
      testPush,
      dismissToast,
      snoozeToast,
    ],
  )

  return <NotificationContext.Provider value={value}>{children}</NotificationContext.Provider>
}

// eslint-disable-next-line react-refresh/only-export-components
export function useNotifications() {
  const ctx = useContext(NotificationContext)
  if (!ctx) throw new Error('useNotifications must be used inside <NotificationProvider>')
  return ctx
}
