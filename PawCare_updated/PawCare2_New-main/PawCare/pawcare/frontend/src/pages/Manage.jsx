import { useState } from 'react'
import { api } from '../api'
import { Field, Messages, Table, useAction, useData } from '../ui'

export function Services() {
  const [services, reload] = useData('services')
  const [form, set] = useState({})
  const [state, run] = useAction()
  const input = { form, set, errors: state.fields }

  async function save(e, body = form) {
    e?.preventDefault()
    const done = await run(() => api(body.id ? `services/${body.id}` : 'services', body.id ? 'PUT' : 'POST', body), 'Service saved.')
    if (done) { set({}); reload() }
  }

  return (
    <>
      <h1>Services</h1>
      <Messages state={state} />
      <form className="card grid" onSubmit={save} noValidate>
        <h2>{form.id ? 'Edit service' : 'Add a service'}</h2>
        <Field label="Name" name="name" {...input} />
        <Field label="Description" name="description" {...input} />
        <Field label="Duration (minutes)" name="durationMinutes" type="number" {...input} />
        <Field label="Price (₱)" name="price" type="number" {...input} />
        <Field label="Deposit (₱)" name="deposit" type="number" {...input} />
        <div><button disabled={state.busy}>Save service</button></div>
      </form>
      <Table
        head={['Name', 'Minutes', 'Price', 'Deposit', 'Status', '']}
        empty="No services yet."
        rows={services.map((s) => ({
          key: s.id,
          cells: [s.name, s.durationMinutes, `₱${s.price}`, `₱${s.deposit}`, s.active ? 'Active' : 'Inactive',
            <>
              <button className="plain" onClick={() => set(s)}>Edit</button>
              <button className="plain" onClick={() => save(null, { ...s, active: !s.active })}>{s.active ? 'Deactivate' : 'Activate'}</button>
            </>],
        }))}
      />
    </>
  )
}

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

export function Hours({ user }) {
  const [vets] = useData('vets')
  const [vetId, setVetId] = useState(user.role === 'VET' ? user.id : '')
  const [hours, reload] = useData(vetId ? `vets/${vetId}/hours` : null)
  const [form, set] = useState({})
  const [state, run] = useAction()
  const input = { form, set, errors: state.fields }

  async function send(body, ok) {
    if (await run(() => api(`vets/${vetId}/hours`, 'PUT', body), ok)) reload()
  }

  return (
    <>
      <h1>Working hours</h1>
      <Messages state={state} />
      {user.role === 'ADMIN' && (
        <label className="field"><span>Veterinarian</span>
          <select name="vet" value={vetId} onChange={(e) => setVetId(e.target.value)}>
            <option value="">Choose…</option>
            {vets.map((v) => <option key={v.id} value={v.id}>{v.fullName}</option>)}
          </select>
        </label>
      )}
      {vetId && (
        <>
          <form className="card grid" noValidate onSubmit={(e) => { e.preventDefault(); send(form, 'Hours saved.') }}>
            <Field label="Day" name="day" options={DAYS} {...input} />
            <Field label="Start" name="start" type="time" {...input} />
            <Field label="End" name="end" type="time" {...input} />
            <div><button disabled={state.busy}>Save hours</button></div>
          </form>
          <Table
            head={['Day', 'Start', 'End', '']}
            empty="No working hours set. Owners cannot book this veterinarian yet."
            rows={hours.map((h) => ({
              key: h.id,
              cells: [h.day, h.start, h.end, <button className="plain" onClick={() => send({ day: h.day, off: true }, 'Day removed.')}>Remove</button>],
            }))}
          />
        </>
      )}
    </>
  )
}

export function Users({ user }) {
  const [users, reload] = useData('users')
  const [form, set] = useState({})
  const [state, run] = useAction()
  const input = { form, set, errors: state.fields }

  async function create(e) {
    e.preventDefault()
    if (await run(() => api('users', 'POST', form), 'Account created.')) { set({}); reload() }
  }

  async function toggle(u) {
    if (await run(() => api(`users/${u.id}`, 'PUT', { active: !u.active }), 'Account updated.')) reload()
  }

  return (
    <>
      <h1>Users</h1>
      <Messages state={state} />
      <form className="card grid" onSubmit={create} noValidate>
        <h2>Create an account</h2>
        <Field label="Full name" name="fullName" {...input} />
        <Field label="Email" name="email" type="email" {...input} />
        <Field label="Mobile number" name="mobile" {...input} />
        <Field label="Password" name="password" type="password" autoComplete="new-password" {...input} />
        <Field label="Role" name="role" options={['OWNER', 'VET', 'ADMIN']} {...input} />
        <div><button disabled={state.busy}>Create account</button></div>
      </form>
      <Table
        head={['Name', 'Email', 'Role', 'Status', '']}
        empty="No users."
        rows={users.map((u) => ({
          key: u.id,
          cells: [u.fullName, u.email, u.role, u.active ? 'Active' : 'Deactivated',
            u.id !== user.id && <button className="plain" onClick={() => toggle(u)}>{u.active ? 'Deactivate' : 'Activate'}</button>],
        }))}
      />
    </>
  )
}
