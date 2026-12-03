import { apiRequest } from '@/shared/api/httpClient'

export interface AdminIdentity {
  email: string
  role: string
  authMethod: string
}

export interface LoginResponse {
  email: string
  role: string
  expiresAt: string
}

export interface AuthStatusResponse {
  dashboardEnabled: boolean
}

export function fetchAuthStatus(): Promise<AuthStatusResponse> {
  return apiRequest<AuthStatusResponse>('/v1/admin/auth/status', {
    skipUnauthorizedRedirect: true,
  })
}

export function fetchAdminMe(): Promise<AdminIdentity> {
  return apiRequest<AdminIdentity>('/v1/admin/auth/me', {
    skipUnauthorizedRedirect: true,
  })
}

export function loginAdmin(email: string, password: string): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/v1/admin/auth/login', {
    method: 'POST',
    body: { email, password },
    skipUnauthorizedRedirect: true,
  })
}

export function logoutAdmin(): Promise<void> {
  return apiRequest<void>('/v1/admin/auth/logout', {
    method: 'POST',
    skipUnauthorizedRedirect: true,
  })
}
