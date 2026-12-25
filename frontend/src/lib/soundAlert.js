// Zero-dependency Web Audio API reminder chime with persisted mute preference.

const SOUND_STORAGE_KEY = 'studyflow.soundEnabled'

let audioCtx = null

function getAudioContextConstructor() {
  if (typeof window === 'undefined') return null
  return window.AudioContext || window.webkitAudioContext || null
}

function getOrCreateContext() {
  if (audioCtx && audioCtx.state !== 'closed') return audioCtx
  const Ctor = getAudioContextConstructor()
  if (!Ctor) return null
  try {
    audioCtx = new Ctor()
    return audioCtx
  } catch {
    return null
  }
}

export function isSoundEnabled() {
  try {
    const raw = localStorage.getItem(SOUND_STORAGE_KEY)
    return raw === null ? true : raw !== 'false'
  } catch {
    return true
  }
}

export function setSoundEnabled(enabled) {
  try {
    localStorage.setItem(SOUND_STORAGE_KEY, String(Boolean(enabled)))
  } catch {
    // Ignore storage failures (e.g. private browsing restrictions)
  }
}

// Call during a user gesture (button tap) so mobile browsers unlock Web Audio playback.
export async function unlockAudio() {
  const ctx = getOrCreateContext()
  if (!ctx) return false
  try {
    if (ctx.state === 'suspended') {
      await ctx.resume()
    }
    return ctx.state === 'running'
  } catch {
    return false
  }
}

// Synthesizes a clean rising notification chime (or a louder, sharper alarm tone when alarm = true).
// Safely catches browser autoplay blocks and never throws.
export async function playReminderChime({ force = false, alarm = false } = {}) {
  if (!force && !isSoundEnabled()) return false

  const ctx = getOrCreateContext()
  if (!ctx) return false

  try {
    if (ctx.state === 'suspended') {
      await ctx.resume()
    }
    if (ctx.state !== 'running') return false

    const now = ctx.currentTime
    const notes = alarm
      ? [
          { freq: 880, start: now, duration: 0.16, gain: 0.30 },
          { freq: 1174.66, start: now + 0.18, duration: 0.16, gain: 0.32 },
          { freq: 1318.51, start: now + 0.36, duration: 0.24, gain: 0.32 },
        ]
      : [
          { freq: 880, start: now, duration: 0.18, gain: 0.16 }, // A5
          { freq: 1174.66, start: now + 0.14, duration: 0.28, gain: 0.18 }, // D6
        ]

    for (const note of notes) {
      const osc = ctx.createOscillator()
      const env = ctx.createGain()

      osc.type = alarm ? 'triangle' : 'sine'
      osc.frequency.setValueAtTime(note.freq, note.start)

      env.gain.setValueAtTime(0.0001, note.start)
      env.gain.exponentialRampToValueAtTime(note.gain, note.start + 0.015)
      env.gain.exponentialRampToValueAtTime(0.0001, note.start + note.duration)

      osc.connect(env)
      env.connect(ctx.destination)

      osc.start(note.start)
      osc.stop(note.start + note.duration + 0.02)
    }

    return true
  } catch {
    return false
  }
}

let alarmIntervalId = null

// Repeats the alarm tone every intervalMs until stopAlarmLoop() is called.
// Always clears any previous interval first so two alarms never overlap.
export function startAlarmLoop({ intervalMs = 1500 } = {}) {
  stopAlarmLoop()
  playReminderChime({ force: true, alarm: true })
  alarmIntervalId = window.setInterval(() => {
    playReminderChime({ force: true, alarm: true })
  }, intervalMs)
}

export function stopAlarmLoop() {
  if (alarmIntervalId !== null) {
    clearInterval(alarmIntervalId)
    alarmIntervalId = null
  }
}
