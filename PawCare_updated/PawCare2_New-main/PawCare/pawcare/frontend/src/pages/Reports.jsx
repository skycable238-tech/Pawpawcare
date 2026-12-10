import { Link } from 'react-router-dom'
import { Table, useData } from '../ui'

export default function Reports() {
  const [report, , error] = useData('reports', null)
  if (error) return <p className="msg error">{error}</p>
  if (!report) return <p>Loading reports…</p>
  const stats = [
    ['Deposits collected today', report.depositsToday],
    ['Deposits collected this month', report.depositsThisMonth],
    ['Completed services this month', report.completedServicesThisMonth],
  ]
  return (
    <>
      <h2>Revenue</h2>
      <div className="stats">
        {stats.map(([label, value]) => <div className="card" key={label}><b>₱{value.toLocaleString()}</b>{label}</div>)}
      </div>
      <h2>Today's appointments</h2>
      <Table
        head={['Time', 'Pet', 'Owner', 'Service', 'Vet', 'Status']}
        empty="No appointments today."
        rows={report.dailyAppointments.map((a) => ({
          key: a.id, cells: [a.time, a.petName, a.ownerName, a.serviceName, a.vetName, a.status.replace('_', ' ')],
        }))}
      />
      <h2>Vaccinations due in the next 30 days</h2>
      <Table
        head={['Due', 'Pet', 'Vaccine', 'Owner']}
        empty="No vaccinations due."
        rows={report.upcomingVaccinations.map((v) => ({
          key: v.id, cells: [v.dueDate, <Link to={`/pets/${v.petId}/records`}>{v.petName}</Link>, v.vaccine, v.ownerName],
        }))}
      />
    </>
  )
}
