import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams } from 'react-router'
import { cancelInvoice, deleteInvoice, exportInvoiceExcel, getInvoice, issueInvoice, searchInvoices, type Invoice, type InvoiceLine } from '../../api/billing'
import { ensureInvoicePaymentRequest, getInvoicePaymentRequest, type PaymentRequest } from '../../api/collection'
import { useIsAccountant } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { errorMessage } from '../../lib/errors'
import { formatArea, formatDate, formatDateTime, formatDecimal, formatMonth } from '../../lib/format'
import { formatUnitPrice, formatVnd } from '../../lib/money'
import { compareNumber, compareText, matchesText, sortItems, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useDownload } from '../../lib/useDownload'
import { useQuery } from '../../lib/useQuery'
import { first, maxLength, required } from '../../lib/validation'
import { NotFoundContent } from '../NotFoundPage'
import { PaymentRequestQrDialog } from '../payments/PaymentRequestQrDialog'
import { RecordPaymentDialog } from '../payments/RecordPaymentDialog'
import { InvoiceFormDialog } from './InvoiceFormDialog'
import { InvoiceStatusBadges } from './InvoicesPage'

type View = 'staff' | 'resident'
type DialogKind = 'edit' | 'replace' | 'issue' | 'delete' | 'cancel' | 'pay'

/** Chi tiết hóa đơn: dòng phí, đã thu, còn phải thu (BM-012). `resident`: cư dân xem hóa đơn của mình (L-07). */
export function InvoiceDetailPage({ view }: { view: View }) {
  const { invoiceId } = useParams()
  const id = Number(invoiceId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <InvoiceDetail key={id} id={id} view={view} />
}

const INVOICE_LINE_COMPARATORS = {
  lineNumber: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.lineNumber, b.lineNumber),
  descriptionSnapshot: (a: InvoiceLine, b: InvoiceLine) => compareText(a.descriptionSnapshot, b.descriptionSnapshot),
  quantity: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.quantity, b.quantity),
  unitPrice: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.unitPrice, b.unitPrice),
  amount: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.amount, b.amount),
  paidAmount: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.paidAmount, b.paidAmount),
  remainingAmount: (a: InvoiceLine, b: InvoiceLine) => compareNumber(a.remainingAmount, b.remainingAmount),
}

