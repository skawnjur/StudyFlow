import { useMemo } from 'react'
import { REALISTIC_STUDY_RATIO, computeWeeklyCapacity, formatHours } from '../lib/blockUtils'

const STATUS_META = {
  underplanned: {
    label: 'Needs Study',
    hint: 'Below your recommended study target — add study blocks on your open days.',
  },
  healthy: {
    label: 'Healthy',
    hint: 'Balanced pace with room to rest.',
  },
  tight: {
    label: 'Tight',
    hint: 'Near your realistic limit — protect your breaks.',
  },
  overloaded: {
    label: 'Overloaded',
    hint: 'Over realistic capacity — consider trimming or moving study blocks.',
  },
}

// Displays live weekly study workload vs. recommended target and realistic free waking capacity.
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
  const capPct = Math.round(REALISTIC_STUDY_RATIO * 100)
  const hasTarget = recommendedStudyMinutes > 0
  const targetPct =
    hasTarget && realisticCapacityMinutes > 0
      ? Math.min(100, Math.round((recommendedStudyMinutes / realisticCapacityMinutes) * 100))
      : null
  const maxDayFree = dailyFree.reduce((max, d) => Math.max(max, d.freeMinutes), 0)

  let summaryText
  if (deltaMinutes < 0) {
    summaryText = `${percent}% · ${formatHours(Math.abs(deltaMinutes))} over limit`
  } else if (studyGapMinutes > 0) {
    summaryText = `Need ${formatHours(studyGapMinutes)} more · ${formatHours(deltaMinutes)} cap left`
  } else if (hasTarget) {
    summaryText = `Target met · ${formatHours(deltaMinutes)} cap left`
  } else {
    summaryText = `${percent}% · ${formatHours(deltaMinutes)} left`
  }

  return (
    <section className="capacity-card" aria-label="Weekly study capacity">
      <div className="capacity-head">
        <div className="capacity-title">
          <span>Weekly Capacity</span>
          <span className={`capacity-badge is-${status}`}>{meta.label}</span>
        </div>
        <div className="capacity-metrics">
          Planned Study: <strong>{formatHours(studyMinutes)}</strong>
          {hasTarget && (
            <>
              {' '}
              / Target: <strong>{formatHours(recommendedStudyMinutes)}</strong>
            </>
          )}{' '}
          / Realistic Cap: <strong>{formatHours(realisticCapacityMinutes)}</strong>{' '}
          <span className="capacity-pct">({summaryText})</span>
        </div>
      </div>

      <div
        className="capacity-track"
        role="progressbar"
        aria-label="Weekly study load percentage"
        aria-valuenow={barWidth}
        aria-valuemin={0}
        aria-valuemax={100}
      >
        <div className={`capacity-fill is-${status}`} style={{ width: `${barWidth}%` }} />
        {targetPct !== null && (
          <div
            className="capacity-target"
            style={{ left: `${targetPct}%` }}
            title={`Recommended study target: ${formatHours(recommendedStudyMinutes)}`}
          />
        )}
      </div>

      {dailyFree.length > 0 && (
        <div className="capacity-days" aria-label="Open waking hours by day">
          <span className="capacity-days-label">Open by day:</span>
          <div className="capacity-day-list">
            {dailyFree.map((d) => {
              const isBest = maxDayFree > 0 && d.freeMinutes === maxDayFree
              const isBusy = !isBest && d.freeMinutes <= 120
              return (
                <span
                  key={d.key}
                  className={`capacity-day-pill${isBest ? ' is-best' : ''}${isBusy ? ' is-busy' : ''}`}
                  title={`${d.label}: ${formatHours(d.freeMinutes)} open`}
                >
                  {d.label} <b>{formatHours(d.freeMinutes)}</b>
                </span>
              )
            })}
          </div>
        </div>
      )}

      <div className="capacity-foot">
        <span>
          Fixed (Class &amp; Personal): {formatHours(fixedMinutes)} &middot; Free: {formatHours(freeMinutes)} &middot;{' '}
          {capPct}% study cap
        </span>
        <span className="capacity-hint">{meta.hint}</span>
      </div>
    </section>
  )
}
