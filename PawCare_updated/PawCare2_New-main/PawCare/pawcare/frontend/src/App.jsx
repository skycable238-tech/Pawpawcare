import { useEffect, useState } from 'react'
import { Navigate, NavLink, Route, Routes, useNavigate } from 'react-router-dom'
import { api, token } from './api'
import { Login, Register } from './pages/Auth'
import Dashboard from './pages/Dashboard'
import Profile from './pages/Profile'
import Pets from './pages/Pets'
import Appointments from './pages/Appointments'
import { Services, Hours, Users } from './pages/Manage'
import Records from './pages/Records'
import Payments from './pages/Payments'

const LINKS = [
  ['/', 'Dashboard', ['OWNER', 'VET', 'ADMIN']],
  ['/appointments', 'Appointments', ['OWNER', 'VET', 'ADMIN']],
  ['/pets', 'Pets', ['OWNER', 'VET', 'ADMIN']],
  ['/payments', 'Payments', ['OWNER', 'ADMIN']],
  ['/hours', 'Working hours', ['VET', 'ADMIN']],
  ['/services', 'Services', ['ADMIN']],
  ['/users', 'Users', ['ADMIN']],
  ['/profile', 'My profile', ['OWNER', 'VET', 'ADMIN']],
]

export default function App() {
  const [user, setUser] = useState(null)
  const [loading, setLoading] = useState(!!token.get())
  const navigate = useNavigate()

  useEffect(() => {
    if (token.get()) api('profile').then(setUser).catch(() => token.set(null)).finally(() => setLoading(false))
  }, [])

  function signedIn(result) {
    token.set(result.token)
    setUser(result.user)
    navigate('/')
  }

  async function logout() {
    await api('auth/logout', 'POST').catch(() => {})
    token.set(null)
    setUser(null)
    navigate('/login')
  }

  if (loading) return <main>Loading…</main>

  if (!user) {
    return (
      <main className="narrow">
        <Routes>
          <Route path="/login" element={<Login onLogin={signedIn} />} />
          <Route path="/register" element={<Register />} />
          <Route path="*" element={<Navigate to="/login" replace />} />
        </Routes>
      </main>
    )
  }

  const only = (roles, element) => (roles.includes(user.role) ? element : <h1>Access denied</h1>)

  return (
    <>
      <nav>
        <strong>PawCare</strong>
        {LINKS.filter((l) => l[2].includes(user.role)).map(([to, label]) => <NavLink key={to} to={to} end>{label}</NavLink>)}
        <span className="who">{user.fullName} · {user.role}</span>
        <button onClick={logout}>Log out</button>
      </nav>
      <main>
        <Routes>
          <Route path="/" element={<Dashboard user={user} />} />
          <Route path="/appointments" element={<Appointments user={user} />} />
          <Route path="/pets" element={<Pets user={user} />} />
          <Route path="/pets/:petId/records" element={<Records user={user} />} />
          <Route path="/payments" element={only(['OWNER', 'ADMIN'], <Payments user={user} />)} />
          <Route path="/hours" element={only(['VET', 'ADMIN'], <Hours user={user} />)} />
          <Route path="/services" element={only(['ADMIN'], <Services />)} />
          <Route path="/users" element={only(['ADMIN'], <Users user={user} />)} />
          <Route path="/profile" element={<Profile user={user} onChange={setUser} onPassword={logout} />} />
          <Route path="*" element={<Navigate to="/" replace />} />
        </Routes>
      </main>
    </>
  )
}
