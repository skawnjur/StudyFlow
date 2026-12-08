import { useSchedules } from '../context/ScheduleContext'
import WeeklyGrid from '../components/WeeklyGrid'

// Read the selected schedule with: const { activeSchedule } = useSchedules()  ->  activeSchedule.scheduleID
// Aljun's Import button goes in <TopNavbar> in App.jsx (children slot).
export default function DashboardPage() {
  const { activeSchedule, schedules, loading } = useSchedules()

  // key = scheduleID, so each schedule gets its own fresh grid state when you switch
  if (activeSchedule) {
    return <WeeklyGrid key={activeSchedule.scheduleID} scheduleId={activeSchedule.scheduleID} /> // CHANGED: no title prop (the name lives in the dropdown, like Figma)
  }

  return (
    <main className="workspace">
      <h1>Weekly Schedule</h1>
      {!loading && schedules.length === 0 && (
        <p className="muted">
          You don&rsquo;t have a schedule yet. Click <strong>+ New Schedule</strong> above to create one.
        </p>
      )}
      {!loading && schedules.length > 0 && <p className="muted">Pick a schedule from the dropdown above.</p>}
    </main>
  )
}
