import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router'
import { searchInvoices, type InvoiceStatus, type InvoiceSummary } from '../../api/billing'
import { getPayment, searchPayments, type Payment, type PaymentMethod, type PaymentSummary } from '../../api/collection'
import { fetchAllPages, pageOf } from '../../api/page'
import { searchUnits } from '../../api/property'
import { Alert } from '../../components/Alert'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { DateField, MonthField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { CampaignRef } from '../../components/refs'
import { addDaysIso, businessDateOf, currentMonth, firstDayOfMonthIso, startOfBusinessDay, todayIso } from '../../lib/dates'
import { formatDate, formatMonth } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import { compareDate, compareNumber, compareText, compareVietnameseName, matchesText, sortItems, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { after } from '../../lib/validation'

type TabId = 'debt' | 'collection'

/**
 * Báo cáo đối chiếu (BM-017) tạm tổng hợp trong trình duyệt từ các API danh sách hóa đơn và khoản thu,
 * vì backend chưa có API báo cáo. Mọi con số đều bấm được về chứng từ gốc để đối chiếu.
 */
export function ReportsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.reports')
  const [tab, setTab] = useState<TabId>('debt')
  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <PageHeader title={t('nav.reports')} description={t('reports.description')} />
      <Alert tone="info">{t('reports.clientSideNotice')}</Alert>
      <Tabs<TabId>
        tabs={[
          { id: 'debt', label: t('reports.debtTab') },
          { id: 'collection', label: t('reports.collectionTab') },
        ]}
        active={tab}
        onChange={setTab}
        label={t('nav.reports')}
        idPrefix="reports"
      />
      <TabPanel id={tab} idPrefix="reports">
        {tab === 'debt' ? <DebtReport /> : <CollectionReport />}
      </TabPanel>
    </div>
  )
}

// ---------- Công nợ theo kỳ ----------

type DebtData = {
  invoices: InvoiceSummary[]
  complete: boolean
  activeUnits: number
}

function DebtReport() {
  const { t } = useTranslation()
  const [month, setMonth] = useState(currentMonth())
  const pageSize = usePageSize()
  // Trang của bảng căn còn nợ; đổi kỳ thì về trang đầu.
  const [owingPage, setOwingPage] = useState({ month, page: 0 })
  const owingPageIndex = owingPage.month === month ? owingPage.page : 0
  const report = useQuery(async (): Promise<DebtData> => {
    const [all, units] = await Promise.all([
      fetchAllPages((page, size) => searchInvoices({ billingMonth: month, page, size })),
      searchUnits({ status: 'ACTIVE', page: 0, size: 1 }),
    ])
    return { invoices: all.items, complete: all.complete, activeUnits: units.totalElements }
  }, [month])

  return (
    <section className="bm-card" aria-labelledby="debt-title">
      <div className="bm-card__header">
        <h2 id="debt-title" className="bm-card__title">
          {t('reports.debtTitle', { month: formatMonth(month) })}
        </h2>
      </div>
      <div className="bm-filters">
        <MonthField label={t('invoices.billingMonth')} value={month} onChange={(value) => value && setMonth(value)} />
      </div>
      <QueryContent query={report}>
        {(data) => {
          const byStatus = (status: InvoiceStatus) => data.invoices.filter((invoice) => invoice.status === status)
          const issued = byStatus('ISSUED')
          const sum = (items: InvoiceSummary[], pick: (invoice: InvoiceSummary) => number) => items.reduce((total, item) => total + pick(item), 0)
          const owing = issued.filter((invoice) => invoice.remainingAmount > 0).sort((a, b) => b.remainingAmount - a.remainingAmount)
          const invoicedUnits = new Set(data.invoices.filter((invoice) => invoice.status !== 'CANCELLED').map((invoice) => invoice.unitId)).size
          return (
            <div className="bm-card__body bm-stack" style={{ gap: 18 }}>
              {!data.complete && <Alert tone="warning">{t('reports.truncated')}</Alert>}
              <dl className="bm-totals">
                <div>
                  <dt>{t('reports.issuedTotal')}</dt>
                  <dd>{formatVnd(sum(issued, (item) => item.totalAmount))}</dd>
                </div>
                <div>
                  <dt>{t('reports.collected')}</dt>
                  <dd>{formatVnd(sum(issued, (item) => item.totalPaidAmount))}</dd>
                </div>
                <div>
                  <dt>{t('reports.outstanding')}</dt>
                  <dd>{formatVnd(sum(issued, (item) => item.remainingAmount))}</dd>
                </div>
              </dl>
              <dl className="bm-dl">
                <div>
                  <dt>{t('reports.issuedCount')}</dt>
                  <dd className="bm-tabular">{issued.length}</dd>
                </div>
                <div>
                  <dt>{t('reports.paidCount')}</dt>
                  <dd className="bm-tabular">{issued.filter((invoice) => invoice.paymentStatus === 'PAID').length}</dd>
                </div>
                <div>
                  <dt>{t('reports.owingCount')}</dt>
                  <dd className="bm-tabular">{owing.length}</dd>
                </div>
                <div>
                  <dt>{t('reports.draftCount')}</dt>
                  <dd className="bm-tabular">{byStatus('DRAFT').length}</dd>
                </div>
                <div>
                  <dt>{t('reports.cancelledCount')}</dt>
                  <dd className="bm-tabular">{byStatus('CANCELLED').length}</dd>
                </div>
                <div>
                  <dt>{t('reports.unitsWithoutInvoice')}</dt>
                  <dd className="bm-tabular">{Math.max(data.activeUnits - invoicedUnits, 0)}</dd>
                </div>
              </dl>
              <p className="bm-hint">{t('reports.debtNote')}</p>
              {owing.length === 0 ? (
                <p className="bm-empty">{t('reports.noOwing')}</p>
              ) : (
                <OwingUnitsTable owing={owing} page={owingPageIndex} pageSize={pageSize} onPage={(page) => setOwingPage({ month, page })} />
              )}
            </div>
          )
        }}
      </QueryContent>
    </section>
  )
}

