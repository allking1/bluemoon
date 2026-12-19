import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { exportInvoicesExcel, INVOICE_STATUSES, searchInvoices, type InvoiceStatus, type InvoiceSummary, type MonthlyGeneration } from '../../api/billing'
import { useIsAccountant } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { Dialog } from '../../components/Dialog'
import { MonthField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { currentMonth } from '../../lib/dates'
import { formatDate, formatMonth } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import { usePageTitle } from '../../lib/usePageTitle'
import { useDownload } from '../../lib/useDownload'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { GenerateMonthlyDialog } from './GenerateMonthlyDialog'
import { InvoiceFormDialog } from './InvoiceFormDialog'

type Filters = { month: string; status: InvoiceStatus | ''; unitCode: string }

/** Hóa đơn theo kỳ (BM-011, BM-012). Kế toán lập/phát hành; ban quản lý xem. */
export function InvoicesPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.invoices')
  const isAccountant = useIsAccountant()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ month: currentMonth(), status: '', unitCode: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<'create' | 'generate' | null>(null)
  const [generated, setGenerated] = useState<MonthlyGeneration | null>(null)
  const exporter = useDownload()
  const invoices = useQuery(
    () => searchInvoices({ billingMonth: filters.month, status: filters.status, unitCode: filters.unitCode.trim(), page, size: pageSize }),
    [filters, page, pageSize],
  )

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

  return (
    <div>
      <PageHeader
        title={t('nav.invoices')}
        description={t('invoices.description')}
        actions={
          <>
            <button
              type="button"
              className="bm-btn bm-btn--secondary"
              disabled={exporter.busy}
              onClick={() =>
                exporter.download(
                  () => exportInvoicesExcel({ billingMonth: filters.month, status: filters.status, unitCode: filters.unitCode.trim() }),
                  `invoices-${filters.month || 'all'}.xlsx`,
                )
              }
            >
              {exporter.busy ? t('invoices.exporting') : t('invoices.exportSummary')}
            </button>
            {isAccountant && (
              <>
                <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('create')}>
                  {t('invoices.createOne')}
                </button>
                <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('generate')}>
                  {t('invoices.generate')}
                </button>
              </>
            )}
          </>
        }
      />
      {exporter.error && <Alert tone="danger">{exporter.error}</Alert>}
      <section className="bm-card">
        <form className="bm-filters" onSubmit={apply} role="search">
          <MonthField label={t('invoices.billingMonth')} value={draft.month} onChange={(month) => setDraft({ ...draft, month })} />
          <SelectField<InvoiceStatus>
            label={t('invoices.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={INVOICE_STATUSES.map((value) => ({ value, label: t(`enum.InvoiceStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <TextField label={t('units.unitCode')} value={draft.unitCode} onChange={(unitCode) => setDraft({ ...draft, unitCode })} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={invoices} isEmpty={(data) => data.items.length === 0} empty={t('invoices.empty')}>
          {(data) => (
            <>
              <InvoiceTable
                items={data.items}
                caption={filters.month ? t('invoices.captionMonth', { month: formatMonth(filters.month), total: data.totalElements }) : t('invoices.caption', { total: data.totalElements })}
                linkBase="/invoices"
              />
              <Pagination data={data} onPage={setPage} />
            </>
          )}
        </QueryContent>
      </section>
      {dialog === 'create' && (
        <InvoiceFormDialog mode={{ kind: 'create' }} onClose={() => setDialog(null)} onSaved={(invoice) => navigate(`/invoices/${invoice.id}`)} />
      )}
      {dialog === 'generate' && (
        <GenerateMonthlyDialog
          onClose={() => setDialog(null)}
          onGenerated={(result) => {
            setGenerated(result)
            setDraft({ month: result.billingMonth, status: '', unitCode: '' })
            setFilters({ month: result.billingMonth, status: '', unitCode: '' })
            setPage(0)
            invoices.reload()
          }}
        />
      )}
      {generated && <GenerationResultDialog result={generated} onClose={() => setGenerated(null)} />}
    </div>
  )
}

