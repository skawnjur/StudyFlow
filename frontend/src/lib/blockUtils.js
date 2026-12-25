// Shared constants + helpers for the weekly grid and the block dialog.

export const START_HOUR = 7 // grid starts at 7 AM
export const END_HOUR = 21 // ...and ends at 9 PM
export const HOUR_PX = 40 // height of one hour row // CHANGED: 56 -> 40 to match the Figma row height
export const MIN_BLOCK_PX = 24 // minimum visual height so short timed blocks never clip text
export const QUICK_MAX_MINUTES = 30 // short non-class blocks (<= 30 min) go to the top Quick strip

export const DAYS = [
  { key: 'MON', short: 'MON', long: 'Monday' },
  { key: 'TUE', short: 'TUE', long: 'Tuesday' },
  { key: 'WED', short: 'WED', long: 'Wednesday' },
  { key: 'THU', short: 'THU', long: 'Thursday' },
  { key: 'FRI', short: 'FRI', long: 'Friday' },
  { key: 'SAT', short: 'SAT', long: 'Saturday' },
  { key: 'SUN', short: 'SUN', long: 'Sunday' },
]

// Category -> default color (blue CLASS, green STUDY, purple PERS, like the Figma design)
export const TYPES = [
  { key: 'CLASS', label: 'Class', color: '#3B82F6' },
  { key: 'STUDY', label: 'Study', color: '#10B981' },
  { key: 'PERSONAL', label: 'Personal', color: '#8B5CF6' },
]

export const PRIORITIES = ['HIGH', 'MED', 'LOW']

export const SWATCHES = ['#3B82F6', '#10B981', '#8B5CF6', '#F59E0B', '#EF4444', '#EC4899', '#14B8A6', '#64748B']

export function typeInfo(key) {
  return TYPES.find((t) => t.key === key) ?? TYPES[0]
}

export function safeColor(hex, type) {
  return /^#[0-9a-f]{6}$/i.test(hex ?? '') ? hex : typeInfo(type).color
}

// The backend sends "09:00:00" (or [9, 0] depending on Jackson settings). Returns minutes since midnight, or NaN.
export function toMinutes(v) {
  if (Array.isArray(v)) return v[0] * 60 + (v[1] ?? 0)
  if (typeof v !== 'string') return NaN
  const [h, m] = v.split(':').map(Number)
  return h * 60 + (m || 0)
}

const pad = (n) => String(n).padStart(2, '0')

// minutes -> "HH:mm" (value for <input type="time">)
export function minutesToInput(min) {
  return `${pad(Math.floor(min / 60))}:${pad(min % 60)}`
}

export function toInputTime(v) {
  const m = toMinutes(v)
  return Number.isNaN(m) ? '' : minutesToInput(m)
}

// minutes -> "10:30 AM"
export function formatTime(min) {
  const h = Math.floor(min / 60) % 24
  const m = min % 60
  const h12 = h % 12 === 0 ? 12 : h % 12
  return `${h12}:${pad(m)} ${h < 12 ? 'AM' : 'PM'}`
}

// Duration in minutes, supporting overnight ranges (e.g. 23:00 -> 01:00 = 120 min)
export function blockDuration(startMin, endMin) {
  if (Number.isNaN(startMin) || Number.isNaN(endMin) || startMin === endMin) return 0
  return endMin > startMin ? endMin - startMin : endMin + 24 * 60 - startMin
}

// Formats "11:00 PM - 1:00 AM (+1d)" when crossing midnight (00:00 stays "12:00 AM")
export function formatTimeRange(startMin, endMin) {
  if (Number.isNaN(startMin) || Number.isNaN(endMin)) return ''
  const overnight = endMin < startMin && endMin > 0
  return `${formatTime(startMin)} - ${formatTime(endMin)}${overnight ? ' (+1d)' : ''}`
}

export function hourLabel(h) {
  const h12 = h % 12 === 0 ? 12 : h % 12
  return `${h12} ${h < 12 ? 'AM' : 'PM'}`
}

// Monday-based current week: which column is today, and the date number of each day.
export function currentWeek() {
  const now = new Date()
  const todayIndex = (now.getDay() + 6) % 7
  const monday = new Date(now)
  monday.setDate(now.getDate() - todayIndex)
  const dates = DAYS.map((_, i) => {
    const d = new Date(monday)
    d.setDate(monday.getDate() + i)
    return d.getDate()
  })
  return { todayIndex, dates }
}

// Default visible grid is 7 AM - 9 PM; expands automatically when blocks exist earlier or later.
export function gridBounds(blocks) {
  let startHour = START_HOUR
  let endHour = END_HOUR
  for (const b of blocks) {
    const s = toMinutes(b.startTime)
    const e = toMinutes(b.endTime)
    if (Number.isNaN(s) || Number.isNaN(e) || e <= s) continue
    startHour = Math.min(startHour, Math.floor(s / 60))
    endHour = Math.max(endHour, Math.ceil(e / 60))
  }
  return {
    startHour: Math.max(0, startHour),
    endHour: Math.min(24, endHour),
  }
}

// Non-class blocks that are short (<= 30 min) or outside main grid hours (before 7 AM / after 9 PM)
// live in the top "Quick" strip so they never get clipped or stretch the grid with empty rows.
export function isQuickBlock(block) {
  if (block.blockType === 'CLASS') return false
  const s = toMinutes(block.startTime)
  const e = toMinutes(block.endTime)
  const duration = blockDuration(s, e)
  if (duration <= 0) return false
  const crossesMidnight = e < s
  return crossesMidnight || duration <= QUICK_MAX_MINUTES || s < START_HOUR * 60 || e > END_HOUR * 60
}

export function splitQuickBlocks(blocks) {
  const quickBlocks = []
  const gridBlocks = []
  for (const b of blocks) {
    if (isQuickBlock(b)) quickBlocks.push(b)
    else gridBlocks.push(b)
  }
  quickBlocks.sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime) || toMinutes(a.endTime) - toMinutes(b.endTime))
  return { quickBlocks, gridBlocks }
}

// Places one day's blocks on the grid. Blocks that overlap in time (or visually due to MIN_BLOCK_PX)
// are put side by side in "lanes". Returns [{ block, start, end, lane, lanes }] clamped to [startHour, endHour].
export function layoutDay(blocks, startHour = START_HOUR, endHour = END_HOUR) {
  const lo = startHour * 60
  const hi = endHour * 60
  const minVisualMin = Math.ceil((MIN_BLOCK_PX / HOUR_PX) * 60)
  const items = blocks
    .map((block) => ({
      block,
      start: Math.max(toMinutes(block.startTime), lo),
      end: Math.min(toMinutes(block.endTime), hi),
    }))
    .filter((it) => it.end > it.start) // also drops blocks with unreadable times (NaN)
    .sort((a, b) => a.start - b.start || a.end - b.end)

  const out = []
  let cluster = []
  let laneEnds = []
  let clusterEnd = 0

  const flush = () => {
    cluster.forEach((it) => out.push({ ...it, lanes: laneEnds.length }))
    cluster = []
    laneEnds = []
    clusterEnd = 0
  }

  for (const it of items) {
    const visualEnd = Math.max(it.end, it.start + minVisualMin)
    if (cluster.length && it.start >= clusterEnd) flush()
    let lane = laneEnds.findIndex((end) => end <= it.start)
    if (lane === -1) {
      lane = laneEnds.length
      laneEnds.push(visualEnd)
    } else {
      laneEnds[lane] = visualEnd
    }
    cluster.push({ ...it, lane })
    clusterEnd = Math.max(clusterEnd, visualEnd)
  }
  flush()
  return out
}
