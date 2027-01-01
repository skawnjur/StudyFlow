import { useEffect, useMemo, useRef, useState } from 'react'
import '../grid.css'
import { useBlocks } from '../hooks/useBlocks'
import { usePomodoro } from '../context/PomodoroContext'
import {
  DAYS,
  END_HOUR,
  HOUR_PX,
  MIN_BLOCK_PX,
  START_HOUR,
  TYPES,
  blockDuration,
  currentWeek,
  formatTime,
  formatTimeRange,
  gridBounds,
  hourLabel,
  layoutDay,
  minutesToInput,
  normalizeBlockType,
  safeColor,
  splitQuickBlocks,
  toMinutes,
  typeInfo,
} from '../lib/blockUtils'
import BlockDialog from './BlockDialog'
import CapacityMeter from './CapacityMeter'
import RecoveryDialog from './RecoveryDialog'

const FILTER_OPTIONS = [{ key: 'ALL', label: 'All' }, ...TYPES]
const VIEW_STORAGE_KEY = 'studyflow.gridView'

const hasPriorityBadge = (priorityLevel) => Boolean(priorityLevel && priorityLevel !== 'NONE')
const isUnverified = (block) => block.verified === false || block.isVerified === false

// Phones start in Day view, desktop starts in Week view (remembering the user's last explicit choice).
const startView = () => {
  try {
    const saved = window.localStorage.getItem(VIEW_STORAGE_KEY)
    if (saved === 'day' || saved === 'week' || saved === 'list') return saved
  } catch {
    // Ignore storage errors (e.g. private browsing)
  }
  return window.matchMedia('(max-width: 720px)').matches ? 'day' : 'week'
}

// CHANGED: Figma shows "Room NGE204" for classes; other block types show the location as typed
function roomText(block) {
  const room = block.roomLocation?.trim()
  if (!room) return ''
  return normalizeBlockType(block.blockType) === 'CLASS' && !/^room\b/i.test(room) ? `Room ${room}` : room
}

function getNowMinutes() {
  const d = new Date()
  return d.getHours() * 60 + d.getMinutes()
}

