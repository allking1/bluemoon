// Contract: docs/api/contribution.md (BM-015). Khoảng hiệu lực của đợt là [startsOn, endsOn).
import { apiRequest } from './client'
import { queryString, type Paged } from './page'

export type CampaignStatus = 'DRAFT' | 'OPEN' | 'CLOSED'
export const CAMPAIGN_STATUSES: readonly CampaignStatus[] = ['DRAFT', 'OPEN', 'CLOSED']
export const RESIDENT_CAMPAIGN_STATUSES: readonly CampaignStatus[] = ['OPEN', 'CLOSED']

export type Campaign = {
  campaignId: number
  campaignCode: string
  campaignName: string
  description: string | null
  startsOn: string
  endsOn: string | null
  status: CampaignStatus
  createdByAccountId: number | null
  createdAt: string
  openedByAccountId: number | null
  openedAt: string | null
  closedByAccountId: number | null
  closedAt: string | null
  version: number
}

export type CampaignInput = Pick<Campaign, 'campaignCode' | 'campaignName' | 'description' | 'startsOn' | 'endsOn'>

export function searchCampaigns(params: {
  campaignCode?: string
  campaignName?: string
  status?: CampaignStatus | ''
  effectiveOn?: string
  page: number
  size: number
}): Promise<Paged<Campaign>> {
  return apiRequest(`/contribution-campaigns${queryString(params)}`)
}

export const getCampaign = (id: number) => apiRequest<Campaign>(`/contribution-campaigns/${id}`)

export const createCampaign = (input: CampaignInput) =>
  apiRequest<Campaign>('/contribution-campaigns', { method: 'POST', json: input })

export const updateCampaign = (id: number, input: CampaignInput & { version: number }) =>
  apiRequest<Campaign>(`/contribution-campaigns/${id}`, { method: 'PUT', json: input })

export const openCampaign = (id: number) => apiRequest<Campaign>(`/contribution-campaigns/${id}/open`, { method: 'POST' })

export const closeCampaign = (id: number) => apiRequest<Campaign>(`/contribution-campaigns/${id}/close`, { method: 'POST' })
