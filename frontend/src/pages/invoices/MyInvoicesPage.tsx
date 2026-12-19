import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { searchInvoices, type InvoiceStatus } from '../../api/billing'
import { useAuth } from '../../auth/useAuth'
import { Alert } from '../../components/Alert'
import { SelectField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { InvoiceTable } from './InvoicesPage'

const RESIDENT_STATUSES: readonly InvoiceStatus[] = ['ISSUED', 'CANCELLED']

/**
 * Hóa đơn của cư dân: chỉ hóa đơn đứng tên người chịu phí là chính họ, đã phát hành hoặc đã hủy (L-07).
 * Server tự lọc theo hồ sơ của tài khoản; client không gửi personId.
 */
export function MyInvoicesPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.myInvoices')
  const { state } = useAuth()
  const linked = state.status === 'authenticated' && state.user.person !== null
  const [status, setStatus] = useState<InvoiceStatus | ''>('')
  const [page, setPage] = useState(0)
  const invoices = useQuery(
    () => (linked ? searchInvoices({ status, page, size: pageSize }) : Promise.resolve(null)),
    [linked, status, page, pageSize],
  )

  return (
    <div>
      <PageHeader title={t('nav.myInvoices')} description={t('myInvoices.description')} />
      {!linked ? (
        <Alert tone="info">{t('myInvoices.noPerson')}</Alert>
      ) : (
        <section className="bm-card">
          <div className="bm-filters">
            <SelectField<InvoiceStatus>
              label={t('invoices.status')}
              value={status}
              onChange={(value) => {
                setStatus(value)
                setPage(0)
              }}
              options={RESIDENT_STATUSES.map((value) => ({ value, label: t(`enum.InvoiceStatus.${value}`) }))}
              placeholder={t('form.all')}
            />
          </div>
          <QueryContent query={invoices} isEmpty={(data) => data === null || data.items.length === 0} empty={t('myInvoices.empty')}>
            {(data) =>
              data && (
                <>
                  <InvoiceTable items={data.items} caption={t('invoices.caption', { total: data.totalElements })} linkBase="/my-invoices" allowedStatuses={RESIDENT_STATUSES} />
                  <Pagination data={data} onPage={setPage} />
                </>
              )
            }
          </QueryContent>
          <div className="bm-card__body">
            <p className="bm-hint">{t('myInvoices.payHint')}</p>
          </div>
        </section>
      )}
    </div>
  )
}
