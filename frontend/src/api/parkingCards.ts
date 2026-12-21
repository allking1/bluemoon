import { apiRequest } from './client'
import { queryString, type Paged } from './page'

export const VEHICLE_TYPES = ['MOTORBIKE', 'CAR'] as const
export const PARKING_STATUSES = ['PENDING', 'ACTIVE', 'SUSPENDED', 'REJECTED', 'REVOKED', 'CANCELLED'] as const
export type VehicleType = typeof VEHICLE_TYPES[number]
export type ParkingStatus = typeof PARKING_STATUSES[number]

export type ParkingCard = {
  cardId: number
  householdId: number
  requestedByAccountId: number
  vehicleType: VehicleType
  licensePlate: string
  vehicleDescription: string | null
  cardNumber: string | null
  status: ParkingStatus
  validFrom: string | null
  validTo: string | null
  reviewReason: string | null
  revokeReason: string | null
}

type VehicleInput = { vehicleType: VehicleType; licensePlate: string; vehicleDescription: string | null }
type CardInput = { cardNumber: string; validFrom: string | null }
type AccessChange = {
  changeId: number
  suspended: boolean
  actorAccountId: number
  actorFullName?: string | null
  recordedAt: string
  reason: string
}

const base = '/parking-cards'

export function listParkingCards(filters: {
  page: number
  size: number
  householdId?: number
  status?: ParkingStatus | ''
  vehicleType?: VehicleType | ''
  statuses?: readonly ParkingStatus[]
  vehicleTypes?: readonly VehicleType[]
  validFromFrom?: string
  validFromTo?: string
  licensePlate?: string
  cardNumber?: string
}) {
  const { statuses, vehicleTypes, ...params } = filters
  return apiRequest<Paged<ParkingCard>>(`${base}${queryString({
    ...params,
    statuses: statuses?.join(','),
    vehicleTypes: vehicleTypes?.join(','),
  })}`)
}

export const listMyParkingCards = (page: number, size: number) =>
  apiRequest<Paged<ParkingCard>>(`${base}/my${queryString({ page, size })}`)

export const requestParkingCard = (json: VehicleInput) =>
  apiRequest<ParkingCard>(`${base}/requests`, { method: 'POST', json })

export const issueParkingCard = (householdId: number, json: VehicleInput & CardInput) =>
  apiRequest<ParkingCard>(`/households/${householdId}/parking-cards`, { method: 'POST', json })

export const cancelParkingCard = (id: number) =>
  apiRequest<ParkingCard>(`${base}/${id}/cancel`, { method: 'POST' })

export const approveParkingCard = (id: number, json: CardInput & { reviewReason: string | null }) =>
  apiRequest<ParkingCard>(`${base}/${id}/approve`, { method: 'POST', json })

export const rejectParkingCard = (id: number, reason: string) =>
  apiRequest<ParkingCard>(`${base}/${id}/reject`, { method: 'POST', json: { reason } })

export const revokeParkingCard = (id: number, reason: string, validTo: string | null) =>
  apiRequest<ParkingCard>(`${base}/${id}/revoke`, { method: 'POST', json: { reason, validTo } })

export const changeParkingCardAccess = (id: number, action: 'suspend' | 'resume', reason: string) =>
  apiRequest<void>(`${base}/${id}/${action}`, { method: 'POST', json: { reason } })

export const listParkingCardAccessHistory = (id: number, page: number, size: number) =>
  apiRequest<Paged<AccessChange>>(`${base}/${id}/access-history${queryString({ page, size })}`)
