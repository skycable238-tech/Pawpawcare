import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../api'
import { Field, ImagePicker, Messages, Table, useAction, useData } from '../ui'

export default function Pets({ user }) {
  const [pets, reload] = useData('pets')
  const [users] = useData(user.role === 'ADMIN' ? 'users' : null)
  const [form, set] = useState({})
  const [state, run] = useAction()
  const canEdit = user.role !== 'VET'
  const input = { form, set, errors: state.fields }

  async function save(e) {
    e.preventDefault()
    const done = await run(
      () => api(form.id ? `pets/${form.id}` : 'pets', form.id ? 'PUT' : 'POST', form),
      form.id ? 'Pet updated.' : 'Pet registered.')
    if (done) { set({}); reload() }
  }

  async function archive(pet) {
    if (!window.confirm(`Archive ${pet.name}?`)) return
    if (await run(() => api(`pets/${pet.id}`, 'DELETE'), 'Pet archived.')) reload()
  }

  async function addPhoto(pet, image) {
    if (await run(() => api(`pets/${pet.id}/photo`, 'POST', { image }), 'Photo uploaded.')) reload()
  }

  return (
    <>
      <h1>Pets</h1>
      <Messages state={state} />
      {canEdit && (
        <form className="card grid" onSubmit={save} noValidate>
          <h2>{form.id ? 'Edit pet' : 'Register a pet'}</h2>
          {user.role === 'ADMIN' && !form.id && (
            <Field label="Owner" name="ownerId" {...input}
              options={users.filter((u) => u.role === 'OWNER').map((u) => ({ value: u.id, label: u.fullName }))} />
          )}
          <Field label="Name" name="name" {...input} />
          <Field label="Species" name="species" options={['Dog', 'Cat', 'Bird', 'Rabbit', 'Other']} {...input} />
          <Field label="Breed" name="breed" {...input} />
          <Field label="Sex" name="sex" options={['Male', 'Female']} {...input} />
          <Field label="Birth date (estimate is fine)" name="birthDate" type="date" {...input} />
          <div>
            <button disabled={state.busy}>{form.id ? 'Save changes' : 'Add pet'}</button>
            {form.id && <button type="button" className="plain" onClick={() => set({})}>Stop editing</button>}
          </div>
        </form>
      )}
      <Table
        head={['Photo', 'Name', 'Species', 'Breed', 'Sex', 'Age', 'Owner', '']}
        empty="No pets yet."
        rows={pets.map((p) => ({
          key: p.id,
          cells: [p.photoUrl ? <img className="thumb" src={p.photoUrl} alt={p.name} /> : '—',
            p.name, p.species, p.breed, p.sex, p.age, p.ownerName,
            <>
              <Link to={`/pets/${p.id}/records`}>Records</Link>
              {p.archived ? ' · Archived' : canEdit && (
              <>
                <ImagePicker label="Photo" onPick={(image) => addPhoto(p, image)} />
                <button className="plain" onClick={() => set(p)}>Edit</button>
                <button className="plain" onClick={() => archive(p)}>Archive</button>
              </>
              )}
            </>],
        }))}
      />
    </>
  )
}
