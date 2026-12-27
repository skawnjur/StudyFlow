import { useEffect, useMemo, useState } from 'react'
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
  currentWeek,
  formatTime,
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

// CHANGED: phones start in Day view, desktop starts in Week view (the toggle can switch either way)
const startView = () => (window.matchMedia('(max-width: 720px)').matches ? 'day' : 'week')

// CHANGED: Figma shows "Room NGE204" for classes; other block types show the location as typed
function roomText(block) {
  const room = block.roomLocation?.trim()
  if (!room) return ''
  return block.blockType === 'CLASS' && !/^room\b/i.test(room) ? `Room ${room}` : room
}

// MON-SUN weekly grid (7 AM - 9 PM) for ONE schedule. Click an empty slot to add a block, click a block to edit it.
// Mount it with key={scheduleId} so switching schedules starts with a clean state.
export default function WeeklyGrid({ scheduleId }) {
  const { blocks, loading, error, retry, addBlock, editBlock, removeBlock } = useBlocks(scheduleId)
  const { registerRescheduleHandler } = usePomodoro()
  const [dialog, setDialog] = useState(null) // { block } to edit, or { defaults } to add
  const [recoveryBlock, setRecoveryBlock] = useState(null) // block currently being rescheduled

  // Wire Phase 2 Post-Session Check-In "Reschedule" button directly to RecoveryDialog.
  useEffect(() => {
    registerRescheduleHandler((block) => setRecoveryBlock(block))
    return () => registerRescheduleHandler(null)
  }, [registerRescheduleHandler])
  const [week, setWeek] = useState(currentWeek)
  const [selectedDay, setSelectedDay] = useState(() => currentWeek().todayIndex)
  const [view, setView] = useState(startView) // 'day' | 'week' | 'list'
  const [typeFilter, setTypeFilter] = useState('ALL') // 'ALL' | 'CLASS' | 'STUDY' | 'PERSONAL'

  // Refresh "Today" dynamically when returning to the tab (e.g. after crossing midnight).
  useEffect(() => {
    function handleVisibilityChange() {
      if (document.visibilityState !== 'visible') return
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
    return () => document.removeEventListener('visibilitychange', handleVisibilityChange)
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
          <p className="muted">{view === 'day' ? countText : `${week.rangeLabel} · ${countText}`}</p>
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
          <button type="button" className="btn btn-primary" onClick={() => openNew(selected.key, 9 * 60)}>
            + Add Block
          </button>
        </div>
      </div>

      {!loading && !error && <CapacityMeter blocks={blocks} />}

      {error && (
        <div className="form-error grid-error" role="alert">
          <span>{error}</span>
          <button type="button" className="link-button" onClick={retry}>
            Retry
          </button>
        </div>
      )}

      {!loading && !error && blocks.length === 0 && (
        <p className="grid-hint">
          This schedule is empty. Click any time slot to add your first class, or use <strong>+ Add Block</strong>.
        </p>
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
                  {isToday && <span className="agenda-today-pill">Today</span>}
                </header>
                <div className="agenda-items">
                  {byDayAll[d.key].map((block) => {
                    const s = toMinutes(block.startTime)
                    const e = toMinutes(block.endTime)
                    const timeLabel = !Number.isNaN(s) && !Number.isNaN(e) ? `${formatTime(s)} - ${formatTime(e)}` : ''
                    const room = roomText(block)
                    const tInfo = typeInfo(block.blockType)
                    return (
                      <button
                        key={block.blockID}
                        type="button"
                        className="agenda-card"
                        style={{ '--c': safeColor(block.colorHex, block.blockType) }}
                        onClick={() => setDialog({ block })}
                      >
                        <div className="agenda-time">{timeLabel}</div>
                        <div className="agenda-main">
                          <span className="agenda-title">
                            {block.courseCode && block.title ? `${block.courseCode} — ${block.title}` : block.courseCode || block.title}
                          </span>
                          {room && <span className="agenda-room">{room}</span>}
                        </div>
                        <div className="agenda-badges">
                          <span className="agenda-type">{tInfo.label}</span>
                          {block.priorityLevel && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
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
        <div className={`week-card view-${view}`}>
          <div className="week-scroll">
            <div className="week-inner" style={{ '--hour-h': `${HOUR_PX}px`, '--hours': hours.length }}>
              <div className="week-head">
                <div className="head-cell" />
                {DAYS.map((d, i) => (
                  <div key={d.key} className={`head-cell${i === week.todayIndex ? ' is-today' : ''}`}>
                    {d.short}
                    <span className="date">{week.dates[i]}</span>
                  </div>
                ))}
              </div>

              {showQuickStrip && (
                <div className="quick-row">
                  <div className="quick-label">Note</div>
                  {DAYS.map((d, i) => (
                    <div
                      key={d.key}
                      className={`quick-cell${i === selectedDay ? ' is-selected' : ''}${i === week.todayIndex ? ' is-today' : ''}`}
                    >
                      {quickByDay[d.key].map((block) => {
                        const s = toMinutes(block.startTime)
                        const e = toMinutes(block.endTime)
                        const timeLabel =
                          !Number.isNaN(s) && !Number.isNaN(e)
                            ? e - s <= 15
                              ? formatTime(s)
                              : `${formatTime(s)} - ${formatTime(e)}`
                            : ''
                        const tip = [block.courseCode, block.title, block.roomLocation, timeLabel].filter(Boolean).join(' \u00b7 ')
                        return (
                          <button
                            key={block.blockID}
                            type="button"
                            className="quick-chip"
                            title={tip}
                            style={{ '--c': safeColor(block.colorHex, block.blockType) }}
                            onClick={() => setDialog({ block })}
                          >
                            <span className="block-top">
                              <span className="block-code">{block.courseCode || block.title}</span>
                              {block.priorityLevel && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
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
                    {layoutDay(gridByDay[d.key], startHour, endHour).map(({ block, start, end, lane, lanes }) => {
                      const rawHeight = ((end - start) / 60) * HOUR_PX
                      const height = Math.max(rawHeight, MIN_BLOCK_PX)
                      const room = roomText(block)
                      // short blocks drop lines so nothing gets cut off (<36px: name only, <58px: name + time)
                      const size = height < 36 ? ' block-s' : height < 58 ? ' block-m' : ''
                      const tip = [block.courseCode, block.title, block.roomLocation].filter(Boolean).join(' \u00b7 ')
                      return (
                        <button
                          key={block.blockID}
                          type="button"
                          className={`block${size}`}
                          title={tip}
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
                            <span className="block-code">{block.courseCode || block.title}</span>
                            {block.priorityLevel && <span className={`pri pri-${block.priorityLevel}`}>{block.priorityLevel}</span>}
                          </span>
                          {room && <span className="block-sub block-room">{room}</span>}
                          <span className="block-sub block-time">
                            {formatTime(start)} - {formatTime(end)}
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
