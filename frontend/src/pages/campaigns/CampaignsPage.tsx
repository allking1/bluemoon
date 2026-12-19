import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { CAMPAIGN_STATUSES, RESIDENT_CAMPAIGN_STATUSES, searchCampaigns, type Campaign, type CampaignStatus } from '../../api/contribution'
import { PAGE_SIZE } from '../../api/page'
import { useIsManager } from '../../auth/useRoles'
import { PeriodBadge, StatusBadge } from '../../components/Badge'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { periodState } from '../../lib/dates'
import { formatPeriod } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { CampaignContributeQrDialog } from './CampaignContributeQrDialog'
import { CampaignFormDialog } from './CampaignFormDialog'

type Filters = { code: string; name: string; status: CampaignStatus | ''; effectiveOn: string }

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
  const campaigns = useQuery(
    () =>
      searchCampaigns({
        campaignCode: filters.code.trim(),
        campaignName: filters.name.trim(),
        status: filters.status,
        effectiveOn: filters.effectiveOn,
        page,
        size: PAGE_SIZE,
      }),
    [filters, page],
  )

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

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
            options={statusOptions.map((value) => ({ value, label: t(`enum.CampaignStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <DateField label={t('campaigns.effectiveOn')} value={draft.effectiveOn} onChange={(effectiveOn) => setDraft({ ...draft, effectiveOn })} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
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
                      <th scope="col">{t('campaigns.code')}</th>
                      <th scope="col">{t('campaigns.name')}</th>
                      <th scope="col">{t('campaigns.period')}</th>
                      <th scope="col">{t('campaigns.status')}</th>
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
