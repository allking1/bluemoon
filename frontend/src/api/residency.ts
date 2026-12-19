// Contract: docs/api/residency.md. Ngày hiệu lực của hộ/cư trú được phép ở quá khứ hoặc tương lai.
import { apiRequest } from './client'
import { queryString, type Paged } from './page'
import type { UnitType } from './property'

export type HouseholdStatus = 'ACTIVE' | 'CLOSED'
export type MemberRole = 'HEAD' | 'MEMBER'
export type HouseholdChangeType = 'LEAVE' | 'HEAD_TRANSFER'
export type OccupancyChangeType = 'MOVE_IN' | 'TRANSFER' | 'LEAVE'

export type Household = {
  householdId: number
  householdCode: string
  status: HouseholdStatus
  headMembershipId: number | null
  headPersonId: number | null
  validFrom: string | null
  closedOn: string | null
  createdAt: string
}

export type Membership = {
  membershipId: number
  householdId: number
  personId: number
  role: MemberRole
  relationshipToHead: string | null
  validFrom: string
  validTo: string | null
  recordedAt: string
}

export type HouseholdChange = {
  changeId: number
  householdId: number
  type: HouseholdChangeType
  effectiveOn: string
  sourceMembershipId: number
  targetMembershipId: number | null
  sourcePersonId: number
  targetPersonId: number | null
  recordedByAccountId: number
  recordedAt: string
  cancelledByAccountId: number | null
  cancelledAt: string | null
}

export type Occupancy = {
  occupancyId: number
  householdId: number
  unitId: number
  validFrom: string
  validTo: string | null
  recordedByAccountId: number
  recordedAt: string
}

export type OccupancyChange = {
  changeId: number
  householdId: number
  type: OccupancyChangeType
  effectiveOn: string
  sourceOccupancyId: number | null
  targetOccupancyId: number | null
  recordedByAccountId: number
  recordedAt: string
  cancelledByAccountId: number | null
  cancelledAt: string | null
}

export type MyHouseholdMember = {
  membershipId: number
  personId: number
  fullName?: string | null
  role: MemberRole
  relationshipToHead?: string | null
  validFrom: string
  validTo?: string | null
}

export type MyHouseholdOccupancy = {
  occupancyId: number
  unitId: number
  unitCode: string
  unitType: UnitType
  validFrom: string
  validTo?: string | null
}

export type MyHousehold = {
  inHousehold: boolean
  household?: Household | null
  myMembershipId?: number | null
  myRole?: MemberRole | null
  members: MyHouseholdMember[]
  currentOccupancy?: MyHouseholdOccupancy | null
}

const base = (householdId: number) => `/households/${householdId}`

export async function searchHouseholds(params: {
  householdCode?: string
  status?: HouseholdStatus | ''
  page: number
  size: number
}): Promise<Paged<Household>> {
  return apiRequest(`/households${queryString(params)}`)
}

export const getHousehold = (id: number) => apiRequest<Household>(base(id))

export const getMyHousehold = () => apiRequest<MyHousehold>('/households/my')

export const createHousehold = (body: { householdCode: string; headPersonId: number; validFrom: string }) =>
  apiRequest<Household>('/households', { method: 'POST', json: body })

export const closeHousehold = (id: number, closedOn: string) =>
  apiRequest<Household>(`${base(id)}/close`, { method: 'POST', json: { closedOn } })

export async function listMemberships(id: number, page: number, size: number): Promise<Paged<Membership>> {
  return apiRequest(`${base(id)}/memberships${queryString({ page, size })}`)
}

export const addMember = (id: number, body: { personId: number; validFrom: string; relationshipToHead: string | null }) =>
  apiRequest<Membership>(`${base(id)}/memberships`, { method: 'POST', json: body })

export const leaveMember = (id: number, membershipId: number, validTo: string) =>
  apiRequest<Membership>(`${base(id)}/memberships/${membershipId}/leave`, { method: 'POST', json: { validTo } })

export const cancelLeave = (id: number, membershipId: number) =>
  apiRequest<HouseholdChange>(`${base(id)}/memberships/${membershipId}/leave/cancel`, { method: 'POST' })

export const transferHead = (id: number, body: { newHeadMembershipId: number; transferDate: string }) =>
  apiRequest<HouseholdChange>(`${base(id)}/head-transfers`, { method: 'POST', json: body })

export async function listHouseholdChanges(id: number, page: number, size: number): Promise<Paged<HouseholdChange>> {
  return apiRequest(`${base(id)}/changes${queryString({ page, size })}`)
}

export const cancelHouseholdChange = (id: number, changeId: number) =>
  apiRequest<HouseholdChange>(`${base(id)}/changes/${changeId}/cancel`, { method: 'POST' })

export async function listHouseholdOccupancies(
  id: number,
  params: { effectiveOn?: string; page: number; size: number },
): Promise<Paged<Occupancy>> {
  return apiRequest(`${base(id)}/occupancies${queryString(params)}`)
}

export const moveIn = (id: number, body: { unitId: number; validFrom: string }) =>
  apiRequest<Occupancy>(`${base(id)}/occupancies`, { method: 'POST', json: body })

export const transferOccupancy = (id: number, body: { unitId: number; transferDate: string }) =>
  apiRequest<Occupancy>(`${base(id)}/occupancies/transfer`, { method: 'POST', json: body })

export const leaveOccupancy = (id: number, occupancyId: number, validTo: string) =>
  apiRequest<Occupancy>(`${base(id)}/occupancies/${occupancyId}/leave`, { method: 'POST', json: { validTo } })

export async function listOccupancyChanges(id: number, page: number, size: number): Promise<Paged<OccupancyChange>> {
  return apiRequest(`${base(id)}/occupancy-changes${queryString({ page, size })}`)
}

export const cancelOccupancyChange = (id: number, changeId: number) =>
  apiRequest<OccupancyChange>(`${base(id)}/occupancy-changes/${changeId}/cancel`, { method: 'POST' })

export async function listUnitOccupancies(
  unitId: number,
  params: { effectiveOn?: string; page: number; size: number },
): Promise<Paged<Occupancy>> {
  return apiRequest(`/units/${unitId}/occupancies${queryString(params)}`)
}
