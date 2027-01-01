import { useEffect, useState } from 'react'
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

const THEME_STORAGE_KEY = 'studyflow.theme'

function getInitialTheme() {
  try {
    const saved = window.localStorage.getItem(THEME_STORAGE_KEY)
    if (saved === 'light' || saved === 'dark') return saved
  } catch {
    // Ignore storage errors
  }
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}

// Lives inside ScheduleProvider so it can read the selected schedule.
function Shell({ theme, onToggleTheme }) {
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
      <TopNavbar theme={theme} onToggleTheme={onToggleTheme}>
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
        <ImportVerify key={activeSchedule.scheduleID} scheduleId={activeSchedule.scheduleID} onClose={() => setImporting(false)} />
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
  const [theme, setTheme] = useState(getInitialTheme)

  useEffect(() => {
    document.documentElement.dataset.theme = theme
    try {
      window.localStorage.setItem(THEME_STORAGE_KEY, theme)
    } catch {
      // Ignore storage errors
    }
  }, [theme])

  const toggleTheme = () => setTheme((prev) => (prev === 'dark' ? 'light' : 'dark'))

  if (!user) return <LoginPage theme={theme} onToggleTheme={toggleTheme} />
  return (
    <ScheduleProvider key={user.userID} userId={user.userID}>
      <NotificationProvider>
        <PomodoroProvider>
          <Shell theme={theme} onToggleTheme={toggleTheme} />
        </PomodoroProvider>
      </NotificationProvider>
    </ScheduleProvider>
  )
}

export default App