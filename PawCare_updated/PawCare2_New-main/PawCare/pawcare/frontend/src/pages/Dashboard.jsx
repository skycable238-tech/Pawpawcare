import { Link } from 'react-router-dom'
import { Table, useData } from '../ui'
import Reports from './Reports'

const TITLES = { OWNER: 'Pet owner dashboard', VET: 'Veterinarian dashboard', ADMIN: 'Clinic admin dashboard' }

export default function Dashboard({ user }) {
  const [appointments, , error] = useData('appointments')
  const [pets] = useData('pets')
  const today = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Manila' })
  const confirmed = appointments.filter((a) => a.status === 'CONFIRMED')
  const upcoming = confirmed.filter((a) => a.date >= today)
  const stats = [
    ["Today's appointments", confirmed.filter((a) => a.date === today).length],
    ['Upcoming appointments', upcoming.length],
    [user.role === 'OWNER' ? 'My pets' : 'Registered pets', pets.filter((p) => !p.archived).length],
  ]

  return (
    <>
      <h1>{TITLES[user.role]}</h1>
      <p>Welcome, {user.fullName}.</p>
      {error && <p className="msg error">{error}</p>}
      <div className="stats">
        {stats.map(([label, value]) => <div className="card" key={label}><b>{value}</b>{label}</div>)}
      </div>
      {user.role === 'ADMIN' && <Reports />}
      <h2>Next appointments</h2>
      <Table
        head={['Date', 'Time', 'Pet', 'Service', 'Vet', 'Owner']}
        empty="No upcoming appointments."
        rows={upcoming.slice(0, 5).map((a) => ({ key: a.id, cells: [a.date, a.time, a.petName, a.serviceName, a.vetName, a.ownerName] }))}
      />
      {user.role !== 'VET' && <p><Link to="/appointments">Book an appointment</Link></p>}
    </>
  )
}
