export const token = {
  get: () => sessionStorage.getItem('token'),
  set: (t) => (t ? sessionStorage.setItem('token', t) : sessionStorage.removeItem('token')),
}

export async function api(path, method = 'GET', body) {
  const headers = { 'Content-Type': 'application/json' }
  if (token.get()) headers.Authorization = `Bearer ${token.get()}`
  const res = await fetch(`/api/${path}`, { method, headers, body: body && JSON.stringify(body) })
  const data = await res.json().catch(() => ({}))
  if (!res.ok) {
    if (res.status === 401 && token.get()) {
      token.set(null)
      window.location.assign('/login')
    }
    const error = new Error(data.message || 'The server could not be reached.')
    error.fields = data.fields || {}
    throw error
  }
  return data
}
