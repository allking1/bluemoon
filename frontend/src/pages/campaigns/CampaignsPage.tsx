import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { CAMPAIGN_STATUSES, RESIDENT_CAMPAIGN_STATUSES, searchCampaigns, type Campaign, type CampaignStatus } from '../../api/contribution'
import { useIsManager } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { PeriodBadge, StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { periodState } from '../../lib/dates'
import { formatPeriod } from '../../lib/format'
import {
  compareDate,
  compareRank,
  compareText,
  matchesDateRange,
  matchesOptions,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { CampaignContributeQrDialog } from './CampaignContributeQrDialog'
import { CampaignFormDialog } from './CampaignFormDialog'

type Filters = { code: string; name: string; status: CampaignStatus | ''; effectiveOn: string }

const CAMPAIGN_COMPARATORS = {
  campaignCode: (a: Campaign, b: Campaign) => compareText(a.campaignCode, b.campaignCode),
  campaignName: (a: Campaign, b: Campaign) => compareText(a.campaignName, b.campaignName),
  startsOn: (a: Campaign, b: Campaign) => compareDate(a.startsOn, b.startsOn),
  status: (a: Campaign, b: Campaign) => compareRank(CAMPAIGN_STATUSES)(a.status, b.status),
}

/** Đợt đóng góp tự nguyện (BM-015): hộ chưa đóng không phát sinh công nợ (L-12). */
export function CampaignsPage({ view = 'staff' }: { view?: 'staff' | 'resident' }) {
  const { t } = useTranslation()
  const isResidentView = view === 'resident'
  usePageTitle(isResidentView ? 'nav.myCampaigns' : 'nav.campaigns')
  const manager = useIsManager()
  const canWrite = !isResidentView && manager
  const statusOptions = isResidentView ? RESIDENT_CAMPAIGN_STATUSES : CAMPAIGN_STATUSES
  const linkBase = isResidentView ? '/my-campaigns' : '/campaigns'
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ code: '', name: '', status: '', effectiveOn: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const [contributing, setContributing] = useState<Campaign | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [statusMulti, setStatusMulti] = useState<string[]>([])
  const [periodRange, setPeriodRange] = useState<DateRange>({ from: '', to: '' })

  const hasClientFilter = Boolean(statusMulti.length > 1 || periodRange.from || periodRange.to)
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as CampaignStatus) : statusMulti.length > 1 ? '' : filters.status

  const campaigns = useHybridPagedTable<Campaign>({
    fetchPage: (p, size) =>
      searchCampaigns({
        campaignCode: filters.code.trim(),
        campaignName: filters.name.trim(),
        status: serverStatus,
        effectiveOn: filters.effectiveOn,
        page: p,
        size,
      }),
    deps: [filters.code, filters.name, serverStatus, filters.effectiveOn, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([statusMulti, periodRange]),
    clientFilter: (c) => matchesOptions(c.status, statusMulti) && matchesDateRange(c.startsOn, periodRange),
    comparators: CAMPAIGN_COMPARATORS,
  })

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setStatusMulti(draft.status ? [draft.status] : [])
  }

  function updateCode(code: string) {
    setPage(0)
    setDraft((d) => ({ ...d, code }))
    setFilters((f) => ({ ...f, code }))
  }

  function updateName(name: string) {
    setPage(0)
    setDraft((d) => ({ ...d, name }))
    setFilters((f) => ({ ...f, name }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as CampaignStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ code: '', name: '', status: '', effectiveOn: '' })
    setFilters({ code: '', name: '', status: '', effectiveOn: '' })
    setStatusMulti([])
    setPeriodRange({ from: '', to: '' })
  }

  const statusFilterOptions = statusOptions.map((value) => ({ value, label: t(`enum.CampaignStatus.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.code.trim()) list.push({ id: 'code', label: `${t('campaigns.code')}: ${filters.code.trim()}`, onRemove: () => updateCode('') })
    if (filters.name.trim()) list.push({ id: 'name', label: `${t('campaigns.name')}: ${filters.name.trim()}`, onRemove: () => updateName('') })
    if (periodRange.from || periodRange.to) list.push({ id: 'period', label: `${t('campaigns.period')}: ${periodRange.from || '…'} – ${periodRange.to || '…'}`, onRemove: () => { setPage(0); setPeriodRange({ from: '', to: '' }) } })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('campaigns.status')}: ${statusMulti.map((v) => t(`enum.CampaignStatus.${v as CampaignStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (sort) {
      const colLabel: Record<string, string> = {
        campaignCode: t('campaigns.code'),
        campaignName: t('campaigns.name'),
        startsOn: t('campaigns.period'),
        status: t('campaigns.status'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, periodRange, statusMulti, sort, t])

  return (
    <div>
      <PageHeader
        title={t(isResidentView ? 'myCampaigns.title' : 'nav.campaigns')}
        description={t(isResidentView ? 'myCampaigns.description' : 'campaigns.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setCreating(true)}>
              {t('campaigns.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={apply} role="search">
          <TextField label={t('campaigns.code')} value={draft.code} onChange={(code) => setDraft({ ...draft, code })} />
          <TextField label={t('campaigns.name')} value={draft.name} onChange={(name) => setDraft({ ...draft, name })} />
          <SelectField<CampaignStatus>
            label={t('campaigns.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={statusFilterOptions}
            placeholder={t('form.all')}
          />
          <DateField label={t('campaigns.effectiveOn')} value={draft.effectiveOn} onChange={(effectiveOn) => setDraft({ ...draft, effectiveOn })} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent
          query={campaigns}
          isEmpty={(data) => data.items.length === 0}
          empty={t(isResidentView ? 'myCampaigns.empty' : 'campaigns.empty')}
        >
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 720 }}>
                  <caption>{t('campaigns.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('campaigns.code')}
                        columnKey="campaignCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.code, onChange: updateCode }}
                      />
                      <ColumnHeader
                        label={t('campaigns.name')}
                        columnKey="campaignName"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.name, onChange: updateName }}
                      />
                      <ColumnHeader
                        label={t('campaigns.period')}
                        columnKey="startsOn"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: periodRange.from, to: periodRange.to, onChange: (from, to) => { setPage(0); setPeriodRange({ from, to }) } }}
                      />
                      <ColumnHeader
                        label={t('campaigns.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusFilterOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                      {isResidentView && (
                        <th scope="col" className="bm-nowrap" style={{ textAlign: 'center' }}>
                          {t('common.actions')}
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((campaign) => {
                      const receiving = campaign.status === 'OPEN'
                        && periodState(campaign.startsOn, campaign.endsOn ?? null) === 'current'
                      return (
                        <tr key={campaign.campaignId}>
                          <th scope="row">
                            <Link to={`${linkBase}/${campaign.campaignId}`} style={{ textDecoration: 'none' }}>
                              {campaign.campaignCode}
                            </Link>
                          </th>
                          <td>{campaign.campaignName}</td>
                          <td className="bm-tabular">{formatPeriod(campaign.startsOn, campaign.endsOn ?? null)}</td>
                          <td>
                            {isResidentView && campaign.status === 'OPEN'
                              ? <PeriodBadge validFrom={campaign.startsOn} validTo={campaign.endsOn ?? null} />
                              : <StatusBadge status={campaign.status} label={t(`enum.CampaignStatus.${campaign.status}`)} />}
                          </td>
                          {isResidentView && (
                            <td className="bm-nowrap" style={{ textAlign: 'center' }}>
                              {receiving && (
                                <button
                                  type="button"
                                  className="bm-btn bm-btn--primary bm-btn--small"
                                  onClick={() => setContributing(campaign)}
                                >
                                  {t('paymentRequests.contributeNow')}
                                </button>
                              )}
                            </td>
                          )}
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setPage} />
            </>
          )}
        </QueryContent>
        {isResidentView && (
          <div className="bm-card__body">
            <p className="bm-hint">{t('myCampaigns.voluntaryHint')}</p>
          </div>
        )}
      </section>
      {creating && <CampaignFormDialog onClose={() => setCreating(false)} onSaved={(campaign) => navigate(`/campaigns/${campaign.campaignId}`)} />}
      {contributing && <CampaignContributeQrDialog campaign={contributing} onClose={() => setContributing(null)} />}
    </div>
  )
}
