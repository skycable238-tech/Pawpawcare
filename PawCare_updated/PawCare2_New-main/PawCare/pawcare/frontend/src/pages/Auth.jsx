import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../api'
import { Field, Messages, useAction } from '../ui'

export function Login({ onLogin }) {
  const [form, set] = useState({})
  const [state, run] = useAction()
  const registered = useLocation().state?.registered

  function submit(e) {
    e.preventDefault()
    run(async () => onLogin(await api('auth/login', 'POST', form)))
  }

  return (
    <form className="card" onSubmit={submit} noValidate>
      <h1>Log in to PawCare</h1>
      {registered && !state.error && <p className="msg ok">Account created. You can log in now.</p>}
      <Messages state={state} />
      <Field label="Email" name="email" type="email" form={form} set={set} />
      <Field label="Password" name="password" type="password" form={form} set={set} />
      <button disabled={state.busy}>Log in</button>
      <p>New pet owner? <Link to="/register">Create an account</Link></p>
    </form>
  )
}

export function Register() {
  const [form, set] = useState({})
  const [consent, setConsent] = useState(false)
  const [state, run] = useAction()
  const navigate = useNavigate()
  const input = { form, set, errors: state.fields }

  async function submit(e) {
    e.preventDefault()
    const done = await run(() => api('auth/register', 'POST', { ...form, consent }))
    if (done) navigate('/login', { state: { registered: true } })
  }

  return (
    <form className="card" onSubmit={submit} noValidate>
      <h1>Create your account</h1>
      <Messages state={state} />
      <Field label="Full name" name="fullName" {...input} />
      <Field label="Email" name="email" type="email" {...input} />
      <Field label="Mobile number" name="mobile" placeholder="09171234567" {...input} />
      <Field label="Password" name="password" type="password" {...input} />
      <label className="check">
        <input type="checkbox" checked={consent} onChange={(e) => setConsent(e.target.checked)} />
        I agree that the clinic may store my details to provide its services.
      </label>
      {state.fields.consent && <small className="error">{state.fields.consent}</small>}
      <button disabled={state.busy}>Register</button>
      <p><Link to="/login">Back to log in</Link></p>
    </form>
  )
}
