import { useState } from 'react'
import { useAuth } from './context/AuthContext'
import { ScheduleProvider, useSchedules } from './context/ScheduleContext'
import { NotificationProvider } from './context/NotificationContext'
import { PomodoroProvider, usePomodoro } from './context/PomodoroContext'
import LoginPage from './components/LoginPage'
import TopNavbar from './components/TopNavbar'
import BottomTabBar from './components/BottomTabBar'
import DashboardPage from './pages/DashboardPage'
import ImportVerify from './components/ImportVerify'
import NotificationDialog from './components/NotificationDialog'
import NotificationToast from './components/NotificationToast'
import PomodoroTimer from './components/PomodoroTimer'

// Lives inside ScheduleProvider so it can read the selected schedule.
function Shell() {
  const { activeSchedule } = useSchedules()
  const { session, minimized, setMinimized, startSession } = usePomodoro()
  const [importing, setImporting] = useState(false)
  const openImport = activeSchedule ? () => setImporting(true) : undefined

  function handlePomodoroClick() {
    if (session) {
      setMinimized(!minimized)
    } else {
      startSession({ title: 'Quick Focus Session' })
    }
  }

  return (
    <>
      <TopNavbar>
        <button
          type="button"
          className={`btn ${session ? 'btn-primary' : 'btn-outline'} btn-pomo-desktop`}
          onClick={handlePomodoroClick}
        >
          {session ? 'Pomodoro Active' : 'Pomodoro'}
        </button>
        <button type="button" className="btn btn-outline btn-import-desktop" disabled={!openImport} onClick={openImport}>
          Import Schedule (AI)
        </button>
      </TopNavbar>
      {importing && activeSchedule ? (
        <ImportVerify scheduleId={activeSchedule.scheduleID} onClose={() => setImporting(false)} />
      ) : (
        <DashboardPage onOpenImport={openImport} />
      )}
      <BottomTabBar
        activeTab={importing ? 'import' : 'week'}
        pomodoroActive={Boolean(session)}
        onWeek={() => {
          setImporting(false)
          window.scrollTo({ top: 0, behavior: 'smooth' })
        }}
        onPomodoro={handlePomodoroClick}
        onImport={openImport}
      />
      <NotificationToast />
      <NotificationDialog />
      <PomodoroTimer />
    </>
  )
}

function App() {
  const { user } = useAuth()
  if (!user) return <LoginPage />
  return (
    <ScheduleProvider key={user.userID} userId={user.userID}>
      <NotificationProvider>
        <PomodoroProvider>
          <Shell />
        </PomodoroProvider>
      </NotificationProvider>
    </ScheduleProvider>
  )
}

export default App