// ---------- Thu tiền theo khoảng ngày ----------

/** Quá số này thì không mở chi tiết từng khoản thu để tách phí/đóng góp (mỗi khoản một request). */
const DETAIL_LIMIT = 300

type CollectionData = {
  payments: PaymentSummary[]
  complete: boolean
  details: Payment[] | null
}

async function loadDetails(payments: PaymentSummary[]): Promise<Payment[]> {
  const results: Payment[] = []
  for (let index = 0; index < payments.length; index += 6) {
    results.push(...(await Promise.all(payments.slice(index, index + 6).map((payment) => getPayment(payment.id)))))
  }
  return results
}

function CollectionReport() {
  const { t } = useTranslation()
  const today = todayIso()
  const [from, setFrom] = useState(firstDayOfMonthIso(today))
  const [to, setTo] = useState(today)
  const pageSize = usePageSize()
  // Trang của bảng tiền thu theo ngày; đổi khoảng ngày thì về trang đầu.
  const range = `${from}|${to}`
  const [dayPage, setDayPage] = useState({ range, page: 0 })
  const dayPageIndex = dayPage.range === range ? dayPage.page : 0
  const rangeError = from && to && from !== to ? after(to, from) : null
  const report = useQuery(async (): Promise<CollectionData | null> => {
    if (!from || !to || rangeError) return null
    const all = await fetchAllPages((page, size) =>
      searchPayments({ receivedFrom: startOfBusinessDay(from), receivedTo: startOfBusinessDay(addDaysIso(to, 1)), page, size }),
    )
    const posted = all.items.filter((payment) => payment.status === 'POSTED')
    return { payments: all.items, complete: all.complete, details: posted.length <= DETAIL_LIMIT ? await loadDetails(posted) : null }
  }, [from, to, rangeError])

  return (
    <section className="bm-card" aria-labelledby="collection-title">
      <div className="bm-card__header">
        <h2 id="collection-title" className="bm-card__title">
          {t('reports.collectionTitle')}
        </h2>
      </div>
      <div className="bm-filters">
        <DateField label={t('payments.receivedFrom')} value={from} onChange={setFrom} />
        <DateField label={t('payments.receivedTo')} value={to} onChange={setTo} error={rangeError} />
      </div>
      <QueryContent query={report}>
        {(data) => {
          if (!data) return null
          const posted = data.payments.filter((payment) => payment.status === 'POSTED')
          const voided = data.payments.filter((payment) => payment.status === 'VOIDED')
          const total = (items: PaymentSummary[]) => items.reduce((sum, item) => sum + item.totalAmount, 0)
          const byMethod = (method: PaymentMethod) => total(posted.filter((payment) => payment.paymentMethod === method))
          const receipts = data.details?.flatMap((payment) => payment.receipts) ?? []
          const feeTotal = receipts.filter((receipt) => receipt.purposeType === 'FEE').reduce((sum, receipt) => sum + receipt.amount, 0)
          const campaigns = new Map<number, number>()
          for (const receipt of receipts) {
            if (receipt.purposeType === 'CONTRIBUTION' && receipt.campaignId !== null) {
              campaigns.set(receipt.campaignId, (campaigns.get(receipt.campaignId) ?? 0) + receipt.amount)
            }
          }
          const days = new Map<string, number>()
          for (const payment of posted) days.set(businessDateOf(payment.receivedAt), (days.get(businessDateOf(payment.receivedAt)) ?? 0) + payment.totalAmount)
          return (
            <div className="bm-card__body bm-stack" style={{ gap: 18 }}>
              {!data.complete && <Alert tone="warning">{t('reports.truncated')}</Alert>}
              <dl className="bm-totals">
                <div>
                  <dt>{t('reports.collectedTotal')}</dt>
                  <dd>{formatVnd(total(posted))}</dd>
                </div>
                <div>
                  <dt>{t('enum.PaymentMethod.CASH')}</dt>
                  <dd>{formatVnd(byMethod('CASH'))}</dd>
                </div>
                <div>
                  <dt>{t('enum.PaymentMethod.BANK_TRANSFER')}</dt>
                  <dd>{formatVnd(byMethod('BANK_TRANSFER'))}</dd>
                </div>
              </dl>
              <dl className="bm-dl">
                <div>
                  <dt>{t('reports.postedCount')}</dt>
                  <dd className="bm-tabular">{posted.length}</dd>
                </div>
                <div>
                  <dt>{t('reports.voidedCount')}</dt>
                  <dd className="bm-tabular">
                    {voided.length} · {formatVnd(total(voided))}
                  </dd>
                </div>
                {data.details && (
                  <>
                    <div>
                      <dt>{t('reports.feeTotal')}</dt>
                      <dd className="bm-tabular">{formatVnd(feeTotal)}</dd>
                    </div>
                    <div>
                      <dt>{t('reports.contributionTotal')}</dt>
                      <dd className="bm-tabular">{formatVnd(total(posted) - feeTotal)}</dd>
                    </div>
                  </>
                )}
              </dl>
              <p className="bm-hint">{t('reports.voidNote')}</p>
              {!data.details && <Alert tone="info">{t('reports.tooManyForDetails', { limit: DETAIL_LIMIT })}</Alert>}
              {campaigns.size > 0 && <CampaignTotalsTable entries={[...campaigns.entries()]} />}
              {days.size > 0 && <DayTotalsTable entries={[...days.entries()]} page={dayPageIndex} pageSize={pageSize} onPage={(page) => setDayPage({ range, page })} />}
              {data.payments.length === 0 && <p className="bm-empty">{t('reports.noPayments')}</p>}
            </div>
          )
        }}
      </QueryContent>
    </section>
  )
}

