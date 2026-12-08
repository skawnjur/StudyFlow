# StudyFlow frontend (React + Vite)

## Run it
1. Start the Spring Boot backend (it listens on `http://localhost:8080`).
2. In this folder:
   ```
   npm install
   npm run dev
   ```
3. Open the URL Vite prints (usually `http://localhost:5173`). Vite forwards `/api/...` to the backend, so no CORS setup is needed.

For a deployed build (Vercel), set `VITE_API_URL` to the backend URL.

## What is here
- `src/context/AuthContext.jsx` - `useAuth()` gives `user`, `login`, `register`, `logout`
- `src/context/ScheduleContext.jsx` - `useSchedules()` gives `schedules`, `activeSchedule`, `switchSchedule`, `createSchedule`, `deleteSchedule`
- `src/components/LoginPage.jsx`, `TopNavbar.jsx`, `ScheduleSwitcher.jsx`, `NewScheduleDialog.jsx`
- `src/pages/DashboardPage.jsx` - placeholder for the weekly grid
- `src/api/` - fetch calls to `/api/users` and `/api/schedules`

Other screens read the selected schedule with `const { activeSchedule } = useSchedules()`.
