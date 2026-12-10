import { Table, useData } from '../ui'

export default function Payments({ user }) {
  const [payments, , error] = useData('payments')
  return (
    <>
      <h1>{user.role === 'ADMIN' ? 'Payments' : 'Payment history'}</h1>
      {error && <p className="msg error">{error}</p>}
      <Table
        head={['Created', 'Owner', 'Pet', 'Appointment', 'Deposit', 'Payment', 'Booking']}
        empty="No payments yet."
        rows={payments.map((p) => ({
          key: p.id,
          cells: [new Date(p.createdAt).toLocaleString(), p.ownerName, p.petName, p.appointmentDate, `₱${p.amount}`,
            <span className={`tag ${p.status}`}>{p.status}</span>, p.appointmentStatus.replace('_', ' ')],
        }))}
      />
    </>
  )
}