const OWING_COMPARATORS = {
  unitCodeSnapshot: (a: InvoiceSummary, b: InvoiceSummary) => compareText(a.unitCodeSnapshot, b.unitCodeSnapshot),
  billedPersonNameSnapshot: (a: InvoiceSummary, b: InvoiceSummary) => compareVietnameseName(a.billedPersonNameSnapshot, b.billedPersonNameSnapshot),
  dueDate: (a: InvoiceSummary, b: InvoiceSummary) => compareDate(a.dueDate, b.dueDate),
  totalAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.totalAmount, b.totalAmount),
  remainingAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.remainingAmount, b.remainingAmount),
}

function OwingUnitsTable({
  owing,
  page,
  pageSize,
  onPage,
}: {
  owing: InvoiceSummary[]
  page: number
  pageSize: number
  onPage: (page: number) => void
}) {
  const { t } = useTranslation()
  const [sort, setSort] = useState<SortState>({ key: 'remainingAmount', dir: 'desc' })
  const [unitFilter, setUnitFilter] = useState('')
  const [personFilter, setPersonFilter] = useState('')
  const rows = sortItems(
    owing.filter((inv) => matchesText(inv.unitCodeSnapshot, unitFilter) && matchesText(inv.billedPersonNameSnapshot, personFilter)),
    sort,
    OWING_COMPARATORS,
  )
  const paged = pageOf(rows, page, pageSize)
  return (
    <div className="bm-table-wrap">
      <table className="bm-table" style={{ minWidth: 720 }}>
        <caption>{t('reports.owingCaption', { count: owing.length })}</caption>
        <thead>
          <tr>
            <ColumnHeader
              label={t('invoices.unit')}
              columnKey="unitCodeSnapshot"
              sortMode="text"
              sort={sort}
              onSort={(next) => { onPage(0); setSort(next) }}
              filter={{ kind: 'text', value: unitFilter, onChange: (v) => { onPage(0); setUnitFilter(v) } }}
            />
            <ColumnHeader
              label={t('invoices.billedPerson')}
              columnKey="billedPersonNameSnapshot"
              sortMode="name"
              sort={sort}
              onSort={(next) => { onPage(0); setSort(next) }}
              filter={{ kind: 'text', value: personFilter, onChange: (v) => { onPage(0); setPersonFilter(v) } }}
            />
            <ColumnHeader label={t('invoices.dueDate')} columnKey="dueDate" sortMode="date" sort={sort} onSort={(next) => { onPage(0); setSort(next) }} />
            <ColumnHeader label={t('invoices.total')} columnKey="totalAmount" align="right" sortMode="number" sort={sort} onSort={(next) => { onPage(0); setSort(next) }} />
            <ColumnHeader label={t('invoices.remaining')} columnKey="remainingAmount" align="right" sortMode="number" sort={sort} onSort={(next) => { onPage(0); setSort(next) }} />
          </tr>
        </thead>
        <tbody>
          {paged.items.map((invoice) => (
            <tr key={invoice.id}>
              <th scope="row">
                <Link to={`/invoices/${invoice.id}`}>{invoice.unitCodeSnapshot}</Link>
              </th>
              <td>{invoice.billedPersonNameSnapshot}</td>
              <td className="bm-tabular">{formatDate(invoice.dueDate)}</td>
              <td className="bm-num">{formatVnd(invoice.totalAmount)}</td>
              <td className="bm-num">{formatVnd(invoice.remainingAmount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <Pagination data={paged} onPage={onPage} />
    </div>
  )
}

const CAMPAIGN_TOTAL_COMPARATORS = {
  amount: (a: [number, number], b: [number, number]) => compareNumber(a[1], b[1]),
}

function CampaignTotalsTable({ entries }: { entries: [number, number][] }) {
  const { t } = useTranslation()
  const [sort, setSort] = useState<SortState>({ key: 'amount', dir: 'desc' })
  const rows = sortItems(entries, sort, CAMPAIGN_TOTAL_COMPARATORS)
  return (
    <div className="bm-table-wrap">
      <table className="bm-table">
        <caption>{t('reports.byCampaign')}</caption>
        <thead>
          <tr>
            <th scope="col">{t('payments.campaign')}</th>
            <ColumnHeader label={t('payments.amount')} columnKey="amount" align="right" sortMode="number" sort={sort} onSort={setSort} />
          </tr>
        </thead>
        <tbody>
          {rows.map(([campaignId, amount]) => (
            <tr key={campaignId}>
              <th scope="row">
                <CampaignRef id={campaignId} />
              </th>
              <td className="bm-num">{formatVnd(amount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

const DAY_TOTAL_COMPARATORS = {
  day: (a: [string, number], b: [string, number]) => compareDate(a[0], b[0]),
  total: (a: [string, number], b: [string, number]) => compareNumber(a[1], b[1]),
}

function DayTotalsTable({
  entries,
  page,
  pageSize,
  onPage,
}: {
  entries: [string, number][]
  page: number
  pageSize: number
  onPage: (page: number) => void
}) {
  const { t } = useTranslation()
  const [sort, setSort] = useState<SortState>({ key: 'day', dir: 'desc' })
  const rows = sortItems(entries, sort, DAY_TOTAL_COMPARATORS)
  const paged = pageOf(rows, page, pageSize)
  return (
    <div className="bm-table-wrap">
      <table className="bm-table">
        <caption>{t('reports.byDay')}</caption>
        <thead>
          <tr>
            <ColumnHeader label={t('reports.day')} columnKey="day" sortMode="date" sort={sort} onSort={(next) => { onPage(0); setSort(next) }} />
            <ColumnHeader label={t('payments.total')} columnKey="total" align="right" sortMode="number" sort={sort} onSort={(next) => { onPage(0); setSort(next) }} />
          </tr>
        </thead>
        <tbody>
          {paged.items.map(([day, amount]) => (
            <tr key={day}>
              <th scope="row" className="bm-tabular">
                {formatDate(day)}
              </th>
              <td className="bm-num">{formatVnd(amount)}</td>
            </tr>
          ))}
        </tbody>
      </table>
      <Pagination data={paged} onPage={onPage} />
    </div>
  )
}
