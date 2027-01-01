// Shared constants + helpers for the weekly grid and the block dialog.

export const START_HOUR = 7 // grid starts at 7 AM
export const END_HOUR = 22 // ...and ends at 10 PM (last row is 9 PM – 10 PM)
export const HOUR_PX = 56 // height of one hour row so 1h blocks fit code + title + time with breathing room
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

// Category -> default color (Crisp Utility palette per PRODUCT.md: slate CLASS, indigo STUDY, amber PERSONAL)
export const TYPES = [
  { key: 'CLASS', label: 'Class', color: '#71717A' },
  { key: 'STUDY', label: 'Study', color: '#4F46E5' },
  { key: 'PERSONAL', label: 'Personal', color: '#D97706' },
]

export const PRIORITIES = ['HIGH', 'MED', 'LOW']

export const SWATCHES = ['#71717A', '#4F46E5', '#D97706', '#059669', '#3B82F6', '#DC2626', '#EC4899', '#0D9488']

export const SWATCH_NAMES = {
  '#71717A': 'Slate',
  '#4F46E5': 'Indigo',
  '#D97706': 'Amber',
  '#059669': 'Emerald',
  '#3B82F6': 'Blue',
  '#DC2626': 'Red',
  '#EC4899': 'Pink',
  '#0D9488': 'Teal',
}

export function typeInfo(key) {
  const normalized = normalizeBlockType(key)
  return TYPES.find((t) => t.key === normalized) ?? TYPES[0]
}

export function safeColor(hex, type) {
  return /^#[0-9a-f]{6}$/i.test(hex ?? '') ? hex : typeInfo(type).color
}

// The backend sends "09:00:00" (or [9, 0] depending on Jackson settings). Returns minutes since midnight, or NaN.
export function toMinutes(v) {
  if (Array.isArray(v)) {
    const h = Number(v[0])
    const m = v.length > 1 ? Number(v[1]) : 0
    if (!Number.isInteger(h) || !Number.isInteger(m) || h < 0 || h > 23 || m < 0 || m > 59) return NaN
    return h * 60 + m
  }
  if (typeof v !== 'string') return NaN
  const match = /^(\d{1,2}):(\d{2})(?::\d{2}(?:\.\d+)?)?$/.exec(v.trim())
  if (!match) return NaN
  const h = Number(match[1])
  const m = Number(match[2])
  if (h < 0 || h > 23 || m < 0 || m > 59) return NaN
  return h * 60 + m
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
  return `${formatTime(startMin)} – ${formatTime(endMin)}${overnight ? ' (+1d)' : ''}`
}

export function hourLabel(h) {
  const h12 = h % 12 === 0 ? 12 : h % 12
  return `${h12} ${h < 12 ? 'AM' : 'PM'}`
}

const SHORT_MONTH = new Intl.DateTimeFormat('en-US', { month: 'short' })

