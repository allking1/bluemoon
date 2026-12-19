import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import {
  approvePaymentRequest,
  cancelPaymentRequest,
  PAYMENT_REQUEST_STATUSES,
  rejectPaymentRequest,
  searchPaymentRequests,
  type PaymentRequest,
  type PaymentRequestStatus,
} from '../../api/collection'
import { useIsAccountant } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { DateTimeField, SelectField, TextField } from '../../components/form'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { businessDateTimeLocal, fromBusinessDateTimeLocal } from '../../lib/dates'
import { errorMessage } from '../../lib/errors'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { first, maxLength, required } from '../../lib/validation'
import { PaymentRequestQrDialog } from './PaymentRequestQrDialog'

type DialogState =
  | { kind: 'qr'; req: PaymentRequest }
  | { kind: 'approve'; req: PaymentRequest }
  | { kind: 'reject'; req: PaymentRequest }

export function PaymentRequestsTab({ onChanged }: { onChanged?: () => void }) {
  const { t } = useTranslation()
  const isAccountant = useIsAccountant()
  const [status, setStatus] = useState<PaymentRequestStatus | ''>('SUBMITTED')
  const [refInput, setRefInput] = useState('')
  const [appliedRef, setAppliedRef] = useState('')
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<DialogState | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)

  const pageSize = usePageSize()
  const requests = useQuery(
    () => searchPaymentRequests({ status, referenceCode: appliedRef, page, size: pageSize }),
    [status, appliedRef, page, pageSize],
  )

  function refresh() {
    requests.reload()
    onChanged?.()
  }

  async function handleCancel(req: PaymentRequest) {
    if (!window.confirm(t('paymentRequests.cancelConfirm', { code: req.referenceCode }))) return
    setActionError(null)
    try {
      await cancelPaymentRequest(req.id)
      refresh()
    } catch (err) {
      setActionError(errorMessage(err))
    }
  }

  return (
    <div className="bm-stack" style={{ gap: 16 }}>
      {actionError && <Alert tone="danger">{actionError}</Alert>}
      <section className="bm-card">
        <form
          className="bm-filters"
          onSubmit={(e) => {
            e.preventDefault()
            setAppliedRef(refInput.trim())
            setPage(0)
          }}
        >
          <SelectField<PaymentRequestStatus>
            label={t('paymentRequests.status')}
            value={status}
            placeholder={t('paymentRequests.allStatuses')}
            onChange={(value) => {
              setStatus(value)
              setPage(0)
            }}
            options={PAYMENT_REQUEST_STATUSES.map((s) => ({
              value: s,
              label: t(`enum.PaymentRequestStatus.${s}`),
            }))}
          />
          <TextField
            label={t('paymentRequests.searchRef')}
            placeholder={t('paymentRequests.searchRefPlaceholder')}
            value={refInput}
            onChange={setRefInput}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>

        <QueryContent query={requests} isEmpty={(data) => data.items.length === 0} empty={t('paymentRequests.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table">
                  <caption>{t('paymentRequests.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('paymentRequests.referenceCode')}</th>
                      <th scope="col">{t('paymentRequests.payer')}</th>
                      <th scope="col">{t('paymentRequests.itemsTitle')}</th>
                      <th scope="col" className="bm-num">{t('paymentRequests.totalSelected')}</th>
                      <th scope="col">{t('paymentRequests.status')}</th>
                      <th scope="col">{t('paymentRequests.createdAt')}</th>
                      <th scope="col" className="bm-actions">{t('common.actions')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((req) => (
                      <tr key={req.id}>
                        <th scope="row" className="bm-nowrap bm-tabular">
                          {req.referenceCode}
                          <div className="bm-hint">{req.transferContent}</div>
                        </th>
                        <td>
                          {req.payerNameSnapshot}
                          {req.residentBankRef && (
                            <div className="bm-hint">
                              {t('paymentRequests.residentRef')}: {req.residentBankRef}
                            </div>
                          )}
                          {req.residentNote && <div className="bm-hint">{req.residentNote}</div>}
                        </td>
                        <td>
                          {req.items.map((item) => (
                            <div key={item.id}>
                              <span className="bm-muted">[{t(`enum.ReceiptPurposeType.${item.purposeType}`)}]</span>{' '}
                              {item.descriptionSnapshot} ({formatVnd(item.amount)})
                            </div>
                          ))}
                          {req.reviewReason && (
                            <div className="bm-hint">
                              {t('paymentRequests.reviewReason')}: {req.reviewReason}
                            </div>
                          )}
                          {req.approvedPaymentId && (
                            <div className="bm-hint">
                              {t('paymentRequests.approvedPayment')}:{' '}
                              <Link to={`/payments/${req.approvedPaymentId}`}>#{req.approvedPaymentId}</Link>
                            </div>
                          )}
                          {req.status === 'APPROVED' && req.approvedPaymentStatus === 'VOIDED' && (
                            <Alert tone="warning">{t('paymentRequests.approvedPaymentVoided')}</Alert>
                          )}
                        </td>
                        <td className="bm-num">{formatVnd(req.totalAmount)}</td>
                        <td>
                          <StatusBadge
                            status={req.status}
                            label={t(`enum.PaymentRequestStatus.${req.status}`)}
                          />
                        </td>
                        <td className="bm-tabular bm-nowrap">{formatDateTime(req.createdAt)}</td>
                        <td className="bm-actions">
                          <button
                            type="button"
                            className="bm-btn bm-btn--link"
                            onClick={() => setDialog({ kind: 'qr', req })}
                          >
                            {t('paymentRequests.viewQr')}
                          </button>
                          {isAccountant && (req.status === 'PENDING' || req.status === 'SUBMITTED') && (
                            <>
                              {' '}
                              <button
                                type="button"
                                className="bm-btn bm-btn--primary bm-btn--small"
                                onClick={() => setDialog({ kind: 'approve', req })}
                              >
                                {t('paymentRequests.approve')}
                              </button>{' '}
                              <button
                                type="button"
                                className="bm-btn bm-btn--secondary bm-btn--small"
                                onClick={() => setDialog({ kind: 'reject', req })}
                              >
                                {t('paymentRequests.reject')}
                              </button>{' '}
                              <button
                                type="button"
                                className="bm-btn bm-btn--link"
                                onClick={() => handleCancel(req)}
                              >
                                {t('paymentRequests.cancelBtn')}
                              </button>
                            </>
                          )}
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

      {dialog?.kind === 'qr' && (
        <PaymentRequestQrDialog
          request={dialog.req}
          mode="staff"
          onClose={() => setDialog(null)}
        />
      )}
      {dialog?.kind === 'approve' && (
        <ApproveDialog req={dialog.req} onClose={() => setDialog(null)} onDone={refresh} />
      )}
      {dialog?.kind === 'reject' && (
        <RejectDialog req={dialog.req} onClose={() => setDialog(null)} onDone={refresh} />
      )}
    </div>
  )
}

function ApproveDialog({ req, onClose, onDone }: { req: PaymentRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [bankRef, setBankRef] = useState(req.residentBankRef ?? req.referenceCode)
  const [receivedAt, setReceivedAt] = useState(() => businessDateTimeLocal())
  const [note, setNote] = useState('')

  return (
    <FormDialog
      title={t('paymentRequests.approveTitle', { code: req.referenceCode })}
      submitLabel={t('paymentRequests.approveConfirm')}
      onClose={onClose}
      onDone={onDone}
      onSubmit={async () => {
        await approvePaymentRequest(req.id, {
          bankReference: bankRef.trim() || null,
          receivedAt: receivedAt ? fromBusinessDateTimeLocal(receivedAt) : null,
          note: note.trim() || null,
        })
      }}
    >
      <p>{t(req.items.some((item) => item.purposeType === 'FEE')
        ? 'paymentRequests.approveHint' : 'paymentRequests.approveContributionHint',
      { amount: formatVnd(req.totalAmount) })}</p>
      <TextField label={t('paymentRequests.approveBankRef')} value={bankRef} onChange={setBankRef} />
      <DateTimeField label={t('payments.receivedAt')} value={receivedAt} onChange={setReceivedAt} />
      <TextField label={t('paymentRequests.approveNote')} value={note} onChange={setNote} />
    </FormDialog>
  )
}

function RejectDialog({ req, onClose, onDone }: { req: PaymentRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [reason, setReason] = useState('')
  const [reasonError, setReasonError] = useState<string | null>(null)

  return (
    <FormDialog
      title={t('paymentRequests.rejectTitle', { code: req.referenceCode })}
      submitLabel={t('paymentRequests.rejectConfirm')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const err = first(required(reason), maxLength(reason, 255))
        setReasonError(err)
        return err === null
      }}
      onSubmit={async () => {
        await rejectPaymentRequest(req.id, reason.trim())
      }}
    >
      <TextField
        label={t('paymentRequests.rejectReason')}
        placeholder={t('paymentRequests.rejectPlaceholder')}
        value={reason}
        error={reasonError}
        onChange={setReason}
      />
    </FormDialog>
  )
}
