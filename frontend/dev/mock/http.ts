// CHỈ DÙNG CHO DEV. Hạ tầng HTTP của mock: định tuyến, ProblemDetail, phân trang, xác thực qua backend thật.
import type { IncomingMessage, ServerResponse } from 'node:http'

export type ModuleName = 'billing' | 'collection' | 'contribution' | 'notification'

export class HttpError extends Error {
  readonly status: number
  readonly code: string
  readonly errorCode: string
  readonly fieldErrors: Record<string, string> | undefined

  constructor(status: number, errorCode: string, detail: string, options: { code?: string; fieldErrors?: Record<string, string> } = {}) {
    super(detail)
    this.status = status
    this.errorCode = errorCode
    this.code = options.code ?? errorCode
    this.fieldErrors = options.fieldErrors
  }
}

export const badRequest = (errorCode: string, detail: string) => new HttpError(400, errorCode, detail)
export const notFound = (what: string) => new HttpError(404, 'NOT_FOUND', `${what} not found`)
export const forbidden = () => new HttpError(403, 'FORBIDDEN', 'You do not have permission to perform this action')
export const conflict = (errorCode: string, detail: string, code?: string) => new HttpError(409, errorCode, detail, { code })
export const business = (errorCode: string, detail: string) => new HttpError(422, errorCode, detail)

const TITLES: Record<number, string> = {
  400: 'Bad Request',
  401: 'Unauthorized',
  403: 'Forbidden',
  404: 'Not Found',
  409: 'Conflict',
  422: 'Unprocessable Entity',
  502: 'Bad Gateway',
}

export type Actor = {
  accountId: number
  username: string
  roles: string[]
  personId: number | null
  authorization: string
}

export type Reply = { status: number; body?: unknown; headers?: Record<string, string> }

export type Ctx = {
  method: string
  params: string[]
  query: URLSearchParams
  body: unknown
  header: (name: string) => string | undefined
  actor: () => Promise<Actor>
  backend: <T>(path: string) => Promise<T>
}

export type Route = { method: string; pattern: RegExp; handler: (ctx: Ctx) => Promise<Reply> | Reply }

export const ok = (body: unknown): Reply => ({ status: 200, body })
export const created = (body: unknown, location?: string): Reply => ({
  status: 201,
  body,
  headers: location ? { Location: location } : undefined,
})
export const noContent = (): Reply => ({ status: 204 })

// ---------- Xác thực: hỏi backend thật /auth/me bằng chính access token của người gọi ----------

type MeResponse = {
  accountId: number
  username: string
  status: string
  roles: string[]
  person: { personId: number } | null
}

export type KnownAccount = { accountId: number; roles: string[]; personId: number | null }

/** Tài khoản đã từng gọi mock; module notification dùng để chọn người nhận (xem notification.ts). */
export const knownAccounts = new Map<number, KnownAccount>()

const actorCache = new Map<string, { actor: Actor; at: number }>()

async function resolveActor(backendUrl: string, authorization: string | undefined): Promise<Actor> {
  if (!authorization?.startsWith('Bearer ')) throw new HttpError(401, 'UNAUTHORIZED', 'Authentication is required')
  const cached = actorCache.get(authorization)
  if (cached && Date.now() - cached.at < 30_000) return cached.actor
  let res: Response
  try {
    res = await fetch(`${backendUrl}/api/v1/auth/me`, { headers: { Authorization: authorization, Accept: 'application/json' } })
  } catch {
    throw new HttpError(502, 'BACKEND_UNREACHABLE', `Mock cannot reach backend at ${backendUrl}`)
  }
  if (res.status === 401) throw new HttpError(401, 'UNAUTHORIZED', 'Authentication is required')
  if (!res.ok) throw new HttpError(res.status === 403 ? 403 : 502, res.status === 403 ? 'FORBIDDEN' : 'BACKEND_ERROR', 'auth/me failed')
  const me = (await res.json()) as MeResponse
  if (me.status !== 'ACTIVE') throw forbidden()
  const actor: Actor = {
    accountId: me.accountId,
    username: me.username,
    roles: me.roles,
    personId: me.person?.personId ?? null,
    authorization,
  }
  knownAccounts.set(actor.accountId, { accountId: actor.accountId, roles: actor.roles, personId: actor.personId })
  actorCache.set(authorization, { actor, at: Date.now() })
  return actor
}

