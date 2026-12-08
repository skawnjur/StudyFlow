import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import './index.css'
import App from './App.jsx'
import { AuthProvider } from './context/AuthContext.jsx' // CHANGED

createRoot(document.getElementById('root')).render(
  <StrictMode>
    {/* CHANGED: AuthProvider wraps the whole app so every screen can call useAuth() */}
    <AuthProvider>
      <App />
    </AuthProvider>
  </StrictMode>,
)