// Monday-based current week: today's index, date numbers, short day labels ("Dec 23"), and a week range label.
export function currentWeek(referenceDate = new Date()) {
  const now = referenceDate instanceof Date ? referenceDate : new Date()
  const todayIndex = (now.getDay() + 6) % 7
  const dayDates = DAYS.map((_, i) => new Date(now.getFullYear(), now.getMonth(), now.getDate() - todayIndex + i))
  const dates = dayDates.map((d) => d.getDate())
  const dayLabels = dayDates.map((d) => `${SHORT_MONTH.format(d)} ${d.getDate()}`)

  const first = dayDates[0]
  const last = dayDates[dayDates.length - 1]
  const firstMonth = SHORT_MONTH.format(first)
  const lastMonth = SHORT_MONTH.format(last)

  let rangeLabel
  if (first.getFullYear() !== last.getFullYear()) {
    rangeLabel = `${firstMonth} ${first.getDate()}, ${first.getFullYear()} – ${lastMonth} ${last.getDate()}, ${last.getFullYear()}`
  } else if (first.getMonth() !== last.getMonth()) {
    rangeLabel = `${firstMonth} ${first.getDate()} – ${lastMonth} ${last.getDate()}, ${last.getFullYear()}`
  } else {
    rangeLabel = `${firstMonth} ${first.getDate()} – ${last.getDate()}, ${last.getFullYear()}`
  }

  return { todayIndex, dates, dayLabels, rangeLabel }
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

// Weekly capacity constants (used by CapacityMeter).
export const WAKING_HOURS_PER_DAY = 16
export const WEEKLY_WAKING_MINUTES = 7 * WAKING_HOURS_PER_DAY * 60 // 6720 min = 112h
export const REALISTIC_STUDY_RATIO = 0.6
export const DAY_WAKING_MINUTES = WAKING_HOURS_PER_DAY * 60 // 960 min = 16h
export const MOST_FREE_TOLERANCE_MINUTES = 60 // days within 1h of the freest day still count as "Most free"
export const STUDY_MULTIPLIER_BY_PRIORITY = {
  HIGH: 1.5,
  MED: 1,
  LOW: 0.5,
}

// Returns how many study hours are recommended per hour of class based on priority.
export function getStudyMultiplier(priorityLevel) {
  const key = typeof priorityLevel === 'string' ? priorityLevel.trim().toUpperCase() : ''
  return STUDY_MULTIPLIER_BY_PRIORITY[key] ?? 1
}

// Normalizes backend OCR ("PERS") and frontend UI ("PERSONAL") into one consistent type key.
export function normalizeBlockType(raw) {
  const upper = typeof raw === 'string' ? raw.trim().toUpperCase() : ''
  if (upper === 'STUDY') return 'STUDY'
  if (upper === 'PERS' || upper === 'PERSONAL') return 'PERSONAL'
  return 'CLASS'
}

// Sorts and merges overlapping or adjacent [{ start, end }] intervals so time is never double-counted.
export function mergeIntervals(intervals) {
  const valid = intervals
    .filter((iv) => Number.isFinite(iv?.start) && Number.isFinite(iv?.end) && iv.end > iv.start)
    .sort((a, b) => a.start - b.start || a.end - b.end)

  if (valid.length === 0) return []

  const merged = [{ start: valid[0].start, end: valid[0].end }]
  for (let i = 1; i < valid.length; i += 1) {
    const prev = merged[merged.length - 1]
    const next = valid[i]
    if (next.start <= prev.end) {
      prev.end = Math.max(prev.end, next.end)
    } else {
      merged.push({ start: next.start, end: next.end })
    }
  }
  return merged
}

// Formats minutes into a whole-hour string (e.g. 0 -> "0h", 65 -> "1h", 90 -> "2h").
export function formatHours(minutes) {
  const rounded = Math.round(minutes / 60)
  return `${rounded}h`
}

// Formats minutes into an exact human-readable duration (e.g. 30 -> "30m", 930 -> "15h 30m", 960 -> "16h").
export function formatDuration(minutes) {
  const total = Math.max(0, Math.round(minutes))
  const h = Math.floor(total / 60)
  const m = total % 60
  if (h === 0) return `${m}m`
  if (m === 0) return `${h}h`
  return `${h}h ${m}m`
}

// Returns days tied for or within `toleranceMinutes` of the freest day, excluding completely full days.
export function getMostFreeDays(dailyFree = [], toleranceMinutes = MOST_FREE_TOLERANCE_MINUTES) {
  const maxDayFree = dailyFree.reduce((max, d) => Math.max(max, d.freeMinutes), 0)
  if (maxDayFree <= 0) return []
  const threshold = Math.max(1, maxDayFree - Math.max(0, toleranceMinutes))
  return dailyFree.filter((d) => d.freeMinutes >= threshold)
}

// Computes weekly fixed, free, realistic study capacity, and overload status across MON-SUN.
const MINUTES_PER_DAY = 24 * 60

export function computeWeeklyCapacity(blocks = []) {
  const dayIndexByKey = new Map(DAYS.map((d, i) => [d.key, i]))
  const fixedByDay = Object.fromEntries(DAYS.map((d) => [d.key, []]))
  const studyByDay = Object.fromEntries(DAYS.map((d) => [d.key, []]))

  let rawRecommendedMinutes = 0

  for (const block of blocks) {
    const dayKey = typeof block?.dayOfWeek === 'string' ? block.dayOfWeek.trim().toUpperCase() : ''
    if (!dayIndexByKey.has(dayKey)) continue
    const start = toMinutes(block.startTime)
    const end = toMinutes(block.endTime)
    if (Number.isNaN(start) || Number.isNaN(end) || end === start) continue

    const type = normalizeBlockType(block.blockType)
    if (type === 'CLASS' && end < start) continue

    const bucket = type === 'STUDY' ? studyByDay : fixedByDay
    if (end > start) {
      bucket[dayKey].push({ start, end })
    } else {
      // Overnight block (e.g. MON 23:00 -> 01:00): split at midnight so both days stay accurate.
      bucket[dayKey].push({ start, end: MINUTES_PER_DAY })
      if (end > 0) {
        const nextDayKey = DAYS[(dayIndexByKey.get(dayKey) + 1) % DAYS.length].key
        bucket[nextDayKey].push({ start: 0, end })
      }
    }

    if (type === 'CLASS') {
      rawRecommendedMinutes += (end - start) * getStudyMultiplier(block.priorityLevel)
    }
  }

  let fixedMinutes = 0
  let studyMinutes = 0
  const dailyFree = []

  for (const d of DAYS) {
    for (const iv of mergeIntervals(fixedByDay[d.key])) {
      fixedMinutes += iv.end - iv.start
    }
    for (const iv of mergeIntervals(studyByDay[d.key])) {
      studyMinutes += iv.end - iv.start
    }
    let dayBusyMinutes = 0
    for (const iv of mergeIntervals([...fixedByDay[d.key], ...studyByDay[d.key]])) {
      dayBusyMinutes += iv.end - iv.start
    }
    const dayFreeMinutes = Math.max(0, DAY_WAKING_MINUTES - dayBusyMinutes)
    dailyFree.push({
      key: d.key,
      label: d.short,
      long: d.long,
      busyMinutes: dayBusyMinutes,
      freeMinutes: dayFreeMinutes,
    })
  }

  const freeMinutes = Math.max(0, WEEKLY_WAKING_MINUTES - fixedMinutes)
  const realisticCapacityMinutes = Math.round(freeMinutes * REALISTIC_STUDY_RATIO)
  const recommendedStudyMinutes = Math.min(Math.round(rawRecommendedMinutes), realisticCapacityMinutes)
  const studyGapMinutes = Math.max(0, recommendedStudyMinutes - studyMinutes)
  const deltaMinutes = realisticCapacityMinutes - studyMinutes
  const percent =
    realisticCapacityMinutes > 0
      ? Math.round((studyMinutes / realisticCapacityMinutes) * 100)
      : studyMinutes > 0
        ? 100
        : 0

  let status = 'healthy'
  if (studyMinutes > realisticCapacityMinutes) {
    status = 'overloaded'
  } else if (realisticCapacityMinutes > 0 && studyMinutes / realisticCapacityMinutes > 0.8) {
    status = 'tight'
  } else if (recommendedStudyMinutes > 0 && studyMinutes < recommendedStudyMinutes) {
    status = 'underplanned'
  }

  return {
    wakingMinutes: WEEKLY_WAKING_MINUTES,
    fixedMinutes,
    studyMinutes,
    freeMinutes,
    realisticCapacityMinutes,
    recommendedStudyMinutes,
    studyGapMinutes,
    dailyFree,
    deltaMinutes,
    percent,
    status,
  }
}
