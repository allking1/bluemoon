import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router'
import { getPayment, voidPayment, type Payment, type Receipt, type ReceiptPurposeType } from '../../api/collection'
import { useIsAccountant } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { CampaignRef, HouseholdRef } from '../../components/refs'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import { compareNumber, compareText, matchesOptions, matchesText, sortItems, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { first, maxLength, required } from '../../lib/validation'
import { NotFoundContent } from '../NotFoundPage'

/** Một lần thu và các biên nhận phân bổ (BM-013). Hủy (VOID) giữ nguyên chứng từ, không hoàn tiền (L-11). */
export function PaymentDetailPage() {
  const { paymentId } = useParams()
  const id = Number(paymentId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <PaymentDetail key={id} id={id} />
}

const RECEIPT_PURPOSES: readonly ReceiptPurposeType[] = ['FEE', 'CONTRIBUTION']

const RECEIPT_COMPARATORS = {
  receiptNumber: (a: Receipt, b: Receipt) => compareText(a.receiptNumber, b.receiptNumber),
  purposeType: (a: Receipt, b: Receipt) => compareText(a.purposeType, b.purposeType),
  amount: (a: Receipt, b: Receipt) => compareNumber(a.amount, b.amount),
}

function ReceiptsTable({ receipts }: { receipts: Receipt[] }) {
  const { t } = useTranslation()
  const [sort, setSort] = useState<SortState>(null)
  const [numberFilter, setNumberFilter] = useState('')
  const [purposeFilter, setPurposeFilter] = useState<string[]>([])
  const purposeOptions = RECEIPT_PURPOSES.map((value) => ({ value, label: t(`enum.ReceiptPurposeType.${value}`) }))
  const rows = sortItems(
    receipts.filter((r) => matchesText(r.receiptNumber, numberFilter) && matchesOptions(r.purposeType, purposeFilter)),
    sort,
    RECEIPT_COMPARATORS,
  )
  return (
    <div className="bm-table-wrap">
      <table className="bm-table" style={{ minWidth: 720 }}>
        <thead>
          <tr>
            <ColumnHeader
              label={t('payments.receiptNumber')}
              columnKey="receiptNumber"
              sortMode="text"
              sort={sort}
              onSort={setSort}
              filter={{ kind: 'text', value: numberFilter, onChange: setNumberFilter }}
            />
            <ColumnHeader
              label={t('payments.purpose')}
              columnKey="purposeType"
              sortMode="text"
              sort={sort}
              onSort={setSort}
              filter={{ kind: 'options', options: purposeOptions, selected: purposeFilter, onChange: setPurposeFilter }}
            />
            <th scope="col">{t('payments.target')}</th>
            <ColumnHeader label={t('payments.amount')} columnKey="amount" align="right" sortMode="number" sort={sort} onSort={setSort} />
          </tr>
        </thead>
        <tbody>
          {rows.map((receipt) => (
            <tr key={receipt.id}>
              <th scope="row" className="bm-tabular">
                {receipt.receiptNumber}
              </th>
              <td>{t(`enum.ReceiptPurposeType.${receipt.purposeType}`)}</td>
              <td>
                {receipt.purposeType === 'FEE' ? (
                  t('payments.invoiceLineRef', { id: receipt.invoiceLineId ?? 0 })
                ) : (
                  <span>
                    {receipt.campaignId !== null && <CampaignRef id={receipt.campaignId} />}
                    {' · '}
                    {receipt.householdId !== null && <HouseholdRef id={receipt.householdId} />}
                  </span>
                )}
              </td>
              <td className="bm-num">{formatVnd(receipt.amount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function PaymentDetail({ id }: { id: number }) {
  const { t } = useTranslation()
  usePageTitle('payments.detailTitle')
  const canVoid = useIsAccountant()
  const [voiding, setVoiding] = useState(false)
  const payment = useQuery(() => getPayment(id), [id])

  return (
    <QueryContent query={payment}>
      {(data) => (
        <div className="bm-stack" style={{ gap: 20 }}>
          <PageHeader
            breadcrumb={
              <>
                <Link to="/payments">{t('nav.payments')}</Link> › {data.paymentNumber}
              </>
            }
            title={
              <span className="bm-row" style={{ gap: 12 }}>
                <span className="bm-tabular">{data.paymentNumber}</span>
                <StatusBadge status={data.status} label={t(`enum.PaymentStatus.${data.status}`)} />
              </span>
            }
            actions={
              canVoid &&
              data.status === 'POSTED' && (
                <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setVoiding(true)}>
                  {t('payments.void')}
                </button>
              )
            }
          />
          {data.status === 'VOIDED' && (
            <Alert tone="info">{t('payments.voidedNotice', { time: formatDateTime(data.voidedAt), reason: data.voidReason ?? '—' })}</Alert>
          )}
          <section className="bm-card" aria-labelledby="payment-info">
            <div className="bm-card__header">
              <h2 id="payment-info" className="bm-card__title">
                {t('payments.info')}
              </h2>
            </div>
            <div className="bm-card__body bm-stack" style={{ gap: 18 }}>
              <dl className="bm-totals">
                <div>
                  <dt>{t('payments.total')}</dt>
                  <dd>{formatVnd(data.totalAmount)}</dd>
                </div>
              </dl>
              <dl className="bm-dl">
                <div>
                  <dt>{t('payments.payer')}</dt>
                  <dd>
                    {data.payerNameSnapshot}
                    {data.payerPersonId !== null && <span className="bm-muted bm-tabular"> #{data.payerPersonId}</span>}
                  </dd>
                </div>
                <div>
                  <dt>{t('payments.method')}</dt>
                  <dd>{t(`enum.PaymentMethod.${data.paymentMethod}`)}</dd>
                </div>
                <div>
                  <dt>{t('payments.bankReference')}</dt>
                  <dd>{data.bankReference ?? '—'}</dd>
                </div>
                <div>
                  <dt>{t('payments.receivedAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.receivedAt)}</dd>
                </div>
                <div>
                  <dt>{t('common.recordedAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.recordedAt)}</dd>
                </div>
                <div>
                  <dt>{t('payments.recordedBy')}</dt>
                  <dd className="bm-tabular">#{data.recordedByAccountId}</dd>
                </div>
              </dl>
            </div>
          </section>
          <section className="bm-card" aria-labelledby="payment-receipts">
            <div className="bm-card__header">
              <h2 id="payment-receipts" className="bm-card__title">
                {t('payments.receipts')}
              </h2>
            </div>
            <ReceiptsTable receipts={data.receipts} />
          </section>
          {voiding && <VoidDialog payment={data} onClose={() => setVoiding(false)} onDone={payment.reload} />}
        </div>
      )}
    </QueryContent>
  )
}

function VoidDialog({ payment, onClose, onDone }: { payment: Payment; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={t('payments.voidTitle', { number: payment.paymentNumber })}
      submitLabel={t('payments.void')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(required(reason), maxLength(reason, 255))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await voidPayment(payment.id, reason.trim())
      }}
    >
      <Alert tone="warning">{t('payments.voidEffect', { total: formatVnd(payment.totalAmount) })}</Alert>
      <TextField label={t('payments.voidReason')} value={reason} onChange={setReason} error={error} hint={t('payments.voidReasonHint')} />
    </FormDialog>
  )
}
