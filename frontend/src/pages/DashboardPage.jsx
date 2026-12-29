import { useState } from 'react'
import { useSchedules } from '../context/ScheduleContext'
import WeeklyGrid from '../components/WeeklyGrid'
import NewScheduleDialog from '../components/NewScheduleDialog'

// Read the selected schedule with: const { activeSchedule } = useSchedules()  ->  activeSchedule.scheduleID
export default function DashboardPage({ onOpenImport }) {
  const { activeSchedule, schedules, loading } = useSchedules()
  const [showNew, setShowNew] = useState(false)

  // key = scheduleID, so each schedule gets its own fresh grid state when you switch
  if (activeSchedule) {
    return (
      <WeeklyGrid
        key={activeSchedule.scheduleID}
        scheduleId={activeSchedule.scheduleID}
        onOpenImport={onOpenImport}
      />
    )
  }

  return (
    <main className="workspace">
      <h1>This Week</h1>
      {!loading && schedules.length === 0 && (
        <section className="grid-empty-card onboard-card" aria-labelledby="onboard-title">
          <div className="grid-empty-icon" aria-hidden="true">
            <svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
              <rect x="3" y="4" width="18" height="17" rx="3" />
              <path d="M3 10h18" />
              <path d="M8 2v4M16 2v4" />
            </svg>
          </div>
          <h2 id="onboard-title" className="grid-empty-title">
            Set up your semester
          </h2>
          <p className="muted">
            Create a schedule to organize your weekly classes, study blocks, checklists, and reminder alerts in one place.
          </p>
          <div className="grid-empty-actions">
            <button type="button" className="btn btn-primary" onClick={() => setShowNew(true)}>
              + Create Your First Schedule
            </button>
          </div>
          <ol className="onboard-steps" aria-label="How it works">
            <li>Name your schedule</li>
            <li aria-hidden="true" className="onboard-arrow">&rarr;</li>
            <li>Import classes (AI) or add blocks</li>
            <li aria-hidden="true" className="onboard-arrow">&rarr;</li>
            <li>Track study time &amp; alerts</li>
          </ol>
        </section>
      )}
      {!loading && schedules.length > 0 && <p className="muted">Pick a schedule from the dropdown above.</p>}
      {showNew && <NewScheduleDialog onClose={() => setShowNew(false)} />}
    </main>
  )
}
