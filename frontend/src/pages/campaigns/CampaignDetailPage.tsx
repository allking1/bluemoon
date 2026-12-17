import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { closeCampaign, getCampaign, openCampaign, type Campaign } from '../../api/contribution'
import { useIsAccountant, useIsManager } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { todayIso } from '../../lib/dates'
import { formatDateTime, formatPeriod } from '../../lib/format'
import { campaignLookup } from '../../lib/lookups'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { NotFoundContent } from '../NotFoundPage'
import { RecordPaymentDialog } from '../payments/RecordPaymentDialog'
import { CampaignFormDialog } from './CampaignFormDialog'

export function CampaignDetailPage() {
  const { campaignId } = useParams()
  const id = Number(campaignId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <CampaignDetail key={id} id={id} />
}

/** Vòng đời một chiều DRAFT → OPEN → CLOSED (BM-015). Ghi nhận tiền chỉ khi đợt OPEN và ngày nhận trong [startsOn, endsOn). */
function CampaignDetail({ id }: { id: number }) {
  const { t } = useTranslation()
  usePageTitle('campaigns.detailTitle')
  const isManager = useIsManager()
  const isAccountant = useIsAccountant()
  const navigate = useNavigate()
  const [dialog, setDialog] = useState<'edit' | 'open' | 'close' | 'record' | null>(null)
  const campaign = useQuery(() => getCampaign(id), [id])
  const reload = () => {
    campaignLookup.invalidate(id)
    campaign.reload()
  }

  return (
    <QueryContent query={campaign}>
      {(data) => {
        const ended = data.endsOn !== null && data.endsOn <= todayIso()
        return (
          <div className="bm-stack" style={{ gap: 20 }}>
            <PageHeader
              breadcrumb={
                <>
                  <Link to="/campaigns">{t('nav.campaigns')}</Link> › {data.campaignCode}
                </>
              }
              title={
                <span className="bm-row" style={{ gap: 12 }}>
                  {data.campaignName}
                  <StatusBadge status={data.status} label={t(`enum.CampaignStatus.${data.status}`)} />
                </span>
              }
              actions={
                <>
                  {isManager && data.status === 'DRAFT' && (
                    <>
                      <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('edit')}>
                        {t('common.edit')}
                      </button>
                      <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('open')} disabled={ended}>
                        {t('campaigns.open')}
                      </button>
                    </>
                  )}
                  {isManager && data.status === 'OPEN' && (
                    <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('close')}>
                      {t('campaigns.close')}
                    </button>
                  )}
                  {isAccountant && data.status === 'OPEN' && (
                    <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('record')}>
                      {t('campaigns.recordContribution')}
                    </button>
                  )}
                </>
              }
            />
            {isManager && data.status === 'DRAFT' && ended && <Alert tone="warning">{t('campaigns.endedCannotOpen')}</Alert>}
            <section className="bm-card" aria-labelledby="campaign-info">
              <div className="bm-card__header">
                <h2 id="campaign-info" className="bm-card__title">
                  {t('campaigns.info')}
                </h2>
              </div>
              <dl className="bm-dl bm-card__body">
                <div>
                  <dt>{t('campaigns.code')}</dt>
                  <dd>{data.campaignCode}</dd>
                </div>
                <div>
                  <dt>{t('campaigns.period')}</dt>
                  <dd className="bm-tabular">{formatPeriod(data.startsOn, data.endsOn)}</dd>
                </div>
                <div>
                  <dt>{t('common.createdAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.createdAt)}</dd>
                </div>
                <div>
                  <dt>{t('campaigns.openedAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.openedAt)}</dd>
                </div>
                <div>
                  <dt>{t('campaigns.closedAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.closedAt)}</dd>
                </div>
              </dl>
              <div className="bm-card__body bm-stack" style={{ paddingTop: 0 }}>
                {data.description && <p className="bm-pre">{data.description}</p>}
                <p className="bm-hint">{t('campaigns.voluntaryNote')}</p>
              </div>
            </section>
            <Alert tone="info">{t('campaigns.totalsPending')}</Alert>

            {dialog === 'edit' && <CampaignFormDialog campaign={data} onClose={() => setDialog(null)} onSaved={reload} />}
            {dialog === 'open' && <TransitionDialog campaign={data} kind="open" onClose={() => setDialog(null)} onDone={reload} />}
            {dialog === 'close' && <TransitionDialog campaign={data} kind="close" onClose={() => setDialog(null)} onDone={reload} />}
            {dialog === 'record' && (
              <RecordPaymentDialog
                prefill={{ kind: 'campaign', campaign: data }}
                onClose={() => setDialog(null)}
                onSaved={(payment) => navigate(`/payments/${payment.id}`)}
              />
            )}
          </div>
        )
      }}
    </QueryContent>
  )
}

function TransitionDialog({ campaign, kind, onClose, onDone }: { campaign: Campaign; kind: 'open' | 'close'; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  return (
    <FormDialog
      title={kind === 'open' ? t('campaigns.openTitle', { code: campaign.campaignCode }) : t('campaigns.closeTitle', { code: campaign.campaignCode })}
      submitLabel={kind === 'open' ? t('campaigns.open') : t('campaigns.close')}
      tone={kind === 'close' ? 'danger' : 'primary'}
      onClose={onClose}
      onDone={onDone}
      onSubmit={async () => {
        await (kind === 'open' ? openCampaign(campaign.campaignId) : closeCampaign(campaign.campaignId))
      }}
    >
      <p>{kind === 'open' ? t('campaigns.openEffect') : t('campaigns.closeEffect')}</p>
    </FormDialog>
  )
}