export async function requireRole(ctx: Ctx, ...roles: string[]): Promise<Actor> {
  const actor = await ctx.actor()
  if (roles.length > 0 && !actor.roles.some((role) => roles.includes(role))) throw forbidden()
  return actor
}

async function backendGet<T>(backendUrl: string, authorization: string | undefined, path: string): Promise<T> {
  let res: Response
  try {
    res = await fetch(`${backendUrl}/api/v1${path}`, {
      headers: { Accept: 'application/json', ...(authorization ? { Authorization: authorization } : {}) },
    })
  } catch {
    throw new HttpError(502, 'BACKEND_UNREACHABLE', `Mock cannot reach backend at ${backendUrl}`)
  }
  if (res.status === 404) throw notFound(path)
  if (res.status === 403) throw forbidden()
  if (res.status === 401) throw new HttpError(401, 'UNAUTHORIZED', 'Authentication is required')
  if (!res.ok) throw new HttpError(502, 'BACKEND_ERROR', `Backend ${path} returned ${res.status}`)
  return (await res.json()) as T
}

// ---------- Đọc tham số ----------

export function pageParams(query: URLSearchParams): { page: number; size: number } {
  const page = intParam(query, 'page') ?? 0
  const size = intParam(query, 'size') ?? 20
  if (page < 0 || size < 1 || size > 100) throw business('INVALID_PAGE', 'Page or size is invalid')
  return { page, size }
}

export function intParam(query: URLSearchParams, name: string): number | null {
  const raw = query.get(name)
  if (raw === null || raw === '') return null
  if (!/^-?\d+$/.test(raw)) throw badRequest('TYPE_MISMATCH', `Parameter ${name} has invalid type`)
  return Number(raw)
}

export function enumParam<T extends string>(query: URLSearchParams, name: string, values: readonly T[]): T | null {
  const raw = query.get(name)
  if (raw === null || raw === '') return null
  if (!values.includes(raw as T)) throw badRequest('TYPE_MISMATCH', `Parameter ${name} has invalid value`)
  return raw as T
}

export function boolParam(query: URLSearchParams, name: string): boolean | null {
  const raw = query.get(name)
  if (raw === null || raw === '') return null
  if (raw !== 'true' && raw !== 'false') throw badRequest('TYPE_MISMATCH', `Parameter ${name} has invalid type`)
  return raw === 'true'
}

export function dateParam(query: URLSearchParams, name: string): string | null {
  const raw = query.get(name)
  if (raw === null || raw === '') return null
  if (!isIsoDate(raw)) throw badRequest('TYPE_MISMATCH', `Parameter ${name} has invalid type`)
  return raw
}

export const isIsoDate = (value: unknown): value is string =>
  typeof value === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(value) && !Number.isNaN(Date.parse(`${value}T00:00:00Z`))

export const isYearMonth = (value: unknown): value is string => typeof value === 'string' && /^\d{4}-(0[1-9]|1[0-2])$/.test(value)

export function paginate<T>(items: readonly T[], page: number, size: number) {
  return {
    items: items.slice(page * size, page * size + size),
    page,
    size,
    totalElements: items.length,
    totalPages: Math.ceil(items.length / size),
  }
}

export const containsIgnoreCase = (value: string | null, needle: string | null) =>
  !needle || (value ?? '').toLowerCase().includes(needle.trim().toLowerCase())

// ---------- Kiểm tra body theo Bean Validation ----------

/** Gom lỗi từng trường rồi ném 400 VALIDATION_FAILED kèm `errors`, như GlobalExceptionHandler. */
export class Validator {
  readonly errors: Record<string, string> = {}
  readonly body: Record<string, unknown>

  constructor(body: unknown) {
    if (body === null || typeof body !== 'object' || Array.isArray(body)) {
      throw badRequest('INVALID_REQUEST_BODY', 'Request body is missing or malformed')
    }
    this.body = body as Record<string, unknown>
  }

  fail(field: string, message: string) {
    this.errors[field] ??= message
  }

