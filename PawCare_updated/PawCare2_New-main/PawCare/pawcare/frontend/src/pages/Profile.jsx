import { useState } from 'react'
import { api } from '../api'
import { Field, Messages, useAction } from '../ui'

export default function Profile({ user, onChange, onPassword }) {
  const [form, set] = useState({ fullName: user.fullName, mobile: user.mobile })
  const [secret, setSecret] = useState({})
  const [details, runDetails] = useAction()
  const [password, runPassword] = useAction()

  function save(e) {
    e.preventDefault()
    runDetails(async () => onChange(await api('profile', 'PUT', form)), 'Profile saved.')
  }

  async function changePassword(e) {
    e.preventDefault()
    if (await runPassword(() => api('profile/password', 'PUT', secret))) {
      window.alert('Password changed. Please log in again.')
      onPassword()
    }
  }

  return (
    <>
      <h1>My profile</h1>
      <form className="card" onSubmit={save} noValidate>
        <Messages state={details} />
        <p>{user.email} · {user.role}</p>
        <Field label="Full name" name="fullName" form={form} set={set} errors={details.fields} />
        <Field label="Mobile number" name="mobile" form={form} set={set} errors={details.fields} />
        <button disabled={details.busy}>Save profile</button>
      </form>
      <form className="card" onSubmit={changePassword} noValidate>
        <h2>Change password</h2>
        <Messages state={password} />
        <Field label="Current password" name="currentPassword" type="password" form={secret} set={setSecret} errors={password.fields} />
        <Field label="New password" name="newPassword" type="password" form={secret} set={setSecret} errors={password.fields} />
        <button disabled={password.busy}>Change password</button>
      </form>
    </>
  )
}