function InvoiceLinesTable({ lines }: { lines: InvoiceLine[] }) {
  const { t } = useTranslation()
  const [sort, setSort] = useState<SortState>(null)
  const [descFilter, setDescFilter] = useState('')
  const rows = sortItems(
    lines.filter((line) => matchesText(line.descriptionSnapshot, descFilter)),
    sort,
    INVOICE_LINE_COMPARATORS,
  )
  return (
    <div className="bm-table-wrap">
      <table className="bm-table" style={{ minWidth: 860 }}>
        <thead>
          <tr>
            <ColumnHeader label="#" columnKey="lineNumber" sortMode="number" sort={sort} onSort={setSort} />
            <ColumnHeader
              label={t('invoices.lineDescription')}
              columnKey="descriptionSnapshot"
              sortMode="text"
              sort={sort}
              onSort={setSort}
              filter={{ kind: 'text', value: descFilter, onChange: setDescFilter }}
            />
            <ColumnHeader label={t('invoices.quantityShort')} columnKey="quantity" align="right" sortMode="number" sort={sort} onSort={setSort} />
            <ColumnHeader label={t('invoices.unitPrice')} columnKey="unitPrice" align="right" sortMode="number" sort={sort} onSort={setSort} />
            <ColumnHeader label={t('invoices.amount')} columnKey="amount" align="right" sortMode="number" sort={sort} onSort={setSort} />
            <ColumnHeader label={t('invoices.paid')} columnKey="paidAmount" align="right" sortMode="number" sort={sort} onSort={setSort} />
            <ColumnHeader label={t('invoices.remaining')} columnKey="remainingAmount" align="right" sortMode="number" sort={sort} onSort={setSort} />
          </tr>
        </thead>
        <tbody>
          {rows.map((line) => (
            <tr key={line.id}>
              <td className="bm-tabular bm-muted">{line.lineNumber}</td>
              <th scope="row">
                {line.descriptionSnapshot}
                <div className="bm-hint">{t(`enum.CalculationMethod.${line.calculationMethodSnapshot}`)}</div>
              </th>
              <td className="bm-num">
                {formatDecimal(line.quantity, line.calculationMethodSnapshot === 'QUANTITY_RATE' ? 0 : 2)} {line.unitOfMeasureSnapshot}
              </td>
              <td className="bm-num">{formatUnitPrice(line.unitPrice)}</td>
              <td className="bm-num">{formatVnd(line.amount)}</td>
              <td className="bm-num">{formatVnd(line.paidAmount)}</td>
              <td className="bm-num">{formatVnd(line.remainingAmount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

function InvoiceDetail({ id, view }: { id: number; view: View }) {
  const { t } = useTranslation()
  usePageTitle('invoices.detailTitle')
  const navigate = useNavigate()
  const canWrite = useIsAccountant() && view === 'staff'
  const [dialog, setDialog] = useState<DialogKind | null>(null)
  const [activeQr, setActiveQr] = useState<PaymentRequest | null>(null)
  const [qrBusy, setQrBusy] = useState(false)
  const [qrError, setQrError] = useState<string | null>(null)
  const invoice = useQuery(() => getInvoice(id), [id])
  const qrRequest = useQuery(() => getInvoicePaymentRequest(id).catch(() => null), [id])
  const exporter = useDownload()
  const listPath = view === 'staff' ? '/invoices' : '/my-invoices'

  async function openQr() {
    setQrBusy(true)
    setQrError(null)
    try {
      const req = await ensureInvoicePaymentRequest(id)
      setActiveQr(req)
      qrRequest.reload()
    } catch (err) {
      setQrError(errorMessage(err))
    } finally {
      setQrBusy(false)
    }
  }

  return (
    <QueryContent query={invoice}>
      {(data) => {
        const hasPayments = data.totalPaidAmount > 0
        return (
          <div className="bm-stack" style={{ gap: 20 }}>
            <PageHeader
              breadcrumb={
                <>
                  <Link to={listPath}>{view === 'staff' ? t('nav.invoices') : t('nav.myInvoices')}</Link> › {data.invoiceNumber}
                </>
              }
              title={
                <span className="bm-row" style={{ gap: 12 }}>
                  <span className="bm-tabular">{data.invoiceNumber}</span>
                  <InvoiceStatusBadges invoice={data} />
                </span>
              }
              actions={
                <>
                  <button
                    type="button"
                    className="bm-btn bm-btn--secondary"
                    disabled={exporter.busy}
                    onClick={() => exporter.download(() => exportInvoiceExcel(id), `${data.invoiceNumber || `invoice-${id}`}.xlsx`)}
                  >
                    {exporter.busy ? t('invoices.exporting') : t('invoices.exportExcel')}
                  </button>
                  {view === 'resident' && data.status === 'ISSUED' && data.remainingAmount > 0 && (
                    <button type="button" className="bm-btn bm-btn--primary" disabled={qrBusy} onClick={openQr}>
                      {t('paymentRequests.payNow')}
                    </button>
                  )}
                  {view === 'staff' && data.status === 'ISSUED' && data.remainingAmount > 0 && (
                    <button type="button" className="bm-btn bm-btn--secondary" disabled={qrBusy} onClick={openQr}>
                      {t('paymentRequests.viewQr')}
                    </button>
                  )}
                  {canWrite && (
                    <>
                      {data.status === 'DRAFT' && (
                        <>
                          <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('edit')}>
                            {t('common.edit')}
                          </button>
                          <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('delete')}>
                            {t('invoices.delete')}
                          </button>
                          <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('issue')}>
                            {t('invoices.issue')}
                          </button>
                        </>
                      )}
                      {data.status === 'ISSUED' && data.remainingAmount > 0 && (
                        <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('pay')}>
                          {t('payments.record')}
                        </button>
                      )}
                      {data.status !== 'DRAFT' && !hasPayments && (
                        <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('replace')}>
                          {t('invoices.replace')}
                        </button>
                      )}
                      {data.status === 'ISSUED' && !hasPayments && (
                        <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('cancel')}>
                          {t('invoices.cancel')}
                        </button>
                      )}
                    </>
                  )}
                </>
              }
            />
            {exporter.error && <Alert tone="danger">{exporter.error}</Alert>}
            {qrError && <Alert tone="danger">{qrError}</Alert>}
            {view === 'resident' && data.remainingAmount > 0 && qrRequest.data?.status === 'SUBMITTED' && (
              <Alert tone="info">
                {t('paymentRequests.residentSubmittedNotice', { code: qrRequest.data.referenceCode })}
              </Alert>
            )}
            {view === 'resident' && data.remainingAmount > 0 && qrRequest.data?.status === 'REJECTED' && (
              <Alert tone="warning">
                {t('paymentRequests.rejectedRetryNotice', { reason: qrRequest.data.reviewReason ?? '—' })}
              </Alert>
            )}
            {view === 'staff' && data.remainingAmount > 0 && qrRequest.data?.status === 'SUBMITTED' && (
              <Alert tone="info">
                {t('paymentRequests.staffSubmittedNotice', { code: qrRequest.data.referenceCode })}{' '}
                <Link to="/payments?tab=qr">{t('paymentRequests.goToApprove')}</Link>
              </Alert>
            )}
            {data.status === 'CANCELLED' && (
              <Alert tone="info">
                {t('invoices.cancelledNotice', { time: formatDateTime(data.cancelledAt), reason: data.cancellationReason ?? '—' })}
              </Alert>
            )}
            {canWrite && data.status === 'ISSUED' && hasPayments && <Alert tone="info">{t('invoices.hasPaymentsNotice')}</Alert>}

            <section className="bm-card" aria-labelledby="invoice-totals">
              <div className="bm-card__header">
                <h2 id="invoice-totals" className="bm-card__title">
                  {t('invoices.summary')}
                </h2>
              </div>
              <div className="bm-card__body bm-stack" style={{ gap: 18 }}>
                <dl className="bm-totals">
                  <div>
                    <dt>{t('invoices.total')}</dt>
                    <dd>{formatVnd(data.totalAmount)}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.paid')}</dt>
                    <dd>{formatVnd(data.totalPaidAmount)}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.remaining')}</dt>
                    <dd>{data.status === 'ISSUED' ? formatVnd(data.remainingAmount) : '—'}</dd>
                  </div>
                </dl>
                <dl className="bm-dl">
                  <div>
                    <dt>{t('invoices.unit')}</dt>
                    <dd>{view === 'staff' ? <Link to={`/units/${data.unitId}`}>{data.unitCodeSnapshot}</Link> : data.unitCodeSnapshot}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.billingMonth')}</dt>
                    <dd className="bm-tabular">{formatMonth(data.billingMonth)}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.billedPerson')}</dt>
                    <dd>{data.billedPersonNameSnapshot}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.dueDate')}</dt>
                    <dd className="bm-tabular">{formatDate(data.dueDate)}</dd>
                  </div>
                  <div>
                    <dt>{t('invoices.unitSnapshot')}</dt>
                    <dd>
                      {t(`enum.UnitType.${data.unitTypeSnapshot}`)} · {formatArea(data.billableAreaM2Snapshot)}
                    </dd>
                  </div>
                  <div>
                    <dt>{t('invoices.revision')}</dt>
                    <dd className="bm-tabular">
                      {data.revisionNumber}
                      {data.replacesInvoiceId !== null && view === 'staff' && (
                        <>
                          {' · '}
                          <Link to={`/invoices/${data.replacesInvoiceId}`}>{t('invoices.replacesLink')}</Link>
                        </>
                      )}
                    </dd>
                  </div>
                  <div>
                    <dt>{t('invoices.issuedAt')}</dt>
                    <dd className="bm-tabular">{formatDateTime(data.issuedAt)}</dd>
                  </div>
                </dl>
                <p className="bm-hint">{t('invoices.snapshotNote')}</p>
              </div>
            </section>

            <section className="bm-card" aria-labelledby="invoice-lines">
              <div className="bm-card__header">
                <h2 id="invoice-lines" className="bm-card__title">
                  {t('invoices.lines')}
                </h2>
              </div>
              <InvoiceLinesTable lines={data.lines} />
            </section>

            {view === 'staff' && <RevisionsSection invoice={data} />}

            {dialog === 'edit' && <InvoiceFormDialog mode={{ kind: 'edit', invoice: data }} onClose={() => setDialog(null)} onSaved={() => invoice.reload()} />}
            {activeQr && (
              <PaymentRequestQrDialog
                request={activeQr}
                mode={view}
                onClose={() => setActiveQr(null)}
                onChanged={() => {
                  qrRequest.reload()
                  invoice.reload()
                }}
              />
            )}
            {dialog === 'replace' && (
              <InvoiceFormDialog mode={{ kind: 'replace', invoice: data }} onClose={() => setDialog(null)} onSaved={(created) => navigate(`/invoices/${created.id}`)} />
            )}
            {dialog === 'issue' && (
              <FormDialog
                title={t('invoices.issueTitle', { number: data.invoiceNumber })}
                submitLabel={t('invoices.issue')}
                onClose={() => setDialog(null)}
                onDone={() => {
                  invoice.reload()
                  qrRequest.reload()
                }}
                onSubmit={async () => {
                  await issueInvoice(data.id)
                }}
              >
                <p>{t('invoices.issueEffect', { total: formatVnd(data.totalAmount), person: data.billedPersonNameSnapshot })}</p>
              </FormDialog>
            )}
            {dialog === 'delete' && (
              <FormDialog
                title={t('invoices.deleteTitle', { number: data.invoiceNumber })}
                submitLabel={t('invoices.delete')}
                tone="danger"
                onClose={() => setDialog(null)}
                onSubmit={async () => {
                  await deleteInvoice(data.id)
                  navigate('/invoices')
                }}
              >
                <p>{t('invoices.deleteEffect')}</p>
              </FormDialog>
            )}
            {dialog === 'cancel' && <CancelInvoiceDialog invoice={data} onClose={() => setDialog(null)} onDone={invoice.reload} />}
            {dialog === 'pay' && (
              <RecordPaymentDialog prefill={{ kind: 'invoice', invoice: data }} onClose={() => setDialog(null)} onSaved={() => invoice.reload()} />
            )}
          </div>
        )
      }}
    </QueryContent>
  )
}

/** Các phiên bản hóa đơn cùng căn, cùng kỳ: bản bị hủy và bản thay thế (L-08). */
function RevisionsSection({ invoice }: { invoice: Invoice }) {
  const { t } = useTranslation()
  const revisions = useQuery(
    () => searchInvoices({ unitId: invoice.unitId, billingMonth: invoice.billingMonth, page: 0, size: 20 }),
    [invoice.unitId, invoice.billingMonth, invoice.version],
  )
  const others = revisions.data?.items.filter((item) => item.id !== invoice.id) ?? []
  if (others.length === 0) return null
  return (
    <section className="bm-card" aria-labelledby="invoice-revisions">
      <div className="bm-card__header">
        <h2 id="invoice-revisions" className="bm-card__title">
          {t('invoices.otherRevisions')}
        </h2>
      </div>
      <ul className="bm-card__body bm-stack" style={{ margin: 0, listStyle: 'none' }}>
        {others.map((item) => (
          <li key={item.id} className="bm-row">
            <Link to={`/invoices/${item.id}`} className="bm-tabular">
              {item.invoiceNumber}
            </Link>
            <InvoiceStatusBadges invoice={item} />
            <span className="bm-muted">{formatVnd(item.totalAmount)}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}

function CancelInvoiceDialog({ invoice, onClose, onDone }: { invoice: Invoice; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [reason, setReason] = useState('')
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={t('invoices.cancelTitle', { number: invoice.invoiceNumber })}
      submitLabel={t('invoices.cancel')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(required(reason), maxLength(reason, 255))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await cancelInvoice(invoice.id, reason.trim())
      }}
    >
      <Alert tone="warning">{t('invoices.cancelEffect')}</Alert>
      <TextField label={t('invoices.cancellationReason')} value={reason} onChange={setReason} error={error} hint={t('invoices.cancellationReasonHint')} />
    </FormDialog>
  )
}
