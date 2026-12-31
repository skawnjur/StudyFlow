import { useMemo } from 'react'
import { computeWeeklyCapacity, formatDuration, formatHours, getMostFreeDays } from '../lib/blockUtils'

const STATUS_META = {
  underplanned: {
    label: 'Needs Study',
    hint: 'Add study blocks on your open days.',
  },
  healthy: {
    label: 'Healthy',
    hint: 'Balanced pace with room to rest.',
  },
  tight: {
    label: 'Tight',
    hint: 'Near your weekly limit. Protect your breaks.',
  },
  overloaded: {
    label: 'Overloaded',
    hint: 'Over your safe limit. Trim or move a study block.',
  },
}

// Displays live weekly study hours vs. recommended goal and safe weekly max.
// Expects the FULL week's blocks array (not a category-filtered subset).
export default function CapacityMeter({ blocks }) {
  const capacity = useMemo(() => computeWeeklyCapacity(blocks), [blocks])
  const {
    fixedMinutes,
    studyMinutes,
    freeMinutes,
    realisticCapacityMinutes,
    recommendedStudyMinutes = 0,
    studyGapMinutes = 0,
    dailyFree = [],
    deltaMinutes,
    percent,
    status,
  } = capacity
  const meta = STATUS_META[status] ?? STATUS_META.healthy
  const barWidth = Math.min(100, percent)
  const hasTarget = recommendedStudyMinutes > 0
  const targetPct =
    hasTarget && realisticCapacityMinutes > 0
      ? Math.min(100, Math.round((recommendedStudyMinutes / realisticCapacityMinutes) * 100))
      : null
  const mostFreeDays = getMostFreeDays(dailyFree)

  let statusText
  if (status === 'overloaded') {
    statusText = `${formatHours(Math.abs(deltaMinutes))} over`
  } else if (status === 'tight') {
    statusText = `${formatHours(deltaMinutes)} left`
  } else if (hasTarget && studyGapMinutes > 0) {
    statusText = `${formatHours(recommendedStudyMinutes)} goal`
  } else if (hasTarget) {
    statusText = 'Goal met'
  } else {
    statusText = `${formatHours(deltaMinutes)} left`
  }

  const footerHint =
    status === 'underplanned' && hasTarget && studyGapMinutes > 0
      ? `${formatHours(studyGapMinutes)} to goal`
      : meta.hint

  return (
    <section className="capacity-card" aria-label="Weekly study capacity">
      <div className="capacity-head">
        <div className="capacity-title">
          <span>Weekly Capacity</span>
          <span className={`capacity-badge is-${status}`}>{meta.label}</span>
        </div>
        <div className="capacity-metrics">
          <strong>{formatHours(studyMinutes)} planned</strong> &middot;{' '}
          <span className="capacity-pct">{statusText}</span>
        </div>
      </div>

      <div
        className="capacity-track"
        role="progressbar"
        aria-label="Weekly study load percentage"
        aria-valuenow={barWidth}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuetext={
          status === 'overloaded'
            ? `${percent}% of safe weekly max — ${formatHours(Math.abs(deltaMinutes))} over`
            : `${percent}% of safe weekly max`
        }
      >
        <div className={`capacity-fill is-${status}`} style={{ width: `${barWidth}%` }} />
        {targetPct !== null && (
          <div
            className="capacity-target"
            style={{ left: `${targetPct}%` }}
            title={`Recommended study goal: ${formatHours(recommendedStudyMinutes)}`}
          />
        )}
      </div>

      <div className="capacity-foot">
        <div className="capacity-stats">
          <span>Busy: {formatHours(fixedMinutes)}</span>
          <span aria-hidden="true">&middot;</span>
          <span>Free: {formatHours(freeMinutes)}</span>
          <span aria-hidden="true">&middot;</span>
          <span>Max study: {formatHours(realisticCapacityMinutes)}</span>
          {mostFreeDays.length > 0 && (
            <>
              <span aria-hidden="true">&middot;</span>
              <span className="capacity-most-free" aria-label="Most free days">
                Most free:{' '}
                {mostFreeDays.map((day) => {
                  const busyText =
                    day.busyMinutes > 0 ? `${formatDuration(day.busyMinutes)} scheduled` : 'nothing scheduled'
                  const tooltip = `${day.long ?? day.label}: ${formatDuration(day.freeMinutes)} free (${busyText})`
                  return (
                    <span key={day.key} className="capacity-day-pill is-best" title={tooltip}>
                      <b>{day.label}</b>
                    </span>
                  )
                })}
              </span>
            </>
          )}
        </div>
        <span className="capacity-hint">{footerHint}</span>
      </div>
    </section>
  )
}
