export const base = import.meta.env.VITE_API_URL || 'http://localhost:8080'
let token = ''
export function session(value) {
  token = value
}
export async function request(path, body, key, attempt = 0) {
  const headers = {}
  if (token) headers.Authorization = 'Bearer ' + token
  if (key) headers['Idempotency-Key'] = key
  if (body) headers['Content-Type'] = 'application/json'
  let res
  try {
    res = await fetch(base + '/api/v1/' + path, {
      headers,
      method: body ? 'POST' : 'GET',
      body: body && JSON.stringify(body),
      signal: AbortSignal.timeout(32000),
    })
    if ([502, 503, 504].includes(res.status)) throw Error()
  } catch {
    if (attempt < 4 && (!body || key || path === 'auth/login')) {
      await new Promise((resolve) => setTimeout(resolve, 2000 * (attempt + 1)))
      return request(path, body, key, attempt + 1)
    }
    throw Error(
      'Service is waking up. Retry shortly.' +
        (key ? ' Reuse this key to check the payment.' : ''),
    )
  }
  const data = await res.json().catch(() => null)
  if (!res.ok) {
    if (res.status === 401 && token) window.dispatchEvent(new Event('expired'))
    const details = Object.entries(data?.fieldErrors || {})
      .map(([k, v]) => k + ' ' + v)
      .join(', ')
    throw Error(
      details ||
        data?.message ||
        'Unable to complete this request. Please retry.',
    )
  }
  if (!data) throw Error('Unexpected response. Please retry.')
  if (key) data.replayed = res.headers.get('X-Idempotent-Replay') === 'true'
  return data
}
export function money(value) {
  let n = BigInt(value)
  return (
    '₹' +
    (n / 100n).toLocaleString('en-IN') +
    '.' +
    String(n % 100n).padStart(2, '0')
  )
}
export const date = (value) =>
  new Date(value).toLocaleString('en-IN', {
    timeZone: 'Asia/Kolkata',
    day: 'numeric',
    month: 'short',
    hour: '2-digit',
    minute: '2-digit',
  })
export const short = (value) => value.slice(0, 9) + '…' + value.slice(-6)
