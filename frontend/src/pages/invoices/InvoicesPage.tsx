import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import { exportInvoicesExcel, INVOICE_STATUSES, searchInvoices, type InvoicePaymentStatus, type InvoiceStatus, type InvoiceSummary, type MonthlyGeneration } from '../../api/billing'
import { useIsAccountant } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { Dialog } from '../../components/Dialog'
import { MonthField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { currentMonth } from '../../lib/dates'
import { formatDate, formatMonth } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import {
  compareDate,
  compareNumber,
  compareRank,
  compareText,
  compareVietnameseName,
  matchesDateRange,
  matchesMonth,
  matchesText,
  sortItems,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useDownload } from '../../lib/useDownload'
import { useHybridPagedTable } from '../../lib/useTableData'
import { GenerateMonthlyDialog } from './GenerateMonthlyDialog'
import { InvoiceFormDialog } from './InvoiceFormDialog'

type Filters = { month: string; status: InvoiceStatus | ''; unitCode: string }
const PAYMENT_STATUS_OPTIONS: readonly InvoicePaymentStatus[] = ['UNPAID', 'PARTIALLY_PAID', 'PAID']

const INVOICE_COMPARATORS = {
  invoiceNumber: (a: InvoiceSummary, b: InvoiceSummary) => compareText(a.invoiceNumber, b.invoiceNumber),
  unitCodeSnapshot: (a: InvoiceSummary, b: InvoiceSummary) => compareText(a.unitCodeSnapshot, b.unitCodeSnapshot),
  billingMonth: (a: InvoiceSummary, b: InvoiceSummary) => compareDate(a.billingMonth, b.billingMonth),
  billedPersonNameSnapshot: (a: InvoiceSummary, b: InvoiceSummary) => compareVietnameseName(a.billedPersonNameSnapshot, b.billedPersonNameSnapshot),
  totalAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.totalAmount, b.totalAmount),
  remainingAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.remainingAmount, b.remainingAmount),
  status: (a: InvoiceSummary, b: InvoiceSummary) => compareRank(INVOICE_STATUSES)(a.status, b.status),
  dueDate: (a: InvoiceSummary, b: InvoiceSummary) => compareDate(a.dueDate, b.dueDate),
}

export type InvoiceColumnFilters = {
  invoiceNumber: string
  unitCode: string
  billingMonth: string
  billedPerson: string
  /** Chứa các giá trị InvoiceStatus hoặc InvoicePaymentStatus */
  statuses: string[]
  dueDate: DateRange
}

const EMPTY_INVOICE_COLUMN_FILTERS: InvoiceColumnFilters = {
  invoiceNumber: '',
  unitCode: '',
  billingMonth: '',
  billedPerson: '',
  statuses: [],
  dueDate: { from: '', to: '' },
}

function matchInvoiceStatuses(invoice: InvoiceSummary, selected: readonly string[]): boolean {
  if (selected.length === 0) return true
  const docStatuses = selected.filter((s) => (INVOICE_STATUSES as readonly string[]).includes(s))
  const payStatuses = selected.filter((s) => (PAYMENT_STATUS_OPTIONS as readonly string[]).includes(s))
  const docOk = docStatuses.length === 0 || docStatuses.includes(invoice.status)
  const payOk = payStatuses.length === 0 || (invoice.status === 'ISSUED' && payStatuses.includes(invoice.paymentStatus))
  return docOk && payOk
}

