export class ApiError extends Error {
  readonly status: number
  readonly code?: string
  readonly errors?: Record<string, string>

  constructor(status: number, message: string, code?: string, errors?: Record<string, string>) {
    super(message)
    this.name = 'ApiError'
    this.status = status
    this.code = code
    this.errors = errors
  }
}

let unauthorizedHandler: (() => void) | null = null

export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE'
  body?: unknown
  skipUnauthorizedRedirect?: boolean
}

export async function apiRequest<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, skipUnauthorizedRedirect = false } = options

  const headers: Record<string, string> = {
    Accept: 'application/json',
    'X-Requested-With': 'KeshierDashboard',
  }

  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
  }

  const response = await fetch(path, {
    method,
    headers,
    credentials: 'include',
    body: body !== undefined ? JSON.stringify(body) : undefined,
  })

  if (response.status === 401 && !skipUnauthorizedRedirect && unauthorizedHandler) {
    unauthorizedHandler()
  }

  if (!response.ok) {
    let message = `Request failed (${response.status})`
    let code: string | undefined
    let errors: Record<string, string> | undefined
    try {
      const problem = await response.json()
      message = problem.detail || problem.title || message
      code = problem.code
      errors = problem.errors
    } catch {
      // non-JSON error body
    }
    throw new ApiError(response.status, message, code, errors)
  }

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  if (!text) return undefined as T
  return JSON.parse(text) as T
}
