import { useCallback, useEffect, useState } from 'react'
import { api } from './api'

/** Loads data from the API and lets the page reload it after a change. */
export function useData(path, initial = []) {
  const [data, setData] = useState(initial)
  const [error, setError] = useState('')
  const reload = useCallback(() => {
    if (!path) return setData(initial)
    api(path).then(setData).catch((e) => setError(e.message))
  }, [path])
  useEffect(() => { reload() }, [reload])
  return [data, reload, error]
}

/** Runs an action and keeps its success or error message. */
export function useAction() {
  const [state, setState] = useState({ ok: '', error: '', fields: {}, busy: false })
  async function run(action, ok = '') {
    setState({ ok: '', error: '', fields: {}, busy: true })
    try {
      await action()
      setState({ ok, error: '', fields: {}, busy: false })
      return true
    } catch (e) {
      setState({ ok: '', error: e.message, fields: e.fields || {}, busy: false })
      return false
    }
  }
  return [state, run]
}

export function Messages({ state }) {
  return (
    <>
      {state.error && <p className="msg error" role="alert">{state.error}</p>}
      {state.ok && <p className="msg ok" role="status">{state.ok}</p>}
    </>
  )
}

export function Field({ label, name, form, set, errors = {}, options, ...props }) {
  const value = form[name] ?? ''
  const change = (e) => set({ ...form, [name]: e.target.value })
  return (
    <label className="field">
      <span>{label}</span>
      {options ? (
        <select name={name} value={value} onChange={change} {...props}>
          <option value="">Choose…</option>
          {options.map((o) => <option key={o.value ?? o} value={o.value ?? o}>{o.label ?? o}</option>)}
        </select>
      ) : (
        <input name={name} value={value} onChange={change} {...props} />
      )}
      {errors[name] && <small>{errors[name]}</small>}
    </label>
  )
}

export function Table({ head, rows, empty }) {
  if (!rows.length) return <p className="empty">{empty}</p>
  return (
    <div className="scroll">
      <table>
        <thead><tr>{head.map((h) => <th key={h}>{h}</th>)}</tr></thead>
        <tbody>{rows.map((r) => <tr key={r.key}>{r.cells.map((c, i) => <td key={i}>{c}</td>)}</tr>)}</tbody>
      </table>
    </div>
  )
}

/** Reads a chosen image as a data URL so it can be sent to the API. */
export function ImagePicker({ label, onPick }) {
  function change(e) {
    const file = e.target.files[0]
    e.target.value = ''
    if (!file) return
    if (file.size > 5 * 1024 * 1024) return window.alert('The image must be 5 MB or smaller.')
    const reader = new FileReader()
    reader.onload = () => onPick(reader.result)
    reader.readAsDataURL(file)
  }
  return (
    <label className="picker">
      {label}
      <input type="file" accept="image/jpeg,image/png,image/webp" onChange={change} />
    </label>
  )
}
