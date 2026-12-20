import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { listMyPaymentRequests, searchPaymentRequests, type PaymentRequest } from '../../api/collection'
import { PAGE_SIZE } from '../../api/page'
import { Link, useNavigate, useParams } from 'react-router'
import { closeCampaign, getCampaign, openCampaign, type Campaign } from '../../api/contribution'
import { useIsAccountant, useIsManager } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { PeriodBadge, StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { lastEffectiveDay, periodState } from '../../lib/dates'
import { formatDate, formatDateTime, formatPeriod } from '../../lib/format'
import { campaignLookup } from '../../lib/lookups'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { formatVnd } from '../../lib/money'
import { NotFoundContent } from '../NotFoundPage'
import { RecordPaymentDialog } from '../payments/RecordPaymentDialog'
import { PaymentRequestQrDialog } from '../payments/PaymentRequestQrDialog'
import { CampaignContributeQrDialog } from './CampaignContributeQrDialog'
import { CampaignFormDialog } from './CampaignFormDialog'

export function CampaignDetailPage({ view = 'staff' }: { view?: 'staff' | 'resident' }) {
  const { campaignId } = useParams()
  const id = Number(campaignId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <CampaignDetail key={`${view}-${id}`} id={id} view={view} />
}

/** Vòng đời một chiều DRAFT → OPEN → CLOSED (BM-015). Ghi nhận tiền chỉ khi đợt OPEN và ngày nhận trong [startsOn, endsOn). */
function CampaignDetail({ id, view }: { id: number; view: 'staff' | 'resident' }) {
  const { t } = useTranslation()
  const isResidentView = view === 'resident'
  usePageTitle('campaigns.detailTitle')
  const manager = useIsManager()
  const accountant = useIsAccountant()
  const isManager = !isResidentView && manager
  const isAccountant = !isResidentView && accountant
  const backPath = isResidentView ? '/my-campaigns' : '/campaigns'
  const backLabelKey = isResidentView ? 'nav.myCampaigns' : 'nav.campaigns'
  const navigate = useNavigate()
  const [dialog, setDialog] = useState<'edit' | 'open' | 'close' | 'record' | 'contributeQr' | null>(null)
  const [requestPage, setRequestPage] = useState(0)
  const [openRequest, setOpenRequest] = useState<PaymentRequest | null>(null)
  const requests = useQuery(
    () => isResidentView ? listMyPaymentRequests({ campaignId: id, page: requestPage, size: PAGE_SIZE }) : Promise.resolve(null),
    [isResidentView, id, requestPage],
  )
  const campaign = useQuery(() => getCampaign(id), [id])
  const reload = () => {
    campaignLookup.invalidate(id)
    campaign.reload()
  }

  return (
    <QueryContent query={campaign}>
      {(data) => {
        const period = periodState(data.startsOn, data.endsOn ?? null)
        const ended = period === 'ended'
        const receiving = data.status === 'OPEN' && period === 'current'
        let residentNotice: string = t('myCampaigns.closedNotice')
        if (data.status === 'OPEN') {
          if (period === 'scheduled') {
            residentNotice = t('myCampaigns.scheduledNotice', { date: formatDate(data.startsOn) })
          } else if (ended && data.endsOn) {
            residentNotice = t('myCampaigns.endedNotice', { date: formatDate(lastEffectiveDay(data.endsOn)) })
          } else {
            residentNotice = t('myCampaigns.openContributeHint')
          }
        }
        return (
          <div className="bm-stack" style={{ gap: 20 }}>
            <PageHeader
              breadcrumb={
                <>
                  <Link to={backPath}>{t(backLabelKey)}</Link> › {data.campaignCode}
                </>
              }
              title={
                <span className="bm-row" style={{ gap: 12 }}>
                  {data.campaignName}
                  {isResidentView && data.status === 'OPEN'
                    ? <PeriodBadge validFrom={data.startsOn} validTo={data.endsOn ?? null} />
                    : <StatusBadge status={data.status} label={t(`enum.CampaignStatus.${data.status}`)} />}
                </span>
              }
              actions={
                isResidentView ? (
                  receiving && (
                    <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('contributeQr')}>
                      {t('paymentRequests.contributeNow')}
                    </button>
                  )
                ) : (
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
                )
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
                  <dd className="bm-tabular">{formatPeriod(data.startsOn, data.endsOn ?? null)}</dd>
                </div>
                {!isResidentView && (
                  <div>
                    <dt>{t('common.createdAt')}</dt>
                    <dd className="bm-tabular">{formatDateTime(data.createdAt)}</dd>
                  </div>
                )}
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
            {isResidentView ? (
              <Alert tone="info">
                {residentNotice}
              </Alert>
            ) : (
              <Alert tone="info">{t('campaigns.totalsPending')}</Alert>
            )}
            {isResidentView && (
              <section className="bm-card" aria-labelledby="my-contribution-requests">
                <div className="bm-card__header">
                  <h2 className="bm-card__title" id="my-contribution-requests">{t('paymentRequests.myContributions')}</h2>
                </div>
                <QueryContent query={requests} isEmpty={(result) => !result?.items.length} empty={t('paymentRequests.empty')}>
                  {(result) => result && (
                    <>
                      <div className="bm-table-wrap">
                        <table className="bm-table">
                          <thead>
                            <tr>
                              <th scope="col">{t('paymentRequests.referenceCode')}</th>
                              <th scope="col">{t('paymentRequests.amountVnd')}</th>
                              <th scope="col">{t('paymentRequests.status')}</th>
                              <th scope="col">{t('paymentRequests.expiresAt')}</th>
                              <th scope="col">{t('common.actions')}</th>
                            </tr>
                          </thead>
                          <tbody>
                            {result.items.map((request) => (
                              <tr key={request.id}>
                                <th scope="row">{request.referenceCode}</th>
                                <td>{formatVnd(request.totalAmount)}</td>
                                <td>
                                  <StatusBadge status={request.status} label={t(`enum.PaymentRequestStatus.${request.status}`)} />
                                  {request.approvedPaymentStatus === 'VOIDED' &&
                                    <Alert tone="warning">{t('paymentRequests.approvedPaymentVoided')}</Alert>}
                                </td>
                                <td>{formatDateTime(request.expiresAt)}</td>
                                <td>
                                  <button type="button" className="bm-btn bm-btn--link" onClick={() => setOpenRequest(request)}>
                                    {request.status === 'PENDING'
                                      ? t(receiving ? 'paymentRequests.viewQr' : 'paymentRequests.submitBtn')
                                      : t('paymentRequests.viewRequest')}
                                  </button>
                                </td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      </div>
                      <Pagination data={result} onPage={setRequestPage} />
                    </>
                  )}
                </QueryContent>
              </section>
            )}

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
            {dialog === 'contributeQr' && (
              <CampaignContributeQrDialog campaign={data} onClose={() => setDialog(null)}
                onCreated={() => { setRequestPage(0); requests.reload() }} onChanged={requests.reload} />
            )}
            {openRequest && <PaymentRequestQrDialog request={openRequest} mode="resident" allowTransfer={receiving}
              onClose={() => { setOpenRequest(null); requests.reload() }} onChanged={requests.reload} />}
          </div>
        )
      }}
    </QueryContent>
  )
}

function TransitionDialog({ campaign, kind, onClose, onDone }: { campaign: Campaign; kind: 'open' | 'close'; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const outstanding = useQuery(async () => {
    if (kind !== 'close') return null
    const params = { campaignId: campaign.campaignId, page: 0, size: 1 }
    const [submitted, pending] = await Promise.all([
      searchPaymentRequests({ ...params, status: 'SUBMITTED' }),
      searchPaymentRequests({ ...params, status: 'PENDING' }),
    ])
    return { submitted: submitted.totalElements, pending: pending.totalElements }
  }, [kind, campaign.campaignId])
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
      {kind === 'close' && outstanding.loading && <p role="status">{t('campaigns.closeCheckingQr')}</p>}
      {Boolean(outstanding.error) && <Alert tone="warning">{t('campaigns.closeQrUnavailable')}</Alert>}
      {outstanding.data && outstanding.data.submitted + outstanding.data.pending > 0 &&
        <Alert tone="warning">{t('campaigns.closeOutstandingQr', outstanding.data)}</Alert>}
    </FormDialog>
  )
}
