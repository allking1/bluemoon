import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { searchInvoices } from '../../api/billing'
import type { Unit } from '../../api/property'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { InvoiceTable } from '../invoices/InvoicesPage'

/** Mọi hóa đơn của căn qua các kỳ, mới nhất ở trên. */
export function UnitInvoicesTab({ unit }: { unit: Unit }) {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  const [page, setPage] = useState(0)
  const invoices = useQuery(() => searchInvoices({ unitId: unit.id, page, size: pageSize }), [unit.id, page, pageSize])
  return (
    <section className="bm-card" aria-labelledby="unit-invoices">
      <div className="bm-card__header">
        <h2 id="unit-invoices" className="bm-card__title">
          {t('units.invoicesTitle')}
        </h2>
      </div>
      <QueryContent query={invoices} isEmpty={(data) => data.items.length === 0} empty={t('units.invoicesEmpty')}>
        {(data) => (
          <>
            <InvoiceTable items={data.items} caption={t('invoices.caption', { total: data.totalElements })} linkBase="/invoices" showUnit={false} />
            <Pagination data={data} onPage={setPage} />
          </>
        )}
      </QueryContent>
    </section>
  )
}
