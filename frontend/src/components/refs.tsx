// Hiển thị tên/mã thay cho ID trả về từ API (personId, unitId, householdId).
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { useCanReadPersons } from '../auth/useRoles'
import { campaignLookup, householdLookup, personLookup, unitLookup } from '../lib/lookups'
import { useQuery } from '../lib/useQuery'

export function PersonName({ id }: { id: number }) {
  const canRead = useCanReadPersons()
  const query = useQuery(() => (canRead ? personLookup.get(id) : Promise.resolve(null)), [id, canRead])
  const name = query.data?.fullName
  return (
    <span>
      {name && <>{name} </>}
      <span className={name ? 'bm-muted bm-tabular' : 'bm-tabular'}>#{id}</span>
    </span>
  )
}

export function UnitRef({ id }: { id: number }) {
  const { t } = useTranslation()
  const query = useQuery(() => unitLookup.get(id), [id])
  return <Link to={`/units/${id}`}>{query.data?.unitCode ?? t('units.unitNumber', { id })}</Link>
}

export function HouseholdRef({ id, fallback }: { id: number; fallback?: string }) {
  const { t } = useTranslation()
  const query = useQuery(() => householdLookup.get(id), [id])
  return <Link to={`/households/${id}`}>{query.data?.householdCode ?? fallback ?? t('households.householdNumber', { id })}</Link>
}

export function CampaignRef({ id }: { id: number }) {
  const { t } = useTranslation()
  const query = useQuery(() => campaignLookup.get(id), [id])
  return <Link to={`/campaigns/${id}`}>{query.data?.campaignCode ?? t('campaigns.campaignNumber', { id })}</Link>
}