/** Bảng hóa đơn dùng chung cho danh sách của nhân viên, của cư dân và tab hóa đơn của căn. */
export function InvoiceTable({ items, caption, linkBase, showUnit = true }: { items: InvoiceSummary[]; caption: string; linkBase: string; showUnit?: boolean }) {
  const { t } = useTranslation()
  return (
    <div className="bm-table-wrap">
      <table className="bm-table" style={{ minWidth: 900 }}>
        <caption>{caption}</caption>
        <thead>
          <tr>
            <th scope="col">{t('invoices.invoiceNumber')}</th>
            {showUnit && <th scope="col">{t('invoices.unit')}</th>}
            <th scope="col">{t('invoices.billingMonth')}</th>
            <th scope="col">{t('invoices.billedPerson')}</th>
            <th scope="col" className="bm-num">
              {t('invoices.total')}
            </th>
            <th scope="col" className="bm-num">
              {t('invoices.remaining')}
            </th>
            <th scope="col">{t('invoices.status')}</th>
            <th scope="col">{t('invoices.dueDate')}</th>
          </tr>
        </thead>
        <tbody>
          {items.map((invoice) => (
            <tr key={invoice.id}>
              <th scope="row">
                <Link to={`${linkBase}/${invoice.id}`} style={{ textDecoration: 'none' }} className="bm-tabular bm-nowrap">
                  {invoice.invoiceNumber}
                </Link>
              </th>
              {showUnit && <td className="bm-nowrap">{invoice.unitCodeSnapshot}</td>}
              <td className="bm-tabular">{formatMonth(invoice.billingMonth)}</td>
              <td>{invoice.billedPersonNameSnapshot}</td>
              <td className="bm-num">{formatVnd(invoice.totalAmount)}</td>
              <td className="bm-num">{invoice.status === 'ISSUED' ? formatVnd(invoice.remainingAmount) : '—'}</td>
              <td>
                <InvoiceStatusBadges invoice={invoice} />
              </td>
              <td className="bm-tabular">{formatDate(invoice.dueDate)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

/** Trạng thái hóa đơn, kèm tình trạng thanh toán khi đã phát hành. */
export function InvoiceStatusBadges({ invoice }: { invoice: Pick<InvoiceSummary, 'status' | 'paymentStatus'> }) {
  const { t } = useTranslation()
  return (
    <span className="bm-row">
      <StatusBadge status={invoice.status} label={t(`enum.InvoiceStatus.${invoice.status}`)} />
      {invoice.status === 'ISSUED' && <StatusBadge status={invoice.paymentStatus} label={t(`enum.InvoicePaymentStatus.${invoice.paymentStatus}`)} />}
    </span>
  )
}

function GenerationResultDialog({ result, onClose }: { result: MonthlyGeneration; onClose: () => void }) {
  const { t } = useTranslation()
  return (
    <Dialog title={t('invoices.generateResultTitle', { month: formatMonth(result.billingMonth) })} onClose={onClose}>
      <div className="bm-dialog__body">
        <dl className="bm-totals">
          <div>
            <dt>{t('invoices.activeUnits')}</dt>
            <dd>{result.totalActiveUnits}</dd>
          </div>
          <div>
            <dt>{t('invoices.createdCount')}</dt>
            <dd>{result.createdCount}</dd>
          </div>
          <div>
            <dt>{t('invoices.skippedCount')}</dt>
            <dd>{result.skippedCount}</dd>
          </div>
        </dl>
        {result.skippedUnits.length > 0 && (
          <div className="bm-table-wrap">
            <table className="bm-table">
              <caption>{t('invoices.skippedCaption')}</caption>
              <thead>
                <tr>
                  <th scope="col">{t('units.unitCode')}</th>
                  <th scope="col">{t('invoices.skipReason')}</th>
                </tr>
              </thead>
              <tbody>
                {result.skippedUnits.map((item) => (
                  <tr key={item.unitId}>
                    <th scope="row">
                      <Link to={`/units/${item.unitId}`}>{item.unitCode}</Link>
                    </th>
                    <td>{isSkipReason(item.reasonCode) ? t(`invoices.skip.${item.reasonCode}`) : item.reasonCode}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <div className="bm-dialog__actions">
          <button type="button" className="bm-btn bm-btn--primary" onClick={onClose}>
            {t('common.close')}
          </button>
        </div>
      </div>
    </Dialog>
  )
}

const SKIP_REASONS = [
  'SKIPPED_ALREADY_EXISTS',
  'SKIPPED_REQUIRES_MANUAL_REPLACEMENT',
  'SKIPPED_MISSING_RESPONSIBILITY',
  'SKIPPED_MISSING_FEE_RATE',
  'SKIPPED_NO_APPLICABLE_FEE_LINES',
] as const
type SkipReason = (typeof SKIP_REASONS)[number]
const isSkipReason = (code: string): code is SkipReason => (SKIP_REASONS as readonly string[]).includes(code)
