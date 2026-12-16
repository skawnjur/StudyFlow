import { useEffect, useMemo, useState } from 'react'
import '../grid.css'
import { useBlocks } from '../hooks/useBlocks'
import {
  DAYS,
  END_HOUR,
  HOUR_PX,
  START_HOUR,
  currentWeek,
  formatTime,
  gridBounds,
  hourLabel,
  layoutDay,
  minutesToInput,
  safeColor,
} from '../lib/blockUtils'
import BlockDialog from './BlockDialog'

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
  const [dialog, setDialog] = useState(null) // { block } to edit, or { defaults } to add
  const [week, setWeek] = useState(currentWeek)
  const [selectedDay, setSelectedDay] = useState(() => currentWeek().todayIndex)
  const [view, setView] = useState(startView) // CHANGED: 'day' = one day, 'week' = all 7 days

  // Refresh "Today" dynamically when returning to the tab (e.g. after crossing midnight).
  useEffect(() => {
    function handleVisibilityChange() {
      if (document.visibilityState !== 'visible') return
      const next = currentWeek()
      setWeek((prev) => {
        if (prev.todayIndex === next.todayIndex && prev.dates[0] === next.dates[0]) {
          return prev
        }
        setSelectedDay((sel) => (sel === prev.todayIndex ? next.todayIndex : sel))
        return next
      })
    }
    document.addEventListener('visibilitychange', handleVisibilityChange)
    return () => document.removeEventListener('visibilitychange', handleVisibilityChange)
  }, [])

  const byDay = useMemo(() => {
    const map = Object.fromEntries(DAYS.map((d) => [d.key, []]))
    blocks.forEach((b) => map[b.dayOfWeek]?.push(b))
    return map
  }, [blocks])

  const selected = DAYS[selectedDay]
  // CHANGED: heading + count follow the view (Figma: "Tuesday / 2 blocks scheduled")
  const shownCount = view === 'day' ? byDay[selected.key].length : blocks.length

  const { startHour, endHour } = useMemo(() => gridBounds(blocks), [blocks])
  const hours = useMemo(
    () => Array.from({ length: endHour - startHour }, (_, i) => startHour + i),
    [startHour, endHour],
  )

  function openNew(dayKey, startMin) {
    const outsideClassHours = startMin < START_HOUR * 60 || startMin >= END_HOUR * 60
    const maxStart = outsideClassHours ? 23 * 60 + 30 : END_HOUR * 60 - 30
    const maxEnd = outsideClassHours ? 23 * 60 + 59 : END_HOUR * 60
    const start = Math.min(startMin, maxStart)
    const end = Math.min(start + 60, maxEnd)
    setDialog({
      defaults: {
        day: dayKey,
        start: minutesToInput(start),
        end: minutesToInput(end),
        type: outsideClassHours ? 'STUDY' : 'CLASS',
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
          <h1>{view === 'day' ? selected.long : 'This Week'}</h1> {/* CHANGED */}
          <p className="muted">
            {shownCount} {shownCount === 1 ? 'block' : 'blocks'} scheduled {/* CHANGED */}
          </p>
        </div>
        <div className="grid-actions">
          {/* CHANGED: Day / Week switch */}
          <div className="view-toggle" role="group" aria-label="Calendar view">
            <button type="button" className={view === 'day' ? 'active' : ''} aria-pressed={view === 'day'} onClick={() => setView('day')}>
              Day
            </button>
            <button type="button" className={view === 'week' ? 'active' : ''} aria-pressed={view === 'week'} onClick={() => setView('week')}>
              Week
            </button>
          </div>
          <button type="button" className="btn btn-primary" onClick={() => openNew(selected.key, 9 * 60)}>
            + Add Block
          </button>
        </div>
      </div>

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

      {/* CHANGED: the day strip only shows in Day view */}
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

      <div className={`week-card view-${view}`}> {/* CHANGED: view-day / view-week drives the layout in grid.css */}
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
                  {layoutDay(byDay[d.key], startHour, endHour).map(({ block, start, end, lane, lanes }) => {
                    const height = ((end - start) / 60) * HOUR_PX
                    const room = roomText(block)
                    // CHANGED: short blocks drop lines so nothing gets cut off (<30px: name only, <58px: name + time)
                    const size = height < 30 ? ' block-s' : height < 58 ? ' block-m' : ''
                    const tip = [block.courseCode, block.title, block.roomLocation].filter(Boolean).join(' \u00b7 ') // CHANGED: hover shows the full details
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
                        {/* CHANGED: Figma order = name, "Room X", time (plain hyphen) */}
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

      {dialog && (
        <BlockDialog
          block={dialog.block ?? null}
          defaults={dialog.defaults}
          onClose={closeDialog}
          onSave={(payload) => (dialog.block ? editBlock(dialog.block.blockID, payload) : addBlock(payload))}
          onDelete={() => removeBlock(dialog.block.blockID)}
        />
      )}
    </main>
  )
}
