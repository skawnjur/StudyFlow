import { useAuth } from './context/AuthContext' // CHANGED
import { ScheduleProvider } from './context/ScheduleContext' // CHANGED
import LoginPage from './components/LoginPage' // CHANGED
import TopNavbar from './components/TopNavbar' // CHANGED
import BottomTabBar from './components/BottomTabBar' // CHANGED (new: phone bottom bar)
import DashboardPage from './pages/DashboardPage' // CHANGED

// CHANGED: replaced the Vite demo page.
// Logged out -> Login/Register. Logged in -> top bar + dashboard (+ bottom tab bar on phones).
function App() {
  const { user } = useAuth()

  if (!user) return <LoginPage />

  return (
    // key resets the schedule state if a different user logs in
    <ScheduleProvider key={user.userID} userId={user.userID}>
      <TopNavbar>{/* Aljun: put the "Import Schedule (AI)" button here */}</TopNavbar>
      <DashboardPage />
      <BottomTabBar /> {/* CHANGED. Aljun: <BottomTabBar onImport={...} /> enables the Import tab */}
    </ScheduleProvider>
  )
}

export default App