  string(field: string, options: { required?: boolean; max?: number; trim?: boolean } = {}): string | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (options.required) this.fail(field, `${field} is required`)
      return null
    }
    if (typeof raw !== 'string') throw badRequest('INVALID_REQUEST_BODY', `${field} has invalid type`)
    const value = options.trim === false ? raw : raw.trim()
    if (options.required && !value) this.fail(field, `${field} is required`)
    if (options.max !== undefined && value.length > options.max) this.fail(field, `${field} must be at most ${options.max} characters`)
    return value
  }

  bool(field: string, required = false): boolean | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (required) this.fail(field, `${field} is required`)
      return null
    }
    if (typeof raw !== 'boolean') throw badRequest('INVALID_REQUEST_BODY', `${field} has invalid type`)
    return raw
  }

  integer(field: string, options: { required?: boolean; min?: number } = {}): number | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (options.required) this.fail(field, `${field} is required`)
      return null
    }
    if (typeof raw !== 'number' || !Number.isInteger(raw)) throw badRequest('INVALID_REQUEST_BODY', `${field} has invalid type`)
    if (options.min !== undefined && raw < options.min) this.fail(field, `${field} must be >= ${options.min}`)
    return raw
  }

  date(field: string, required = false): string | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (required) this.fail(field, `${field} is required`)
      return null
    }
    if (!isIsoDate(raw)) throw badRequest('INVALID_REQUEST_BODY', `${field} must be YYYY-MM-DD`)
    return raw
  }

  yearMonth(field: string, required = false): string | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (required) this.fail(field, `${field} is required`)
      return null
    }
    if (!isYearMonth(raw)) throw badRequest('INVALID_REQUEST_BODY', `${field} must be YYYY-MM`)
    return raw
  }

  enumValue<T extends string>(field: string, values: readonly T[], required = false): T | null {
    const raw = this.body[field]
    if (raw === undefined || raw === null) {
      if (required) this.fail(field, `${field} is required`)
      return null
    }
    if (!values.includes(raw as T)) throw badRequest('INVALID_REQUEST_BODY', `${field} has invalid value`)
    return raw as T
  }

  done() {
    if (Object.keys(this.errors).length > 0) {
      throw new HttpError(400, 'VALIDATION_FAILED', 'Validation failed', { fieldErrors: this.errors })
    }
  }
}

// ---------- Middleware ----------

async function readBody(req: IncomingMessage): Promise<unknown> {
  const chunks: Buffer[] = []
  for await (const chunk of req) chunks.push(chunk as Buffer)
  const text = Buffer.concat(chunks).toString('utf8')
  if (!text) return undefined
  try {
    return JSON.parse(text)
  } catch {
    throw badRequest('INVALID_REQUEST_BODY', 'Malformed JSON')
  }
}

function send(res: ServerResponse, reply: Reply) {
  res.statusCode = reply.status
  for (const [name, value] of Object.entries(reply.headers ?? {})) res.setHeader(name, value)
  res.setHeader('X-BlueMoon-Mock', '1')
  if (reply.body === undefined) {
    res.end()
    return
  }
  res.setHeader('Content-Type', reply.status >= 400 ? 'application/problem+json' : 'application/json')
  res.end(JSON.stringify(reply.body))
}

function problem(error: HttpError) {
  return {
    type: 'about:blank',
    title: TITLES[error.status] ?? 'Error',
    status: error.status,
    detail: error.message,
    code: error.code,
    errorCode: error.errorCode,
    timestamp: new Date().toISOString(),
    ...(error.fieldErrors ? { errors: error.fieldErrors } : {}),
  }
}

export function createHandler(routes: readonly Route[], backendUrl: string) {
  return async (req: IncomingMessage, res: ServerResponse, next: () => void) => {
    const url = new URL(req.url ?? '/', 'http://mock.local')
    const method = req.method ?? 'GET'
    let matchedPath = false
    for (const route of routes) {
      const match = route.pattern.exec(url.pathname)
      if (!match) continue
      matchedPath = true
      if (route.method !== method) continue
      const authorization = req.headers.authorization
      try {
        const ctx: Ctx = {
          method,
          params: match.slice(1),
          query: url.searchParams,
          body: method === 'GET' || method === 'DELETE' ? undefined : await readBody(req),
          header: (name) => {
            const value = req.headers[name.toLowerCase()]
            return Array.isArray(value) ? value[0] : value
          },
          actor: () => resolveActor(backendUrl, authorization),
          backend: (path) => backendGet(backendUrl, authorization, path),
        }
        send(res, await route.handler(ctx))
      } catch (error) {
        if (error instanceof HttpError) {
          send(res, { status: error.status, body: problem(error) })
        } else {
          console.error('[mock]', error)
          send(res, { status: 500, body: { status: 500, title: 'Internal Server Error', code: 'INTERNAL_ERROR' } })
        }
      }
      return
    }
    if (matchedPath) {
      send(res, { status: 405, body: { status: 405, title: 'Method Not Allowed', code: 'METHOD_NOT_ALLOWED' } })
      return
    }
    next()
  }
}
