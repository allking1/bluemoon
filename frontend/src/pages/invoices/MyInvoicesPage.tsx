import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { searchInvoices, type InvoicePaymentStatus, type InvoiceStatus, type InvoiceSummary } from '../../api/billing'
import { useAuth } from '../../auth/useAuth'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Alert } from '../../components/Alert'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatDate, formatMonth } from '../../lib/format'
import { matchesDateRange, matchesText, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { InvoiceTable, type InvoiceColumnFilters } from './InvoicesPage'
import { INVOICE_COMPARATORS, matchInvoiceStatuses } from './invoiceTableUtils'

const RESIDENT_STATUSES: readonly InvoiceStatus[] = ['ISSUED', 'CANCELLED']
const EMPTY_FILTERS: InvoiceColumnFilters = {
  invoiceNumber: '',
  unitCode: '',
  billingMonth: '',
  billedPerson: '',
  statuses: [],
  dueDate: { from: '', to: '' },
}

/**
 * Hóa đơn của cư dân: chỉ hóa đơn đứng tên người chịu phí là chính họ, đã phát hành hoặc đã hủy (L-07).
 * Server tự lọc theo hồ sơ của tài khoản; client không gửi personId.
 */
export function MyInvoicesPage() {
  const { t } = useTranslation()
  usePageTitle('nav.myInvoices')
  const { state } = useAuth()
  const linked = state.status === 'authenticated' && state.user.person !== null
  const [colFilters, setColFilters] = useState<InvoiceColumnFilters>(EMPTY_FILTERS)
  const [sort, setSort] = useState<SortState>(null)
  const [page, setPage] = useState(0)

  const docStatuses = colFilters.statuses.filter((s) => (RESIDENT_STATUSES as readonly string[]).includes(s))
  const payStatuses = colFilters.statuses.filter((s) => !(RESIDENT_STATUSES as readonly string[]).includes(s))
  const serverStatus: InvoiceStatus | '' = docStatuses.length === 1 ? (docStatuses[0] as InvoiceStatus) : ''
  const serverMonth = colFilters.billingMonth
  const serverUnit = colFilters.unitCode.trim()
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
      linked
        ? searchInvoices({ status: serverStatus, billingMonth: serverMonth, unitCode: serverUnit, page: p, size })
        : Promise.resolve({ items: [], page: 0, size, totalElements: 0, totalPages: 0 }),
    deps: [linked, serverStatus, serverMonth, serverUnit, hasClientFilter],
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

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (colFilters.invoiceNumber.trim()) list.push({ id: 'num', label: `${t('invoices.invoiceNumber')}: ${colFilters.invoiceNumber.trim()}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, invoiceNumber: '' })) } })
    if (colFilters.unitCode.trim()) list.push({ id: 'unit', label: `${t('invoices.unit')}: ${colFilters.unitCode.trim()}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, unitCode: '' })) } })
    if (colFilters.billingMonth) list.push({ id: 'month', label: `${t('invoices.billingMonth')}: ${formatMonth(colFilters.billingMonth)}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, billingMonth: '' })) } })
    if (colFilters.billedPerson.trim()) list.push({ id: 'person', label: `${t('invoices.billedPerson')}: ${colFilters.billedPerson.trim()}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, billedPerson: '' })) } })
    if (colFilters.statuses.length > 0) {
      const label = colFilters.statuses
        .map((s) => ((RESIDENT_STATUSES as readonly string[]).includes(s) ? t(`enum.InvoiceStatus.${s as InvoiceStatus}`) : t(`enum.InvoicePaymentStatus.${s as InvoicePaymentStatus}`)))
        .join(', ')
      list.push({ id: 'status', label: `${t('invoices.status')}: ${label}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, statuses: [] })) } })
    }
    if (colFilters.dueDate.from || colFilters.dueDate.to) list.push({ id: 'due', label: `${t('invoices.dueDate')}: ${colFilters.dueDate.from ? formatDate(colFilters.dueDate.from) : '…'} – ${colFilters.dueDate.to ? formatDate(colFilters.dueDate.to) : '…'}`, onRemove: () => { setPage(0); setColFilters((c) => ({ ...c, dueDate: { from: '', to: '' } })) } })
    return list
  }, [colFilters, t])

  return (
    <div>
      <PageHeader title={t('nav.myInvoices')} description={t('myInvoices.description')} />
      {!linked ? (
        <Alert tone="info">{t('myInvoices.noPerson')}</Alert>
      ) : (
        <section className="bm-card">
          <ActiveFilterBar
            chips={chips}
            onClearAll={() => {
              setPage(0)
              setSort(null)
              setColFilters(EMPTY_FILTERS)
            }}
          />
          {/* Đang lọc mà không khớp: vẫn giữ bảng (tiêu đề cột, popover lọc) và báo "không khớp bộ lọc" trong bảng,
              thay vì báo cư dân chưa có hóa đơn nào. */}
          <QueryContent
            query={invoices}
            isEmpty={(data) => data.items.length === 0 && (chips.length === 0 || Boolean(invoices.hasMorePagesWhenEmpty))}
            empty={t('myInvoices.empty')}
          >
            {(data) => (
              <>
                <InvoiceTable
                  items={data.items}
                  caption={t('myInvoices.caption', { total: data.totalElements })}
                  linkBase="/my-invoices"
                  allowedStatuses={RESIDENT_STATUSES}
                  sort={sort}
                  onSort={(next) => {
                    setPage(0)
                    setSort(next)
                  }}
                  filters={colFilters}
                  onFiltersChange={(next) => {
                    setPage(0)
                    setColFilters(next)
                  }}
                />
                <Pagination data={data} onPage={setPage} />
              </>
            )}
          </QueryContent>
          <div className="bm-card__body">
            <p className="bm-hint">{t('myInvoices.payHint')}</p>
          </div>
        </section>
      )}
    </div>
  )
}
