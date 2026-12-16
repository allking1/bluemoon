import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { CAMPAIGN_STATUSES, searchCampaigns, type CampaignStatus } from '../../api/contribution'
import { PAGE_SIZE } from '../../api/page'
import { useIsManager } from '../../auth/useRoles'
import { StatusBadge } from '../../components/Badge'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatPeriod } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { CampaignFormDialog } from './CampaignFormDialog'

type Filters = { code: string; name: string; status: CampaignStatus | ''; effectiveOn: string }

/** Đợt đóng góp tự nguyện (BM-015): hộ chưa đóng không phát sinh công nợ (L-12). */
export function CampaignsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.campaigns')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ code: '', name: '', status: '', effectiveOn: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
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
        title={t('nav.campaigns')}
        description={t('campaigns.description')}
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
            options={CAMPAIGN_STATUSES.map((value) => ({ value, label: t(`enum.CampaignStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <DateField label={t('campaigns.effectiveOn')} value={draft.effectiveOn} onChange={(effectiveOn) => setDraft({ ...draft, effectiveOn })} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={campaigns} isEmpty={(data) => data.items.length === 0} empty={t('campaigns.empty')}>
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
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((campaign) => (
                      <tr key={campaign.campaignId}>
                        <th scope="row">
                          <Link to={`/campaigns/${campaign.campaignId}`} style={{ textDecoration: 'none' }}>
                            {campaign.campaignCode}
                          </Link>
                        </th>
                        <td>{campaign.campaignName}</td>
                        <td className="bm-tabular">{formatPeriod(campaign.startsOn, campaign.endsOn)}</td>
                        <td>
                          <StatusBadge status={campaign.status} label={t(`enum.CampaignStatus.${campaign.status}`)} />
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination data={data} onPage={setPage} />
            </>
          )}
        </QueryContent>
      </section>
      {creating && <CampaignFormDialog onClose={() => setCreating(false)} onSaved={(campaign) => navigate(`/campaigns/${campaign.campaignId}`)} />}
    </div>
  )
}
