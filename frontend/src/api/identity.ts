// Contract: docs/api/identity.md mục 2.2, 2.5–2.7, 3, 4, 5.
import type { AccountStatus, AuthUser, RoleCode } from './auth'
import { apiRequest } from './client'
import { queryString, type Paged } from './page'

export type Gender = 'MALE' | 'FEMALE' | 'OTHER' | 'UNSPECIFIED'
export type VerificationStatus = 'PENDING' | 'APPROVED' | 'REJECTED'

export type PersonSummary = {
  personId: number
  fullName: string
  identityNumber: string | null
  phoneNumber: string | null
  email: string | null
}

export type UserProfile = {
  accountId: number
  username: string
  status: AccountStatus
  roles: RoleCode[]
  person: PersonSummary | null
  createdAt: string
}

export type Person = {
  id: number
  fullName: string
  dateOfBirth: string | null
  gender: Gender | null
  identityNumber: string | null
  phoneNumber: string | null
  email: string | null
  version: number
  createdAt: string
}

export type PersonInput = Omit<Person, 'id' | 'version' | 'createdAt'>

export type VerificationRequest = {
  requestId: number
  accountId: number
  username: string
  claimedFullName: string
  claimedUnitCode: string | null
  status: VerificationStatus
  matchedPerson: PersonSummary | null
  evidenceRef: string | null
  reviewReason: string | null
  submittedAt: string
  reviewedAt: string | null
  reviewedByAccountId: number | null
}

export type RegisterInput = { username: string; password: string; claimedFullName: string; claimedUnitCode: string | null }

export const register = (input: RegisterInput) =>
  apiRequest<AuthUser>('/auth/register', { method: 'POST', json: input })

export const getMe = () => apiRequest<UserProfile>('/auth/me')

export const changePassword = (currentPassword: string, newPassword: string) =>
  apiRequest<unknown>('/auth/change-password', { method: 'POST', json: { currentPassword, newPassword } })

export const logoutAll = () => apiRequest<unknown>('/auth/logout-all', { method: 'POST' })

export const myVerificationRequests = () => apiRequest<VerificationRequest[]>('/verification-requests/my')

export const submitVerification = (claimedFullName: string, claimedUnitCode: string | null) =>
  apiRequest<VerificationRequest>('/verification-requests', { method: 'POST', json: { claimedFullName, claimedUnitCode } })

export async function pendingVerifications(page: number, size: number): Promise<Paged<VerificationRequest>> {
  return apiRequest(`/verification-requests/pending${queryString({ page, size })}`)
}

export const approveVerification = (
  requestId: number,
  body: { matchedPersonId: number; evidenceRef: string; reviewReason: string },
) => apiRequest<VerificationRequest>(`/verification-requests/${requestId}/approve`, { method: 'POST', json: body })

export const rejectVerification = (requestId: number, body: { reviewReason: string; evidenceRef: string | null }) =>
  apiRequest<VerificationRequest>(`/verification-requests/${requestId}/reject`, { method: 'POST', json: body })

export async function searchPersons(params: {
  fullName?: string
  identityNumber?: string
  page: number
  size: number
}): Promise<Paged<Person>> {
  return apiRequest(`/persons${queryString(params)}`)
}

export const getPerson = (id: number) => apiRequest<Person>(`/persons/${id}`)

export const createPerson = (input: PersonInput) => apiRequest<Person>('/persons', { method: 'POST', json: input })

export const updatePerson = (id: number, input: PersonInput & { version: number }) =>
  apiRequest<Person>(`/persons/${id}`, { method: 'PUT', json: input })

export async function searchAccounts(params: {
  username?: string
  status?: AccountStatus | ''
  role?: RoleCode | ''
  page: number
  size: number
}): Promise<Paged<UserProfile>> {
  return apiRequest(`/admin/accounts${queryString(params)}`)
}

export const getAccount = (accountId: number) => apiRequest<UserProfile>(`/admin/accounts/${accountId}`)

export const assignRole = (accountId: number, roleCode: RoleCode) =>
  apiRequest<UserProfile>(`/admin/accounts/${accountId}/roles`, { method: 'POST', json: { roleCode } })

export const removeRole = (accountId: number, roleCode: RoleCode) =>
  apiRequest<UserProfile>(`/admin/accounts/${accountId}/roles/${roleCode}`, { method: 'DELETE' })

export const disableAccount = (accountId: number, reason: string | null) =>
  apiRequest<UserProfile>(`/admin/accounts/${accountId}/disable${queryString({ reason })}`, { method: 'POST' })

export const enableAccount = (accountId: number) =>
  apiRequest<UserProfile>(`/admin/accounts/${accountId}/enable`, { method: 'POST' })
