import { useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api } from '../api'
import { Field, ImagePicker, Messages, Table, useAction, useData } from '../ui'

const TYPES = ['VACCINATION', 'TREATMENT', 'PRESCRIPTION', 'NOTE']

export default function Records({ user }) {
  const { petId } = useParams()
  const [history, reload, error] = useData(`pets/${petId}/records`, { pet: {}, records: [] })
  const [form, set] = useState({})
  const [state, run] = useAction()
  const staff = user.role !== 'OWNER'
  const input = { form, set, errors: state.fields }

  async function save(e) {
    e.preventDefault()
    const done = await run(
      () => api(form.id ? `records/${form.id}` : `pets/${petId}/records`, form.id ? 'PUT' : 'POST', form),
      'Record saved.')
    if (done) { set({}); reload() }
  }

  async function remove(r) {
    if (!window.confirm(`Delete the record "${r.title}"?`)) return
    if (await run(() => api(`records/${r.id}`, 'DELETE'), 'Record deleted.')) reload()
  }

  async function addCard(r, image) {
    if (await run(() => api(`records/${r.id}/card`, 'POST', { image }), 'Vaccination card uploaded.')) reload()
  }

  return (
    <>
      <p><Link to="/pets">← Back to pets</Link></p>
      <h1>Medical records{history.pet.name ? `: ${history.pet.name}` : ''}</h1>
      {error && <p className="msg error">{error}</p>}
      <Messages state={state} />
      {staff && (
        <form className="card grid" onSubmit={save} noValidate>
          <h2>{form.id ? 'Edit record' : 'Add a record'}</h2>
          <Field label="Type" name="type" options={TYPES} {...input} />
          <Field label="Title (vaccine, treatment or medicine)" name="title" maxLength={80} {...input} />
          <Field label="Date" name="date" type="date" {...input} />
          {form.type === 'VACCINATION' && <Field label="Next due date" name="nextDueDate" type="date" {...input} />}
          <Field label="Details / dosage / notes" name="details" maxLength={1000} {...input} />
          <div>
            <button disabled={state.busy}>Save record</button>
            {form.id && <button type="button" className="plain" onClick={() => set({})}>Stop editing</button>}
          </div>
        </form>
      )}
      <Table
        head={['Date', 'Type', 'Title', 'Details', 'Next due', 'Card', 'Updated by', '']}
        empty="No medical records yet."
        rows={history.records.map((r) => ({
          key: r.id,
          cells: [r.date, r.type, r.title, r.details, r.nextDueDate,
            <>
              {r.cardUrl && <a href={r.cardUrl} target="_blank" rel="noreferrer">View card</a>}
              {staff && r.type === 'VACCINATION' && <ImagePicker label={r.cardUrl ? 'Replace' : 'Upload card'} onPick={(image) => addCard(r, image)} />}
            </>,
            r.updatedBy,
            staff && (
              <>
                <button className="plain" onClick={() => set(r)}>Edit</button>
                {user.role === 'ADMIN' && <button className="plain" onClick={() => remove(r)}>Delete</button>}
              </>
            )],
        }))}
      />
    </>
  )
}