// MON-SUN weekly grid (7 AM - 10 PM) for ONE schedule. Click an empty slot to add a block, click a block to edit it.
// Mount it with key={scheduleId} so switching schedules starts with a clean state.
export default function WeeklyGrid({ scheduleId, onOpenImport }) {
  const { blocks, loading, error, retry, addBlock, editBlock, removeBlock } = useBlocks(scheduleId)
  const { registerRescheduleHandler } = usePomodoro()
  const [dialog, setDialog] = useState(null) // { block } to edit, or { defaults } to add
  const [recoveryBlock, setRecoveryBlock] = useState(null) // block currently being rescheduled

  const blocksRef = useRef(blocks)
  useEffect(() => {
    blocksRef.current = blocks
  }, [blocks])

  // Wire Post-Session Check-In "Reschedule" button directly to RecoveryDialog, resolving the full
  // block from the active schedule so cross-schedule and push-launched sessions stay accurate.
  useEffect(() => {
    registerRescheduleHandler((block) => {
      const matched = blocksRef.current.find((b) => b.blockID === block?.blockID)
      if (!matched) return false
      setRecoveryBlock(matched)
      return true
    })
    return () => registerRescheduleHandler(null)
  }, [registerRescheduleHandler])
  const [week, setWeek] = useState(currentWeek)
  const [selectedDay, setSelectedDay] = useState(() => currentWeek().todayIndex)
  const [view, setView] = useState(startView) // 'day' | 'week' | 'list'
  const [typeFilter, setTypeFilter] = useState('ALL') // 'ALL' | 'CLASS' | 'STUDY' | 'PERSONAL'
  const [nowMinutes, setNowMinutes] = useState(getNowMinutes)

  // Remember chosen view across refreshes.
  useEffect(() => {
    try {
      window.localStorage.setItem(VIEW_STORAGE_KEY, view)
    } catch {
      // Ignore storage errors
    }
  }, [view])

  // Keyboard shortcuts: N = add block, D/W/L = switch view, T = jump to Today.
  useEffect(() => {
    function handleKeyDown(e) {
      if (e.metaKey || e.ctrlKey || e.altKey) return
      const target = e.target
      const tag = target?.tagName
      if (tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || target?.isContentEditable) return
      if (dialog || recoveryBlock || document.querySelector('[role="dialog"][aria-modal="true"]')) return

      const key = e.key.toLowerCase()
      if (key === 'n') {
        e.preventDefault()
        openNew(DAYS[selectedDay].key, 9 * 60)
      } else if (key === 'd') {
        setView('day')
      } else if (key === 'w') {
        setView('week')
      } else if (key === 'l') {
        setView('list')
      } else if (key === 't') {
        setSelectedDay(week.todayIndex)
        setView('day')
      }
    }
    window.addEventListener('keydown', handleKeyDown)
    return () => window.removeEventListener('keydown', handleKeyDown)
  })

  // Refresh "Today" and the live current-time line every minute and on tab return.
  useEffect(() => {
    const tick = () => setNowMinutes(getNowMinutes())
    const timer = window.setInterval(tick, 60_000)
    function handleVisibilityChange() {
      if (document.visibilityState !== 'visible') return
      tick()
      const next = currentWeek()
      setWeek((prev) => {
        if (prev.todayIndex === next.todayIndex && prev.rangeLabel === next.rangeLabel) {
          return prev
        }
        setSelectedDay((sel) => (sel === prev.todayIndex ? next.todayIndex : sel))
        return next
      })
    }
    document.addEventListener('visibilitychange', handleVisibilityChange)
    return () => {
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', handleVisibilityChange)
    }
  }, [])

  const visibleBlocks = useMemo(
    () => (typeFilter === 'ALL' ? blocks : blocks.filter((b) => normalizeBlockType(b.blockType) === typeFilter)),
    [blocks, typeFilter],
  )

  const { quickBlocks, gridBlocks } = useMemo(() => splitQuickBlocks(visibleBlocks), [visibleBlocks])

  const byDayAll = useMemo(() => {
    const map = Object.fromEntries(DAYS.map((d) => [d.key, []]))
    visibleBlocks.forEach((b) => map[b.dayOfWeek]?.push(b))
    Object.values(map).forEach((list) =>
      list.sort((a, b) => toMinutes(a.startTime) - toMinutes(b.startTime) || toMinutes(a.endTime) - toMinutes(b.endTime)),
    )
    return map
  }, [visibleBlocks])

  const quickByDay = useMemo(() => {
    const map = Object.fromEntries(DAYS.map((d) => [d.key, []]))
    quickBlocks.forEach((b) => map[b.dayOfWeek]?.push(b))
    return map
  }, [quickBlocks])

  const gridByDay = useMemo(() => {
    const map = Object.fromEntries(DAYS.map((d) => [d.key, []]))
    gridBlocks.forEach((b) => map[b.dayOfWeek]?.push(b))
    return map
  }, [gridBlocks])

  const selected = DAYS[selectedDay]
  const shownCount = view === 'day' ? byDayAll[selected.key].length : visibleBlocks.length
  const filterLabel = typeFilter === 'ALL' ? '' : typeInfo(typeFilter).label.toLowerCase()
  const countText =
    typeFilter === 'ALL'
      ? `${shownCount} ${shownCount === 1 ? 'block' : 'blocks'} scheduled`
      : `${shownCount} ${filterLabel} ${shownCount === 1 ? 'block' : 'blocks'}`

  const showQuickStrip = view === 'day' ? quickByDay[selected.key].length > 0 : quickBlocks.length > 0

  const { startHour, endHour } = useMemo(() => gridBounds(gridBlocks), [gridBlocks])
  const hours = useMemo(
    () => Array.from({ length: endHour - startHour }, (_, i) => startHour + i),
    [startHour, endHour],
  )

  function openNew(dayKey, startMin) {
    const outsideClassHours = startMin < START_HOUR * 60 || startMin >= END_HOUR * 60
    const defaultType = typeFilter !== 'ALL' ? typeFilter : outsideClassHours ? 'STUDY' : 'CLASS'
    const boundedToClassHours = defaultType === 'CLASS' && !outsideClassHours
    const maxStart = boundedToClassHours ? END_HOUR * 60 - 30 : 23 * 60 + 30
    const maxEnd = boundedToClassHours ? END_HOUR * 60 : 23 * 60 + 59
    const start = Math.min(startMin, maxStart)
    const end = Math.min(start + 60, maxEnd)
    setDialog({
      defaults: {
        day: dayKey,
        start: minutesToInput(start),
        end: minutesToInput(end),
        type: defaultType,
      },
    })
  }

  // Click on an empty part of a day column -> start time = the clicked spot, snapped down to 30 minutes
  function handleColumnClick(e, dayKey) {
    const y = e.clientY - e.currentTarget.getBoundingClientRect().top
    const half = Math.floor((y / HOUR_PX) * 2)
    openNew(dayKey, startHour * 60 + half * 30)
  }

  const closeDialog = () => setDialog(null)

  return (
    <main className="workspace">
      <div className="grid-toolbar">
        <div className="grid-heading">
          <h1>{view === 'day' ? `${selected.long}, ${week.dayLabels[selectedDay]}` : 'This Week'}</h1>
          {view === 'day' ? (
            <p className="muted grid-meta">{countText}</p>
          ) : (
            <p className="muted grid-meta">
              <span className="grid-meta-range">{week.rangeLabel}</span>
              <span className="grid-meta-sep" aria-hidden="true"> &middot; </span>
              <span className="grid-meta-count">{countText}</span>
            </p>
          )}
        </div>
        <div className="grid-actions">
          <div className="filter-pills" role="group" aria-label="Filter by block type">
            {FILTER_OPTIONS.map((opt) => (
              <button
                key={opt.key}
                type="button"
                className={typeFilter === opt.key ? 'active' : ''}
                aria-pressed={typeFilter === opt.key}
                onClick={() => setTypeFilter(opt.key)}
              >
                {opt.label}
              </button>
            ))}
          </div>
          <div className="view-toggle" role="group" aria-label="Calendar view">
            <button type="button" className={view === 'day' ? 'active' : ''} aria-pressed={view === 'day'} onClick={() => setView('day')}>
              Day
            </button>
            <button type="button" className={view === 'week' ? 'active' : ''} aria-pressed={view === 'week'} onClick={() => setView('week')}>
              Week
            </button>
            <button type="button" className={view === 'list' ? 'active' : ''} aria-pressed={view === 'list'} onClick={() => setView('list')}>
              List
            </button>
          </div>
          <button type="button" className="btn btn-primary grid-add-btn" onClick={() => openNew(selected.key, 9 * 60)}>
            + Add Block
          </button>
        </div>
      </div>

      {loading && (
        <div className="grid-loading" role="status" aria-live="polite">
          Loading schedule…
        </div>
      )}

      {!loading && !error && blocks.length > 0 && <CapacityMeter blocks={blocks} />}

      {error && (
        <div className="form-error grid-error" role="alert">
          <span>{error}</span>
          <button type="button" className="link-button" onClick={retry}>
            Retry
          </button>
        </div>
      )}

      {!loading && !error && blocks.length === 0 && (
        <section className="grid-empty-card" aria-labelledby="empty-week-title">
          <div className="grid-empty-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
              <path d="M12 3l2.2 6.3L21 12l-6.8 2.7L12 21l-2.2-6.3L3 12l6.8-2.7z" />
            </svg>
          </div>
          <h2 id="empty-week-title" className="grid-empty-title">
            Your week is wide open
          </h2>
          <p className="muted">
            Import your class enrollment slip (image, PDF, or text) to fill your timetable in seconds, or add blocks one by one.
          </p>
          <div className="grid-empty-actions">
            {onOpenImport && (
              <button type="button" className="btn btn-primary" onClick={onOpenImport}>
                Import Schedule (AI)
              </button>
            )}
            <button
              type="button"
              className={`btn ${onOpenImport ? 'btn-outline' : 'btn-primary'}`}
              onClick={() => openNew(selected.key, 9 * 60)}
            >
              + Add First Block
            </button>
          </div>
          <p className="grid-empty-tip">Tip: Click any open time slot below to add a block directly.</p>
        </section>
      )}

      {!loading && !error && blocks.length > 0 && visibleBlocks.length === 0 && (
        <div className="grid-hint grid-hint-row">
          <span>
            No <strong>{filterLabel}</strong> blocks scheduled yet. Click <strong>+ Add Block</strong> to add one.
          </span>
          <button type="button" className="link-button" onClick={() => setTypeFilter('ALL')}>
            Show All
          </button>
        </div>
      )}

      {/* the day strip only shows in Day view */}
      {view === 'day' && (
        <div className="day-tabs" role="tablist" aria-label="Day of the week">
          {DAYS.map((d, i) => (
            <button
              key={d.key}
              type="button"
              role="tab"
              aria-selected={i === selectedDay}
              className={`day-tab${i === selectedDay ? ' active' : ''}`}
              onClick={() => setSelectedDay(i)}
            >
              {d.short}
              <b>{week.dates[i]}</b>
            </button>
          ))}
        </div>
      )}

      {view === 'list' ? (
        <div className="agenda-list">
          {DAYS.filter((d) => byDayAll[d.key].length > 0).map((d) => {
            const idx = DAYS.findIndex((x) => x.key === d.key)
            const isToday = idx === week.todayIndex
            return (
              <section key={d.key} className="agenda-day">
                <header className={`agenda-day-head${isToday ? ' is-today' : ''}`}>
                  <h2>
                    {d.long} <span>{week.dayLabels[idx]}</span>
                  </h2>
                  <div className="agenda-head-actions">
                    {isToday && <span className="agenda-today-pill">Today</span>}
                    <button
                      type="button"
                      className="agenda-add"
                      aria-label={`Add block on ${d.long}`}
                      title={`Add block on ${d.long}`}
                      onClick={() => openNew(d.key, 9 * 60)}
                    >
                      +
                    </button>
                  </div>
                </header>
                <div className="agenda-items">
                  {byDayAll[d.key].map((block) => {
                    const s = toMinutes(block.startTime)
                    const e = toMinutes(block.endTime)
                    const timeLabel = formatTimeRange(s, e)
                    const room = roomText(block)
                    const tInfo = typeInfo(block.blockType)
                    const displayTitle = block.courseCode && block.title ? `${block.courseCode} — ${block.title}` : block.courseCode || block.title
                    const tip = [displayTitle, room, timeLabel].filter(Boolean).join(' · ')
                    return (
                      <button
                        key={block.blockID}
                        type="button"
                        className="agenda-card"
                        title={tip}
                        style={{ '--c': safeColor(block.colorHex, block.blockType) }}
                        onClick={() => setDialog({ block })}
                      >
                        <div className="agenda-time">{timeLabel}</div>
                        <div className="agenda-main">
                          <span className="agenda-title">
                            {isUnverified(block) && (
                              <span className="unverified-dot" title="Imported — verify details" aria-label="Unverified import" />
                            )}
                            {displayTitle}
                          </span>
                          {room && <span className="agenda-room">{room}</span>}
                        </div>
                        <div className="agenda-badges">
                          <span className="agenda-type">{tInfo.label}</span>
                          {hasPriorityBadge(block.priorityLevel) && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
                        </div>
                      </button>
                    )
                  })}
                </div>
              </section>
            )
          })}
        </div>
      ) : (
        <>
          {view === 'week' && (
            <p className="week-swipe-hint" aria-hidden="true">
              Swipe days &rarr;
            </p>
          )}
          <div className={`week-card view-${view}`}>
          <div className="week-scroll">
            <div className="week-inner" style={{ '--hour-h': `${HOUR_PX}px`, '--hours': hours.length }}>
              <div className="week-head">
                <div className="head-cell" />
                {DAYS.map((d, i) => (
                  <div key={d.key} className={`head-cell${i === week.todayIndex ? ' is-today' : ''}`}>
                    <span>{d.short}</span>
                    <span className="date">{week.dates[i]}</span>
                    <button
                      type="button"
                      className="head-add"
                      aria-label={`Add block on ${d.long}`}
                      title={`Add block on ${d.long}`}
                      onClick={() => openNew(d.key, 9 * 60)}
                    >
                      +
                    </button>
                  </div>
                ))}
              </div>

              {showQuickStrip && (
                <div className="quick-row">
                  <div className="quick-label" title="Short non-class blocks (<= 30 min) or outside 7 AM–10 PM">
                    Quick
                  </div>
                  {DAYS.map((d, i) => (
                    <div
                      key={d.key}
                      className={`quick-cell${i === selectedDay ? ' is-selected' : ''}${i === week.todayIndex ? ' is-today' : ''}`}
                    >
                      {quickByDay[d.key].map((block) => {
                        const s = toMinutes(block.startTime)
                        const e = toMinutes(block.endTime)
                        const duration = blockDuration(s, e)
                        const timeLabel =
                          duration > 0
                            ? duration <= 15
                              ? formatTime(s)
                              : formatTimeRange(s, e)
                            : ''
                        const tip = [block.courseCode, block.title, block.roomLocation, timeLabel].filter(Boolean).join(' \u00b7 ')
                        return (
                          <button
                            key={block.blockID}
                            type="button"
                            className="quick-chip"
                            title={tip}
                            aria-label={tip}
                            style={{ '--c': safeColor(block.colorHex, block.blockType) }}
                            onClick={() => setDialog({ block })}
                          >
                            <span className="block-top">
                              <span className="block-code">
                                {isUnverified(block) && (
                                  <span className="unverified-dot" title="Imported — verify details" aria-label="Unverified import" />
                                )}
                                {block.courseCode || block.title}
                              </span>
                              {hasPriorityBadge(block.priorityLevel) && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
                            </span>
                            {timeLabel && <span className="block-sub">{timeLabel}</span>}
                          </button>
                        )
                      })}
                    </div>
                  ))}
                </div>
              )}

              <div className="week-body">
                <div className="time-col">
                  {hours.map((h) => (
                    <div key={h} className="time-label">
                      {hourLabel(h)}
                    </div>
                  ))}
                </div>

                {DAYS.map((d, i) => (
                  <div
                    key={d.key}
                    className={`day-col${i === selectedDay ? ' is-selected' : ''}${i === week.todayIndex ? ' is-today' : ''}`}
                    onClick={(e) => handleColumnClick(e, d.key)}
                  >
                    {i === week.todayIndex && nowMinutes >= startHour * 60 && nowMinutes <= endHour * 60 && (
                      <div
                        className="now-line"
                        aria-hidden="true"
                        style={{ top: ((nowMinutes - startHour * 60) / 60) * HOUR_PX }}
                      >
                        <span className="now-dot" />
                      </div>
                    )}
                    {layoutDay(gridByDay[d.key], startHour, endHour).map(({ block, start, end, lane, lanes }) => {
                      const rawHeight = ((end - start) / 60) * HOUR_PX
                      const height = Math.max(rawHeight, MIN_BLOCK_PX)
                      const room = roomText(block)
                      // short blocks drop lines so nothing gets cut off (<36px: name only, <68px: name + title + time)
                      const size = height < 36 ? ' block-s' : height < 68 ? ' block-m' : ''
                      const tip = [block.courseCode, block.title, block.roomLocation].filter(Boolean).join(' \u00b7 ')
                      return (
                        <button
                          key={block.blockID}
                          type="button"
                          className={`block${size}`}
                          title={tip}
                          aria-label={[tip, formatTimeRange(start, end)].filter(Boolean).join(' \u00b7 ')}
                          style={{
                            '--c': safeColor(block.colorHex, block.blockType),
                            top: ((start - startHour * 60) / 60) * HOUR_PX,
                            height: height - 1,
                            left: `calc(${(lane / lanes) * 100}% + 2px)`,
                            width: `calc(${100 / lanes}% - 4px)`,
                          }}
                          onClick={(e) => {
                            e.stopPropagation() // don't also open "add block"
                            setDialog({ block })
                          }}
                        >
                          <span className="block-top">
                            <span className="block-code">
                              {isUnverified(block) && (
                                <span className="unverified-dot" title="Imported — verify details" aria-label="Unverified import" />
                              )}
                              {block.courseCode || block.title}
                            </span>
                            {hasPriorityBadge(block.priorityLevel) && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
                          </span>
                          {block.courseCode && block.title && (view === 'day' || height >= 48) && (
                            <span className="block-sub block-title">{block.title}</span>
                          )}
                          {room && <span className="block-sub block-room">{room}</span>}
                          <span className="block-sub block-time">
                            {formatTime(start)} – {formatTime(end)}
                          </span>
                        </button>
                      )
                    })}
                  </div>
                ))}
              </div>
            </div>
          </div>
        </div>
        </>
      )}

      {dialog && (
        <BlockDialog
          block={dialog.block ?? null}
          defaults={dialog.defaults}
          onClose={closeDialog}
          onSave={(payload) => (dialog.block ? editBlock(dialog.block.blockID, payload) : addBlock(payload))}
          onDelete={() => removeBlock(dialog.block.blockID)}
          onReschedule={(block) => setRecoveryBlock(block)}
        />
      )}

      {recoveryBlock && (
        <RecoveryDialog
          block={recoveryBlock}
          blocks={blocks}
          onClose={() => setRecoveryBlock(null)}
          onMove={(patch) => editBlock(recoveryBlock.blockID, patch)}
        />
      )}
    </main>
  )
}