/** Hóa đơn theo kỳ (BM-011, BM-012). Kế toán lập/phát hành; ban quản lý xem. */
export function InvoicesPage() {
  const { t } = useTranslation()
  usePageTitle('nav.invoices')
  const isAccountant = useIsAccountant()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<Filters>({ month: currentMonth(), status: '', unitCode: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [dialog, setDialog] = useState<'create' | 'generate' | null>(null)
  const [generated, setGenerated] = useState<MonthlyGeneration | null>(null)
  const exporter = useDownload()
  const [sort, setSort] = useState<SortState>(null)
  const [colFilters, setColFilters] = useState<InvoiceColumnFilters>({
    ...EMPTY_INVOICE_COLUMN_FILTERS,
    billingMonth: draft.month,
  })

  const docStatuses = colFilters.statuses.filter((s) => (INVOICE_STATUSES as readonly string[]).includes(s))
  const payStatuses = colFilters.statuses.filter((s) => (PAYMENT_STATUS_OPTIONS as readonly string[]).includes(s))
  const serverStatus: InvoiceStatus | '' = docStatuses.length === 1 ? (docStatuses[0] as InvoiceStatus) : docStatuses.length > 1 ? '' : filters.status
  const hasClientFilter = Boolean(
    colFilters.invoiceNumber.trim() ||
    colFilters.billedPerson.trim() ||
    colFilters.dueDate.from ||
    colFilters.dueDate.to ||
    docStatuses.length > 1 ||
    payStatuses.length > 0,
  )

  const invoices = useHybridPagedTable<InvoiceSummary>({
    fetchPage: (p, size) =>
      searchInvoices({ billingMonth: filters.month, status: serverStatus, unitCode: filters.unitCode.trim(), page: p, size }),
    deps: [filters.month, serverStatus, filters.unitCode, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify(colFilters),
    clientFilter: (inv) =>
      matchesText(inv.invoiceNumber, colFilters.invoiceNumber) &&
      matchesText(inv.billedPersonNameSnapshot, colFilters.billedPerson) &&
      matchesDateRange(inv.dueDate, colFilters.dueDate) &&
      matchInvoiceStatuses(inv, colFilters.statuses),
    comparators: INVOICE_COMPARATORS,
  })

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
    setColFilters((c) => ({
      ...c,
      billingMonth: draft.month,
      unitCode: draft.unitCode,
      statuses: draft.status ? [draft.status] : [],
    }))
  }

  function updateColFilters(next: InvoiceColumnFilters) {
    setPage(0)
    setColFilters(next)
    const nextDoc = next.statuses.filter((s) => (INVOICE_STATUSES as readonly string[]).includes(s))
    const singleDoc = nextDoc.length === 1 ? (nextDoc[0] as InvoiceStatus) : ''
    setDraft((d) => ({ ...d, month: next.billingMonth, unitCode: next.unitCode, status: singleDoc }))
    setFilters((f) => ({ ...f, month: next.billingMonth, unitCode: next.unitCode, status: singleDoc }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ month: '', status: '', unitCode: '' })
    setFilters({ month: '', status: '', unitCode: '' })
    setColFilters(EMPTY_INVOICE_COLUMN_FILTERS)
  }

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (colFilters.invoiceNumber.trim()) list.push({ id: 'num', label: `${t('invoices.invoiceNumber')}: ${colFilters.invoiceNumber.trim()}`, onRemove: () => updateColFilters({ ...colFilters, invoiceNumber: '' }) })
    if (colFilters.unitCode.trim()) list.push({ id: 'unit', label: `${t('invoices.unit')}: ${colFilters.unitCode.trim()}`, onRemove: () => updateColFilters({ ...colFilters, unitCode: '' }) })
    if (colFilters.billingMonth) list.push({ id: 'month', label: `${t('invoices.billingMonth')}: ${formatMonth(colFilters.billingMonth)}`, onRemove: () => updateColFilters({ ...colFilters, billingMonth: '' }) })
    if (colFilters.billedPerson.trim()) list.push({ id: 'person', label: `${t('invoices.billedPerson')}: ${colFilters.billedPerson.trim()}`, onRemove: () => updateColFilters({ ...colFilters, billedPerson: '' }) })
    if (colFilters.statuses.length > 0) {
      const label = colFilters.statuses
        .map((s) => ((INVOICE_STATUSES as readonly string[]).includes(s) ? t(`enum.InvoiceStatus.${s as InvoiceStatus}`) : t(`enum.InvoicePaymentStatus.${s as InvoicePaymentStatus}`)))
        .join(', ')
      list.push({ id: 'status', label: `${t('invoices.status')}: ${label}`, onRemove: () => updateColFilters({ ...colFilters, statuses: [] }) })
    }
    if (colFilters.dueDate.from || colFilters.dueDate.to) list.push({ id: 'due', label: `${t('invoices.dueDate')}: ${colFilters.dueDate.from || '…'} – ${colFilters.dueDate.to || '…'}`, onRemove: () => updateColFilters({ ...colFilters, dueDate: { from: '', to: '' } }) })
    if (sort) {
      const colLabel: Record<string, string> = {
        invoiceNumber: t('invoices.invoiceNumber'),
        unitCodeSnapshot: t('invoices.unit'),
        billingMonth: t('invoices.billingMonth'),
        billedPersonNameSnapshot: t('invoices.billedPerson'),
        totalAmount: t('invoices.total'),
        remainingAmount: t('invoices.remaining'),
        status: t('invoices.status'),
        dueDate: t('invoices.dueDate'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [colFilters, sort, t])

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
                  () => exportInvoicesExcel({ billingMonth: filters.month, status: serverStatus, unitCode: filters.unitCode.trim() }),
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
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={invoices} isEmpty={(data) => data.items.length === 0} empty={t('invoices.empty')}>
          {(data) => (
            <>
              <InvoiceTable
                items={data.items}
                caption={filters.month ? t('invoices.captionMonth', { month: formatMonth(filters.month), total: data.totalElements }) : t('invoices.caption', { total: data.totalElements })}
                linkBase="/invoices"
                sort={sort}
                onSort={(next) => { setPage(0); setSort(next) }}
                filters={colFilters}
                onFiltersChange={updateColFilters}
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
            setColFilters({ ...EMPTY_INVOICE_COLUMN_FILTERS, billingMonth: result.billingMonth })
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
export function InvoiceTable({
  items,
  caption,
  linkBase,
  showUnit = true,
  sort: controlledSort,
  onSort: controlledOnSort,
  filters: controlledFilters,
  onFiltersChange: controlledOnFiltersChange,
  allowedStatuses = INVOICE_STATUSES,
}: {
  items: InvoiceSummary[]
  caption: string
  linkBase: string
  showUnit?: boolean
  sort?: SortState
  onSort?: (next: SortState) => void
  filters?: InvoiceColumnFilters
  onFiltersChange?: (next: InvoiceColumnFilters) => void
  allowedStatuses?: readonly InvoiceStatus[]
}) {
  const { t } = useTranslation()
  const [localSort, setLocalSort] = useState<SortState>(null)
  const [localFilters, setLocalFilters] = useState<InvoiceColumnFilters>(EMPTY_INVOICE_COLUMN_FILTERS)
  const isControlled = Boolean(controlledOnSort || controlledOnFiltersChange)

  const sort = controlledSort !== undefined ? controlledSort : localSort
  const onSort = controlledOnSort ?? setLocalSort
  const filters = controlledFilters ?? localFilters
  const onFiltersChange = controlledOnFiltersChange ?? setLocalFilters

  const visibleItems = useMemo(() => {
    if (isControlled) return items
    const filtered = items.filter((inv) =>
      matchesText(inv.invoiceNumber, filters.invoiceNumber) &&
      (!showUnit || matchesText(inv.unitCodeSnapshot, filters.unitCode)) &&
      matchesMonth(inv.billingMonth, filters.billingMonth) &&
      matchesText(inv.billedPersonNameSnapshot, filters.billedPerson) &&
      matchesDateRange(inv.dueDate, filters.dueDate) &&
      matchInvoiceStatuses(inv, filters.statuses),
    )
    return sortItems(filtered, sort, INVOICE_COMPARATORS)
  }, [items, isControlled, filters, showUnit, sort])

  const statusOptions = [
    ...allowedStatuses.map((value) => ({ value, label: t(`enum.InvoiceStatus.${value}`) })),
    ...PAYMENT_STATUS_OPTIONS.map((value) => ({ value, label: t(`enum.InvoicePaymentStatus.${value}`) })),
  ]

  return (
    <div className="bm-table-wrap">
      <table className="bm-table" style={{ minWidth: 900 }}>
        <caption>{caption}</caption>
        <thead>
          <tr>
            <ColumnHeader
              label={t('invoices.invoiceNumber')}
              columnKey="invoiceNumber"
              sortMode="text"
              sort={sort}
              onSort={onSort}
              filter={{ kind: 'text', value: filters.invoiceNumber, onChange: (invoiceNumber) => onFiltersChange({ ...filters, invoiceNumber }) }}
            />
            {showUnit && (
              <ColumnHeader
                label={t('invoices.unit')}
                columnKey="unitCodeSnapshot"
                sortMode="text"
                sort={sort}
                onSort={onSort}
                filter={{ kind: 'text', value: filters.unitCode, onChange: (unitCode) => onFiltersChange({ ...filters, unitCode }) }}
              />
            )}
            <ColumnHeader
              label={t('invoices.billingMonth')}
              columnKey="billingMonth"
              sortMode="date"
              sort={sort}
              onSort={onSort}
              filter={{ kind: 'month', value: filters.billingMonth, onChange: (billingMonth) => onFiltersChange({ ...filters, billingMonth }) }}
            />
            <ColumnHeader
              label={t('invoices.billedPerson')}
              columnKey="billedPersonNameSnapshot"
              sortMode="name"
              sort={sort}
              onSort={onSort}
              filter={{ kind: 'text', value: filters.billedPerson, onChange: (billedPerson) => onFiltersChange({ ...filters, billedPerson }) }}
            />
            <ColumnHeader
              label={t('invoices.total')}
              columnKey="totalAmount"
              align="right"
              sortMode="number"
              sort={sort}
              onSort={onSort}
            />
            <ColumnHeader
              label={t('invoices.remaining')}
              columnKey="remainingAmount"
              align="right"
              sortMode="number"
              sort={sort}
              onSort={onSort}
            />
            <ColumnHeader
              label={t('invoices.status')}
              columnKey="status"
              sortMode="status"
              sort={sort}
              onSort={onSort}
              filter={{ kind: 'options', options: statusOptions, selected: filters.statuses, onChange: (statuses) => onFiltersChange({ ...filters, statuses }) }}
            />
            <ColumnHeader
              label={t('invoices.dueDate')}
              columnKey="dueDate"
              sortMode="date"
              sort={sort}
              onSort={onSort}
              filter={{ kind: 'dateRange', from: filters.dueDate.from, to: filters.dueDate.to, onChange: (from, to) => onFiltersChange({ ...filters, dueDate: { from, to } }) }}
            />
          </tr>
        </thead>
        <tbody>
          {visibleItems.map((invoice) => (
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
