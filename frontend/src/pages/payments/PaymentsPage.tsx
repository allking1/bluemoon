import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router'
import {
  PAYMENT_METHODS,
  PAYMENT_STATUSES,
  searchPaymentRequests,
  searchPayments,
  type PaymentMethod,
  type PaymentStatus,
} from '../../api/collection'
import { useIsAccountant } from '../../auth/useRoles'
import { StatusBadge } from '../../components/Badge'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { addDaysIso, startOfBusinessDay } from '../../lib/dates'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { after } from '../../lib/validation'
import { PaymentRequestsTab } from './PaymentRequestsTab'
import { RecordPaymentDialog } from './RecordPaymentDialog'

type Filters = { status: PaymentStatus | ''; method: PaymentMethod | ''; from: string; to: string; number: string }
type TabId = 'payments' | 'qr'

/** Các lần thu tiền (BM-013, BM-014) và duyệt yêu cầu thanh toán VietQR. */
export function PaymentsPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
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

  const payments = useQuery(
    () =>
      searchPayments({
        status: filters.status,
        paymentMethod: filters.method,
        receivedFrom: filters.from ? startOfBusinessDay(filters.from) : null,
        receivedTo: filters.to ? startOfBusinessDay(addDaysIso(filters.to, 1)) : null,
        paymentNumber: filters.number.trim(),
        page,
        size: pageSize,
      }),
    [filters, page, pageSize],
  )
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
  }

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
                options={PAYMENT_METHODS.map((value) => ({ value, label: t(`enum.PaymentMethod.${value}`) }))}
                placeholder={t('form.all')}
              />
              <SelectField<PaymentStatus>
                label={t('payments.status')}
                value={draft.status}
                onChange={(status) => setDraft({ ...draft, status })}
                options={PAYMENT_STATUSES.map((value) => ({ value, label: t(`enum.PaymentStatus.${value}`) }))}
                placeholder={t('form.all')}
              />
              <DateField label={t('payments.receivedFrom')} value={draft.from} onChange={(from) => setDraft({ ...draft, from })} />
              <DateField label={t('payments.receivedTo')} value={draft.to} onChange={(to) => setDraft({ ...draft, to })} error={rangeError} />
              <button type="submit" className="bm-btn bm-btn--secondary">
                {t('common.apply')}
              </button>
            </form>
            <QueryContent query={payments} isEmpty={(data) => data.items.length === 0} empty={t('payments.empty')}>
              {(data) => (
                <>
                  <div className="bm-table-wrap">
                    <table className="bm-table" style={{ minWidth: 880 }}>
                      <caption>{t('payments.caption', { total: data.totalElements })}</caption>
                      <thead>
                        <tr>
                          <th scope="col">{t('payments.paymentNumber')}</th>
                          <th scope="col">{t('payments.receivedAt')}</th>
                          <th scope="col">{t('payments.payer')}</th>
                          <th scope="col">{t('payments.method')}</th>
                          <th scope="col" className="bm-num">
                            {t('payments.total')}
                          </th>
                          <th scope="col" className="bm-num">
                            {t('payments.receiptCount')}
                          </th>
                          <th scope="col">{t('payments.status')}</th>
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
