// Contract: docs/api/property.md. Ngày dạng YYYY-MM-DD; sở hữu và chịu phí không nhận ngày tương lai.
import { apiRequest } from './client'
import { queryString, type Paged } from './page'

export type UnitType = 'APARTMENT' | 'PENTHOUSE' | 'KIOSK'
export const UNIT_TYPES: readonly UnitType[] = ['APARTMENT', 'PENTHOUSE', 'KIOSK']
export type UnitStatus = 'DRAFT' | 'ACTIVE'
export type ResponsibilityType = 'OWNER' | 'BUILDING_TENANT'

export type Unit = {
  id: number
  unitCode: string
  floorNumber: number
  unitType: UnitType
  billableAreaM2: number | null
  status: UnitStatus
  activatedAt: string | null
  createdAt: string
  version: number
}

/**
 * Số thập phân (diện tích, tỷ lệ) gửi dạng chuỗi đúng như người dùng nhập, vd "75.50".
 * Backend đọc thẳng vào BigDecimal; gửi số JS có thể dính sai số dấu phẩy động và bị từ chối.
 */
export type DecimalString = string

export type UnitInput = { unitCode: string; floorNumber: number; unitType: UnitType; billableAreaM2: DecimalString | null }

export type Ownership = {
  id: number
  unitId: number
  ownerPersonId: number
  sharePercentage: number | null
  validFrom: string
  validTo: string | null
  recordedAt: string
  closedByAccountId: number | null
  closedAt: string | null
}

export type BillingResponsibility = {
  id: number
  unitId: number
  responsiblePersonId: number
  responsibilityType: ResponsibilityType
  ownershipId: number | null
  validFrom: string
  validTo: string | null
  evidenceRef: string | null
  recordedAt: string
  closedByAccountId: number | null
  closedAt: string | null
}

export async function searchUnits(params: {
  unitCode?: string
  floorNumber?: number | null
  unitType?: UnitType | ''
  status?: UnitStatus | ''
  page: number
  size: number
}): Promise<Paged<Unit>> {
  return apiRequest(`/units${queryString(params)}`)
}

export const getUnit = (id: number) => apiRequest<Unit>(`/units/${id}`)
export const createUnit = (input: UnitInput) => apiRequest<Unit>('/units', { method: 'POST', json: input })
export const updateUnit = (id: number, input: UnitInput & { version: number }) =>
  apiRequest<Unit>(`/units/${id}`, { method: 'PUT', json: input })
export const activateUnit = (id: number) => apiRequest<Unit>(`/units/${id}/activate`, { method: 'POST' })
export const deleteUnit = (id: number) => apiRequest<void>(`/units/${id}`, { method: 'DELETE' })

export const listOwnerships = (unitId: number, effectiveOn?: string) =>
  apiRequest<Ownership[]>(`/units/${unitId}/ownerships${queryString({ effectiveOn })}`)

export const recordOwnership = (
  unitId: number,
  body: { ownerPersonId: number; sharePercentage: DecimalString | null; validFrom: string; validTo: string | null },
) => apiRequest<Ownership>(`/units/${unitId}/ownerships`, { method: 'POST', json: body })

export const closeOwnership = (unitId: number, ownershipId: number, validTo: string) =>
  apiRequest<Ownership>(`/units/${unitId}/ownerships/${ownershipId}/close`, { method: 'POST', json: { validTo } })

export type TransferOwnershipInput = {
  transferDate: string
  newOwners: { ownerPersonId: number; sharePercentage: DecimalString | null }[]
  billingResponsiblePersonId: number | null
  billingEvidenceRef: string | null
}

export const transferOwnership = (unitId: number, body: TransferOwnershipInput) =>
  apiRequest<Ownership[]>(`/units/${unitId}/ownerships/transfer`, { method: 'POST', json: body })

export const listBillingResponsibilities = (unitId: number, effectiveOn?: string) =>
  apiRequest<BillingResponsibility[]>(`/units/${unitId}/billing-responsibilities${queryString({ effectiveOn })}`)

export type AssignBillingInput = {
  responsiblePersonId: number
  responsibilityType: ResponsibilityType
  ownershipId: number | null
  validFrom: string
  validTo: string | null
  evidenceRef: string | null
}

export const assignBillingResponsibility = (unitId: number, body: AssignBillingInput) =>
  apiRequest<BillingResponsibility>(`/units/${unitId}/billing-responsibilities`, { method: 'POST', json: body })

export const closeBillingResponsibility = (unitId: number, responsibilityId: number, validTo: string) =>
  apiRequest<BillingResponsibility>(`/units/${unitId}/billing-responsibilities/${responsibilityId}/close`, {
    method: 'POST',
    json: { validTo },
  })

export type MyUnitRelation = 'OWNER' | 'BILLING_RESPONSIBLE' | 'RESIDENT'

export type MyUnitOwner = {
  ownerPersonId: number
  ownerFullName: string
  sharePercentage: number | null
  validFrom: string
  validTo: string | null
}

export type MyUnit = {
  id: number
  unitCode: string
  floorNumber: number
  unitType: UnitType
  billableAreaM2: number | null
  status: UnitStatus
  activatedAt: string | null
  relations: MyUnitRelation[]
  isBillingResponsible: boolean
  canViewOwners: boolean
  owners: MyUnitOwner[] | null
}

export const listMyUnits = () => apiRequest<MyUnit[]>('/units/my')
export const getMyUnit = (unitId: number) => apiRequest<MyUnit>(`/units/my/${unitId}`)
