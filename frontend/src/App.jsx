import { useState } from 'react'
import { useAuth } from './context/AuthContext'
import { ScheduleProvider, useSchedules } from './context/ScheduleContext'
import { NotificationProvider } from './context/NotificationContext'
import LoginPage from './components/LoginPage'
import TopNavbar from './components/TopNavbar'
import BottomTabBar from './components/BottomTabBar'
import DashboardPage from './pages/DashboardPage'
import ImportVerify from './components/ImportVerify'
import NotificationDialog from './components/NotificationDialog'
import NotificationToast from './components/NotificationToast'

// Lives inside ScheduleProvider so it can read the selected schedule.
function Shell() {
  const { activeSchedule } = useSchedules()
  const [importing, setImporting] = useState(false)
  const openImport = activeSchedule ? () => setImporting(true) : undefined

  return (
    <>
      <TopNavbar>
        <button type="button" className="btn btn-outline btn-import-desktop" disabled={!openImport} onClick={openImport}>
          Import Schedule (AI)
        </button>
      </TopNavbar>
      {importing && activeSchedule ? (
        <ImportVerify scheduleId={activeSchedule.scheduleID} onClose={() => setImporting(false)} />
      ) : (
        <DashboardPage />
      )}
      <BottomTabBar
        activeTab={importing ? 'import' : 'week'}
        onWeek={() => {
          setImporting(false)
          window.scrollTo({ top: 0, behavior: 'smooth' })
        }}
        onImport={openImport}
      />
      <NotificationToast />
      <NotificationDialog />
    </>
  )
}

function App() {
  const { user } = useAuth()
  if (!user) return <LoginPage />
  return (
    <ScheduleProvider key={user.userID} userId={user.userID}>
      <NotificationProvider>
        <Shell />
      </NotificationProvider>
    </ScheduleProvider>
  )
}

export default App