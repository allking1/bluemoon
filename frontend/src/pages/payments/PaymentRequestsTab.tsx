import { useMemo, useState } from 'react'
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
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Alert } from '../../components/Alert'
import { Badge, StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { Dialog, FormDialog } from '../../components/Dialog'
import { DateTimeField, TextField } from '../../components/form'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { businessDateOf, businessDateTimeLocal, fromBusinessDateTimeLocal } from '../../lib/dates'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import {
  compareDate,
  compareNumber,
  compareRank,
  compareText,
  compareVietnameseName,
  matchesDateRange,
  matchesOptions,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { useHybridPagedTable } from '../../lib/useTableData'
import { first, maxLength, required } from '../../lib/validation'
import { PaymentRequestQrDialog } from './PaymentRequestQrDialog'

type DialogState =
  | { kind: 'details'; req: PaymentRequest }
  | { kind: 'qr'; req: PaymentRequest }
  | { kind: 'approve'; req: PaymentRequest }
  | { kind: 'reject'; req: PaymentRequest }
  | { kind: 'cancel'; req: PaymentRequest }

const REQUEST_COMPARATORS = {
  referenceCode: (a: PaymentRequest, b: PaymentRequest) => compareText(a.referenceCode, b.referenceCode),
  payerNameSnapshot: (a: PaymentRequest, b: PaymentRequest) => compareVietnameseName(a.payerNameSnapshot, b.payerNameSnapshot),
  totalAmount: (a: PaymentRequest, b: PaymentRequest) => compareNumber(a.totalAmount, b.totalAmount),
  status: (a: PaymentRequest, b: PaymentRequest) => compareRank(PAYMENT_REQUEST_STATUSES)(a.status, b.status),
  createdAt: (a: PaymentRequest, b: PaymentRequest) => compareDate(a.createdAt, b.createdAt),
}

export function PaymentRequestsTab({ onChanged }: { onChanged?: () => void }) {
  const { t } = useTranslation()
  const isAccountant = useIsAccountant()
  const [statusMulti, setStatusMulti] = useState<string[]>(['SUBMITTED'])
  const [refFilter, setRefFilter] = useState('')
  const [payerFilter, setPayerFilter] = useState('')
  const [createdRange, setCreatedRange] = useState<DateRange>({ from: '', to: '' })
  const [sort, setSort] = useState<SortState>(null)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<DialogState | null>(null)

  const serverStatus: PaymentRequestStatus | '' = statusMulti.length === 1 ? (statusMulti[0] as PaymentRequestStatus) : ''
  const hasClientFilter = Boolean(statusMulti.length > 1 || payerFilter.trim() || createdRange.from || createdRange.to)

  const requests = useHybridPagedTable<PaymentRequest>({
    fetchPage: (p, size) =>
      searchPaymentRequests({ status: serverStatus, referenceCode: refFilter.trim(), page: p, size }),
    deps: [serverStatus, refFilter, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([statusMulti, payerFilter, createdRange]),
    clientFilter: (req) =>
      matchesOptions(req.status, statusMulti) &&
      matchesText(req.payerNameSnapshot, payerFilter) &&
      matchesDateRange(businessDateOf(req.createdAt), createdRange),
    comparators: REQUEST_COMPARATORS,
  })

  function clearAll() {
    setPage(0)
    setSort(null)
    setStatusMulti([])
    setRefFilter('')
    setPayerFilter('')
    setCreatedRange({ from: '', to: '' })
  }

  const statusOptions = PAYMENT_REQUEST_STATUSES.map((s) => ({
    value: s,
    label: t(`enum.PaymentRequestStatus.${s}`),
  }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (refFilter.trim()) list.push({ id: 'ref', label: `${t('paymentRequests.referenceCode')}: ${refFilter.trim()}`, onRemove: () => { setPage(0); setRefFilter('') } })
    if (payerFilter.trim()) list.push({ id: 'payer', label: `${t('paymentRequests.payer')}: ${payerFilter.trim()}`, onRemove: () => { setPage(0); setPayerFilter('') } })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('paymentRequests.status')}: ${statusMulti.map((v) => t(`enum.PaymentRequestStatus.${v as PaymentRequestStatus}`)).join(', ')}`, onRemove: () => { setPage(0); setStatusMulti([]) } })
    if (createdRange.from || createdRange.to) list.push({ id: 'created', label: `${t('paymentRequests.createdAt')}: ${createdRange.from || '…'} – ${createdRange.to || '…'}`, onRemove: () => { setPage(0); setCreatedRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        referenceCode: t('paymentRequests.referenceCode'),
        payerNameSnapshot: t('paymentRequests.payer'),
        totalAmount: t('paymentRequests.totalSelected'),
        status: t('paymentRequests.status'),
        createdAt: t('paymentRequests.createdAt'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [refFilter, payerFilter, statusMulti, createdRange, sort, t])

  function refresh() {
    requests.reload()
    onChanged?.()
  }

  return (
    <div className="bm-stack" style={{ gap: 16 }}>
      <section className="bm-card">
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />

        <QueryContent query={requests} isEmpty={(data) => data.items.length === 0} empty={t('paymentRequests.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 880 }}>
                  <caption>{t('paymentRequests.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('paymentRequests.referenceCode')}
                        columnKey="referenceCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: refFilter, onChange: (v) => { setPage(0); setRefFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('paymentRequests.payer')}
                        columnKey="payerNameSnapshot"
                        sortMode="name"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: payerFilter, onChange: (v) => { setPage(0); setPayerFilter(v) } }}
                      />
                      <th scope="col">{t('paymentRequests.itemsTitle')}</th>
                      <ColumnHeader
                        label={t('paymentRequests.totalSelected')}
                        columnKey="totalAmount"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                      />
                      <ColumnHeader
                        label={t('paymentRequests.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: (next) => { setPage(0); setStatusMulti(next) } }}
                      />
                      <ColumnHeader
                        label={t('paymentRequests.createdAt')}
                        columnKey="createdAt"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: createdRange.from, to: createdRange.to, onChange: (from, to) => { setPage(0); setCreatedRange({ from, to }) } }}
                      />
                      <th scope="col" className="bm-actions">{t('common.actions')}</th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((req) => {
                      const firstItem = req.items[0]
                      const purposeLabel = firstItem ? t(`enum.ReceiptPurposeType.${firstItem.purposeType}`) : '—'
                      const isVoided = req.status === 'APPROVED' && req.approvedPaymentStatus === 'VOIDED'
                      return (
                        <tr key={req.id}>
                          <th scope="row" className="bm-nowrap bm-tabular">
                            <button
                              type="button"
                              className="bm-btn bm-btn--link"
                              onClick={() => setDialog({ kind: 'details', req })}
                            >
                              {req.referenceCode}
                            </button>
                          </th>
                          <td>
                            <div>{req.payerNameSnapshot}</div>
                            {req.residentBankRef && (
                              <div className="bm-hint bm-tabular">{req.residentBankRef}</div>
                            )}
                          </td>
                          <td>
                            <div>
                              {req.items.length > 1
                                ? t('paymentRequests.itemsSummary', { count: req.items.length, first: purposeLabel })
                                : (firstItem?.descriptionSnapshot ?? '—')}
                            </div>
                            {isVoided && (
                              <div style={{ marginTop: 4 }}>
                                <Badge tone="warning" label={t('enum.PaymentStatus.VOIDED')} />
                              </div>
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
                            <div className="bm-row" style={{ justifyContent: 'flex-end', gap: 6, flexWrap: 'nowrap' }}>
                              <button
                                type="button"
                                className="bm-btn bm-btn--link"
                                onClick={() => setDialog({ kind: 'details', req })}
                              >
                                {t('paymentRequests.viewDetails')}
                              </button>
                              <button
                                type="button"
                                className="bm-btn bm-btn--link"
                                onClick={() => setDialog({ kind: 'qr', req })}
                              >
                                {t('paymentRequests.viewQr')}
                              </button>
                              {isAccountant && (req.status === 'PENDING' || req.status === 'SUBMITTED' || req.status === 'EXPIRED') && (
                                <button
                                  type="button"
                                  className="bm-btn bm-btn--primary bm-btn--small"
                                  onClick={() => setDialog({ kind: 'approve', req })}
                                >
                                  {t('paymentRequests.approve')}
                                </button>
                              )}
                            </div>
                          </td>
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
      </section>

      {dialog?.kind === 'details' && (
        <DetailsDialog
          req={dialog.req}
          isAccountant={isAccountant}
          onClose={() => setDialog(null)}
          onAction={(kind) => setDialog({ kind, req: dialog.req })}
        />
      )}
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
      {dialog?.kind === 'cancel' && (
        <CancelDialog req={dialog.req} onClose={() => setDialog(null)} onDone={refresh} />
      )}
    </div>
  )
}

function DetailsDialog({
  req,
  isAccountant,
  onClose,
  onAction,
}: {
  req: PaymentRequest
  isAccountant: boolean
  onClose: () => void
  onAction: (kind: 'qr' | 'approve' | 'reject' | 'cancel') => void
}) {
  const { t } = useTranslation()
  const canApprove = isAccountant && (req.status === 'PENDING' || req.status === 'SUBMITTED' || req.status === 'EXPIRED')
  const canRejectOrCancel = isAccountant && (req.status === 'PENDING' || req.status === 'SUBMITTED')

  return (
    <Dialog
      title={`${req.referenceCode} — ${req.payerNameSnapshot}`}
      onClose={onClose}
      footer={
        <div className="bm-row" style={{ gap: 8 }}>
          <button type="button" className="bm-btn bm-btn--secondary" onClick={() => onAction('qr')}>
            {t('paymentRequests.viewQr')}
          </button>
          {canRejectOrCancel && (
            <>
              <button type="button" className="bm-btn bm-btn--secondary" onClick={() => onAction('reject')}>
                {t('paymentRequests.reject')}
              </button>
              <button type="button" className="bm-btn bm-btn--link" onClick={() => onAction('cancel')}>
                {t('paymentRequests.cancelBtn')}
              </button>
            </>
          )}
          {canApprove && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => onAction('approve')}>
              {t('paymentRequests.approve')}
            </button>
          )}
          <button type="button" className="bm-btn bm-btn--secondary" onClick={onClose}>
            {t('common.close')}
          </button>
        </div>
      }
    >
      <div className="bm-stack" style={{ gap: 14 }}>
        {req.status === 'APPROVED' && req.approvedPaymentStatus === 'VOIDED' && (
          <Alert tone="warning">{t('paymentRequests.approvedPaymentVoided')}</Alert>
        )}
        <dl className="bm-dl">
          <div>
            <dt>{t('paymentRequests.status')}</dt>
            <dd>
              <StatusBadge status={req.status} label={t(`enum.PaymentRequestStatus.${req.status}`)} />
            </dd>
          </div>
          <div>
            <dt>{t('paymentRequests.totalSelected')}</dt>
            <dd className="bm-tabular">{formatVnd(req.totalAmount)}</dd>
          </div>
          <div>
            <dt>{t('paymentRequests.transferContent')}</dt>
            <dd className="bm-tabular">{req.transferContent}</dd>
          </div>
          <div>
            <dt>{t('paymentRequests.createdAt')}</dt>
            <dd className="bm-tabular">{formatDateTime(req.createdAt)}</dd>
          </div>
          {req.residentBankRef && (
            <div>
              <dt>{t('paymentRequests.residentRef')}</dt>
              <dd className="bm-tabular">{req.residentBankRef}</dd>
            </div>
          )}
          {req.residentNote && (
            <div>
              <dt>{t('paymentRequests.noteLabel')}</dt>
              <dd>{req.residentNote}</dd>
            </div>
          )}
          {req.reviewReason && (
            <div>
              <dt>{t('paymentRequests.reviewReason')}</dt>
              <dd>{req.reviewReason}</dd>
            </div>
          )}
          {req.approvedPaymentId && (
            <div>
              <dt>{t('paymentRequests.approvedPayment')}</dt>
              <dd>
                <Link to={`/payments/${req.approvedPaymentId}`}>{t('paymentRequests.approvedPayment')}</Link>
              </dd>
            </div>
          )}
        </dl>
        <div>
          <h3 className="bm-card__title" style={{ marginBottom: 8 }}>{t('paymentRequests.itemsTitle')}</h3>
          <ul className="bm-stack" style={{ gap: 6, margin: 0, paddingLeft: 18 }}>
            {req.items.map((item) => (
              <li key={item.id}>
                <span className="bm-muted">{t(`enum.ReceiptPurposeType.${item.purposeType}`)}</span>
                {' — '}
                {item.descriptionSnapshot}{' '}
                <strong className="bm-tabular">({formatVnd(item.amount)})</strong>
              </li>
            ))}
          </ul>
        </div>
      </div>
    </Dialog>
  )
}

function ApproveDialog({ req, onClose, onDone }: { req: PaymentRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const expired = req.status === 'EXPIRED'
  const expiry = expired ? businessDateTimeLocal(new Date(req.expiresAt)) : undefined
  const [bankRef, setBankRef] = useState(req.residentBankRef ?? '')
  const [receivedAt, setReceivedAt] = useState(() => (expired ? '' : businessDateTimeLocal()))
  const [note, setNote] = useState('')
  const [bankRefError, setBankRefError] = useState<string | null>(null)
  const [receivedAtError, setReceivedAtError] = useState<string | null>(null)

  return (
    <FormDialog
      title={t('paymentRequests.approveTitle', { code: req.referenceCode })}
      submitLabel={t('paymentRequests.approveConfirm')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const referenceError = first(required(bankRef), maxLength(bankRef, 100))
        const dateError = expiry ? first(required(receivedAt),
          receivedAt > expiry ? t('paymentRequests.receivedAfterExpiry') : null) : null
        setBankRefError(referenceError)
        setReceivedAtError(dateError)
        return !referenceError && !dateError
      }}
      onSubmit={async () => {
        await approvePaymentRequest(req.id, {
          bankReference: bankRef.trim(),
          receivedAt: receivedAt ? fromBusinessDateTimeLocal(receivedAt) : null,
          note: note.trim() || null,
        })
      }}
    >
      <p>{t(req.items.some((item) => item.purposeType === 'FEE')
        ? 'paymentRequests.approveHint' : 'paymentRequests.approveContributionHint',
      { amount: formatVnd(req.totalAmount) })}</p>
      {expired && <Alert tone="warning">{t('paymentRequests.expiredApprovalHint', {
        date: formatDateTime(req.expiresAt),
      })}</Alert>}
      <TextField
        label={t('paymentRequests.approveBankRef')}
        hint={t('paymentRequests.approveVerifyHint')}
        value={bankRef}
        onChange={setBankRef}
        error={bankRefError}
      />
      <DateTimeField label={t('payments.receivedAt')} value={receivedAt} onChange={setReceivedAt}
        max={expiry} error={receivedAtError} />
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

function CancelDialog({ req, onClose, onDone }: { req: PaymentRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  return (
    <FormDialog
      title={t('paymentRequests.cancelTitle', { code: req.referenceCode })}
      submitLabel={t('paymentRequests.cancelBtn')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      onSubmit={async () => {
        await cancelPaymentRequest(req.id)
      }}
    >
      <p>{t('paymentRequests.cancelConfirm', { code: req.referenceCode })}</p>
    </FormDialog>
  )
}
