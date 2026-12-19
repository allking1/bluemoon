// HTTP client gọi REST API backend thật. Tuyệt đối không in token hay cookie ra log.

export class ApiClient {
  constructor(baseUrl) {
    this.baseUrl = baseUrl.replace(/\/+$/, '')
  }

  async waitForReady(timeoutMs = 150_000) {
    const deadline = Date.now() + timeoutMs
    let attempt = 0
    while (Date.now() < deadline) {
      attempt += 1
      try {
        const res = await fetch(`${this.baseUrl}/auth/me`, {
          method: 'GET',
          headers: { Accept: 'application/json' },
        })
        if (res.status === 401 || res.status === 200) {
          console.log(`[seed] Backend ready sau ${attempt} lần kiểm tra.`)
          return
        }
      } catch {
        // Backend chưa lắng nghe cổng; chờ thử lại.
      }
      await new Promise((resolve) => setTimeout(resolve, 2000))
    }
    throw new Error(`Backend không sẵn sàng sau ${Math.round(timeoutMs / 1000)}s tại ${this.baseUrl}`)
  }

  async request(method, path, { token = null, json = undefined, headers: extra = {} } = {}) {
    const headers = { Accept: 'application/json', ...extra }
    if (json !== undefined) headers['Content-Type'] = 'application/json'
    if (token) headers.Authorization = `Bearer ${token}`

    const res = await fetch(`${this.baseUrl}${path}`, {
      method,
      headers,
      body: json === undefined ? undefined : JSON.stringify(json),
    })

    const text = await res.text()
    let body = null
    if (text) {
      try {
        body = JSON.parse(text)
      } catch {
        body = null
      }
    }

    if (!res.ok) {
      const code = body?.errorCode ?? body?.code ?? 'UNKNOWN'
      throw new Error(`API ${method} ${path} failed: status=${res.status} code=${code}`)
    }
    return body
  }

  async login(username, password) {
    const data = await this.request('POST', '/auth/login', { json: { username, password } })
    return data.accessToken
  }
}
