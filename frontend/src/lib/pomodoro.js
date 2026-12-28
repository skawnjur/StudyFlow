// Pure Pomodoro timer helpers (no React, no DOM, no side effects).
// Because every function takes `now` as an input, timing math is easy to test and debug.

export const PRESETS = {
  '25-5': {
    key: '25-5',
    label: '25 / 5 Classic',
    focusMin: 25,
    shortBreakMin: 5,
    longBreakMin: 15,
    longEvery: 4,
  },
  '45-10': {
    key: '45-10',
    label: '45 / 10 Deep Focus',
    focusMin: 45,
    shortBreakMin: 10,
    longBreakMin: 20,
    longEvery: 3,
  },
  'lite-20': {
    key: 'lite-20',
    label: 'Lite 20m',
    focusMin: 20,
    shortBreakMin: 0,
    longBreakMin: 0,
    longEvery: 1,
    isLite: true,
  },
}

export function getPreset(presetKey) {
  return PRESETS[presetKey] ?? PRESETS['25-5']
}

// Formats milliseconds into "MM:SS" (e.g., 1500000 -> "25:00").
export function formatMMSS(ms) {
  const totalSeconds = Math.max(0, Math.ceil(ms / 1000))
  const minutes = Math.floor(totalSeconds / 60)
  const seconds = totalSeconds % 60
  return `${String(minutes).padStart(2, '0')}:${String(seconds).padStart(2, '0')}`
}

// Builds the full Pomodoro phase list for a block's duration, alternating FOCUS and BREAK phases.
export function buildPlan(totalMinutes, presetKey = '25-5') {
  const preset = getPreset(presetKey)
  // Lite Mode is always a single low-pressure 20-minute sprint (never split into breaks).
  if (preset.isLite) {
    return [{ type: 'FOCUS', label: 'Lite Focus · 20m', minutes: preset.focusMin }]
  }
  let remaining = Math.max(1, Number(totalMinutes) || preset.focusMin)
  const phases = []
  let focusCount = 0

  while (remaining > 0) {
    focusCount++
    const focusLen = Math.min(preset.focusMin, remaining)
    phases.push({ type: 'FOCUS', label: '', minutes: focusLen })
    remaining -= focusLen

    if (remaining <= 0) break

    const isLong = focusCount % preset.longEvery === 0
    const breakLen = Math.min(
      isLong ? preset.longBreakMin : preset.shortBreakMin,
      remaining,
    )

    if (remaining - breakLen <= 0) break
    phases.push({
      type: isLong ? 'LONG_BREAK' : 'SHORT_BREAK',
      label: isLong ? 'Long Break' : 'Short Break',
      minutes: breakLen,
    })
    remaining -= breakLen
  }

  let idx = 0
  return phases.map((p) =>
    p.type === 'FOCUS' ? { ...p, label: `Focus ${++idx} of ${focusCount}` } : p
  )
}





// Creates a plain JSON-safe session object we can store in localStorage.
export function createSession(block, presetKey = '25-5', durationMinutes = null, endsAt = null, now = Date.now()) {
  const preset = getPreset(presetKey)
  const fullCycleMin =
    preset.focusMin * preset.longEvery + preset.shortBreakMin * (preset.longEvery - 1)
  const totalMin = preset.isLite
    ? preset.focusMin
    : durationMinutes && durationMinutes > 0
      ? durationMinutes
      : fullCycleMin
  const plan = buildPlan(totalMin, preset.key)
  const blockId = block?.blockID ?? block?.blockId ?? null
  return {
    blockId,
    blockTitle: (block?.title || block?.courseCode || 'Study Session').trim(),
    // Keep a tiny JSON-safe snapshot of the block so Phase 3 reschedule can read it after a reload.
    block: blockId
      ? {
          blockID: blockId,
          blockType: block?.blockType ?? 'STUDY',
          courseCode: block?.courseCode ?? '',
          title: block?.title ?? '',
          dayOfWeek: block?.dayOfWeek ?? null,
          startTime: block?.startTime ?? null,
          endTime: block?.endTime ?? null,
        }
      : null,
    presetKey: preset.key,
    isLite: Boolean(preset.isLite),
    startedAt: now,
    pausedAt: null,
    pausedMs: 0,
    // Lite Mode never clips to the saved TimeBlock.endTime or mutates the block in MySQL.
    endsAt: preset.isLite ? null : endsAt,
    plan,
  }
}

// Calculates where the timer is right now from timestamps (accurate across reloads/sleep).
export function getProgress(session, now = Date.now()) {
  if (!session || !Array.isArray(session.plan) || session.plan.length === 0) {
    return null
  }

  const effectiveNow = session.pausedAt ?? now
  const elapsedMs = Math.max(0, effectiveNow - session.startedAt - (session.pausedMs || 0))

  let cursor = elapsedMs
  for (let i = 0; i < session.plan.length; i++) {
    const phase = session.plan[i]
    const totalMs = phase.minutes * 60_000
    if (cursor < totalMs) {
      const remainingMs = totalMs - cursor
      return {
        phaseIndex: i,
        phase,
        remainingMs,
        totalMs,
        ratio: totalMs > 0 ? remainingMs / totalMs : 0,
        isPaused: Boolean(session.pausedAt),
        isFinished: false,
      }
    }
    cursor -= totalMs
  }

  const lastIndex = session.plan.length - 1
  const lastPhase = session.plan[lastIndex]
  return {
    phaseIndex: lastIndex,
    phase: lastPhase,
    remainingMs: 0,
    totalMs: lastPhase.minutes * 60_000,
    ratio: 0,
    isPaused: Boolean(session.pausedAt),
    isFinished: true,
  }
}

// Returns true when the block has at least 1 checklist item and every item is completed.
export function canFinishEarly(notes) {
  return Array.isArray(notes) && notes.length > 0 && notes.every((n) => Boolean(n.completed ?? n.isCompleted))
}

// Builds a short end-of-block checklist summary for banners and alarms.
export function formatChecklistRecap(notes) {
  if (!Array.isArray(notes) || notes.length === 0) return ''
  const done = notes.filter((n) => Boolean(n.completed ?? n.isCompleted)).length
  if (notes.length === done) {return 'All tasks done ✅'}
  const word = notes.length === 1 ? 'task' : 'tasks'
  return `${done}/${notes.length} ${word} done`
}
