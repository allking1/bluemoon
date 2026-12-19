import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import {
  PAYMENT_METHODS,
  PAYMENT_STATUSES,
  searchPaymentRequests,
  searchPayments,
  type PaymentMethod,
  type PaymentStatus,
  type PaymentSummary,
} from '../../api/collection'
import { useIsAccountant } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { addDaysIso, startOfBusinessDay } from '../../lib/dates'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import {
  compareDate,
  compareNumber,
  compareRank,
  compareText,
  compareVietnameseName,
  matchesOptions,
  matchesText,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { useHybridPagedTable } from '../../lib/useTableData'
import { after } from '../../lib/validation'
import { PaymentRequestsTab } from './PaymentRequestsTab'
import { RecordPaymentDialog } from './RecordPaymentDialog'

type Filters = { status: PaymentStatus | ''; method: PaymentMethod | ''; from: string; to: string; number: string }
type TabId = 'payments' | 'qr'

const PAYMENT_COMPARATORS = {
  paymentNumber: (a: PaymentSummary, b: PaymentSummary) => compareText(a.paymentNumber, b.paymentNumber),
  receivedAt: (a: PaymentSummary, b: PaymentSummary) => compareDate(a.receivedAt, b.receivedAt),
  payer: (a: PaymentSummary, b: PaymentSummary) => compareVietnameseName(a.payerNameSnapshot, b.payerNameSnapshot),
  paymentMethod: (a: PaymentSummary, b: PaymentSummary) => compareText(a.paymentMethod, b.paymentMethod),
  totalAmount: (a: PaymentSummary, b: PaymentSummary) => compareNumber(a.totalAmount, b.totalAmount),
  receiptCount: (a: PaymentSummary, b: PaymentSummary) => compareNumber(a.receiptCount, b.receiptCount),
  status: (a: PaymentSummary, b: PaymentSummary) => compareRank(PAYMENT_STATUSES)(a.status, b.status),
}

/** Các lần thu tiền (BM-013, BM-014) và duyệt yêu cầu thanh toán VietQR. */
export function PaymentsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.payments')
  const isAccountant = useIsAccountant()
  const navigate = useNavigate()
  const [searchParams, setSearchParams] = useSearchParams()
  const activeTab: TabId = searchParams.get('tab') === 'qr' ? 'qr' : 'payments'

  const [draft, setDraft] = useState<Filters>({ status: '', method: '', from: '', to: '', number: '' })
  const [filters, setFilters] = useState(draft)
  const [rangeError, setRangeError] = useState<string | null>(null)
  const [page, setPage] = useState(0)
  const [recording, setRecording] = useState(false)
  const [sort, setSort] = useState<SortState>(null)
  const [payerFilter, setPayerFilter] = useState('')
  const [methodMulti, setMethodMulti] = useState<string[]>([])
  const [statusMulti, setStatusMulti] = useState<string[]>([])

  const hasClientFilter = Boolean(payerFilter.trim() || methodMulti.length > 1 || statusMulti.length > 1)
  const serverMethod = methodMulti.length === 1 ? (methodMulti[0] as PaymentMethod) : methodMulti.length > 1 ? '' : filters.method
  const serverStatus = statusMulti.length === 1 ? (statusMulti[0] as PaymentStatus) : statusMulti.length > 1 ? '' : filters.status

  const payments = useHybridPagedTable<PaymentSummary>({
    fetchPage: (p, size) =>
      searchPayments({
        status: serverStatus,
        paymentMethod: serverMethod,
        // Lọc theo ngày thực nhận giờ Việt Nam: [00:00 ngày đầu, 00:00 ngày sau ngày cuối).
        receivedFrom: filters.from ? startOfBusinessDay(filters.from) : null,
        receivedTo: filters.to ? startOfBusinessDay(addDaysIso(filters.to, 1)) : null,
        paymentNumber: filters.number.trim(),
        page: p,
        size,
      }),
    deps: [serverStatus, serverMethod, filters.from, filters.to, filters.number, hasClientFilter],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([payerFilter, methodMulti, statusMulti]),
    clientFilter: (p) =>
      matchesText(p.payerNameSnapshot, payerFilter) &&
      matchesOptions(p.paymentMethod, methodMulti) &&
      matchesOptions(p.status, statusMulti),
    comparators: PAYMENT_COMPARATORS,
  })
  const submittedCount = useQuery(
    () => searchPaymentRequests({ status: 'SUBMITTED', page: 0, size: 1 }).then((p) => p.totalElements).catch(() => 0),
    [],
  )

  function setTab(tab: TabId) {
    const next = new URLSearchParams(searchParams)
    if (tab === 'qr') next.set('tab', 'qr')
    else next.delete('tab')
    setSearchParams(next, { replace: true })
  }

  function apply(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const error = draft.from && draft.to && draft.to !== draft.from ? after(draft.to, draft.from) : null
    setRangeError(error)
    if (error) return
    setPage(0)
    setFilters(draft)
    setMethodMulti(draft.method ? [draft.method] : [])
    setStatusMulti(draft.status ? [draft.status] : [])
  }

  function updateNumber(number: string) {
    setPage(0)
    setDraft((d) => ({ ...d, number }))
    setFilters((f) => ({ ...f, number }))
  }

  function updateRange(from: string, to: string) {
    setPage(0)
    setRangeError(null)
    setDraft((d) => ({ ...d, from, to }))
    setFilters((f) => ({ ...f, from, to }))
  }

  function updateMethodMulti(next: string[]) {
    setPage(0)
    setMethodMulti(next)
    const single = next.length === 1 ? (next[0] as PaymentMethod) : ''
    setDraft((d) => ({ ...d, method: single }))
    setFilters((f) => ({ ...f, method: single }))
  }

  function updateStatusMulti(next: string[]) {
    setPage(0)
    setStatusMulti(next)
    const single = next.length === 1 ? (next[0] as PaymentStatus) : ''
    setDraft((d) => ({ ...d, status: single }))
    setFilters((f) => ({ ...f, status: single }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setRangeError(null)
    setDraft({ status: '', method: '', from: '', to: '', number: '' })
    setFilters({ status: '', method: '', from: '', to: '', number: '' })
    setPayerFilter('')
    setMethodMulti([])
    setStatusMulti([])
  }

  const methodOptions = PAYMENT_METHODS.map((value) => ({ value, label: t(`enum.PaymentMethod.${value}`) }))
  const statusOptions = PAYMENT_STATUSES.map((value) => ({ value, label: t(`enum.PaymentStatus.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.number.trim()) list.push({ id: 'num', label: `${t('payments.paymentNumber')}: ${filters.number.trim()}`, onRemove: () => updateNumber('') })
    if (filters.from || filters.to) list.push({ id: 'range', label: `${t('payments.receivedAt')}: ${filters.from || '…'} – ${filters.to || '…'}`, onRemove: () => updateRange('', '') })
    if (payerFilter.trim()) list.push({ id: 'payer', label: `${t('payments.payer')}: ${payerFilter.trim()}`, onRemove: () => { setPage(0); setPayerFilter('') } })
    if (methodMulti.length > 0) list.push({ id: 'method', label: `${t('payments.method')}: ${methodMulti.map((v) => t(`enum.PaymentMethod.${v as PaymentMethod}`)).join(', ')}`, onRemove: () => updateMethodMulti([]) })
    if (statusMulti.length > 0) list.push({ id: 'status', label: `${t('payments.status')}: ${statusMulti.map((v) => t(`enum.PaymentStatus.${v as PaymentStatus}`)).join(', ')}`, onRemove: () => updateStatusMulti([]) })
    if (sort) {
      const colLabel: Record<string, string> = {
        paymentNumber: t('payments.paymentNumber'),
        receivedAt: t('payments.receivedAt'),
        payer: t('payments.payer'),
        paymentMethod: t('payments.method'),
        totalAmount: t('payments.total'),
        receiptCount: t('payments.receiptCount'),
        status: t('payments.status'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, payerFilter, methodMulti, statusMulti, sort, t])
  const qrCount = submittedCount.data ?? 0

  return (
    <div>
      <PageHeader
        title={t('nav.payments')}
        description={t('payments.description')}
        actions={
          isAccountant && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setRecording(true)}>
              {t('payments.record')}
            </button>
          )
        }
      />
      <Tabs<TabId>
        idPrefix="payments"
        label={t('payments.tabsLabel')}
        active={activeTab}
        onChange={setTab}
        tabs={[
          { id: 'payments', label: t('payments.tabReceipts') },
          { id: 'qr', label: qrCount > 0 ? t('payments.tabQrWithCount', { count: qrCount }) : t('payments.tabQr') },
        ]}
      />

      {activeTab === 'payments' ? (
        <TabPanel id="payments" idPrefix="payments">
          <section className="bm-card">
        <form className="bm-filters" onSubmit={apply} role="search">
          <TextField label={t('payments.paymentNumber')} value={draft.number} onChange={(number) => setDraft({ ...draft, number })} />
          <SelectField<PaymentMethod>
            label={t('payments.method')}
            value={draft.method}
            onChange={(method) => setDraft({ ...draft, method })}
            options={methodOptions}
            placeholder={t('form.all')}
          />
          <SelectField<PaymentStatus>
            label={t('payments.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={statusOptions}
            placeholder={t('form.all')}
          />
          <DateField label={t('payments.receivedFrom')} value={draft.from} onChange={(from) => setDraft({ ...draft, from })} />
          <DateField label={t('payments.receivedTo')} value={draft.to} onChange={(to) => setDraft({ ...draft, to })} error={rangeError} />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={payments} isEmpty={(data) => data.items.length === 0} empty={t('payments.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 880 }}>
                  <caption>{t('payments.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('payments.paymentNumber')}
                        columnKey="paymentNumber"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.number, onChange: updateNumber }}
                      />
                      <ColumnHeader
                        label={t('payments.receivedAt')}
                        columnKey="receivedAt"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: filters.from, to: filters.to, onChange: updateRange }}
                      />
                      <ColumnHeader
                        label={t('payments.payer')}
                        columnKey="payer"
                        sortMode="name"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: payerFilter, onChange: (v) => { setPage(0); setPayerFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('payments.method')}
                        columnKey="paymentMethod"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: methodOptions, selected: methodMulti, onChange: updateMethodMulti }}
                      />
                      <ColumnHeader
                        label={t('payments.total')}
                        columnKey="totalAmount"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                      />
                      <ColumnHeader
                        label={t('payments.receiptCount')}
                        columnKey="receiptCount"
                        align="right"
                        sortMode="number"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                      />
                      <ColumnHeader
                        label={t('payments.status')}
                        columnKey="status"
                        sortMode="status"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: statusOptions, selected: statusMulti, onChange: updateStatusMulti }}
                      />
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((payment) => (
                      <tr key={payment.id}>
                        <th scope="row">
                          <Link to={`/payments/${payment.id}`} className="bm-tabular" style={{ textDecoration: 'none' }}>
                            {payment.paymentNumber}
                          </Link>
                        </th>
                        <td className="bm-tabular">{formatDateTime(payment.receivedAt)}</td>
                        <td>{payment.payerNameSnapshot}</td>
                        <td>{t(`enum.PaymentMethod.${payment.paymentMethod}`)}</td>
                        <td className="bm-num">{formatVnd(payment.totalAmount)}</td>
                        <td className="bm-num">{payment.receiptCount}</td>
                        <td>
                          <StatusBadge status={payment.status} label={t(`enum.PaymentStatus.${payment.status}`)} />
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
        </TabPanel>
      ) : (
        <TabPanel id="qr" idPrefix="payments">
          <PaymentRequestsTab
            onChanged={() => {
              payments.reload()
              submittedCount.reload()
            }}
          />
        </TabPanel>
      )}
      {recording && <RecordPaymentDialog onClose={() => setRecording(false)} onSaved={(payment) => navigate(`/payments/${payment.id}`)} />}
    </div>
  )
}
