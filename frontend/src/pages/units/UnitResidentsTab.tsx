import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { listUnitOccupancies } from '../../api/residency'
import { PeriodBadge } from '../../components/Badge'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { HouseholdRef } from '../../components/refs'
import { formatDateTime, formatPeriod } from '../../lib/format'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'

/** Lịch sử hộ ở căn (BM-009). Chỉ xem; thay đổi cư trú làm từ trang của hộ. */
export function UnitResidentsTab({ unitId }: { unitId: number }) {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  const [page, setPage] = useState(0)
  const occupancies = useQuery(() => listUnitOccupancies(unitId, { page, size: pageSize }), [unitId, page, pageSize])
  return (
    <section className="bm-card" aria-labelledby="residents-title">
      <div className="bm-card__header">
        <h2 id="residents-title" className="bm-card__title">
          {t('units.residentsTitle')}
        </h2>
      </div>
      <p className="bm-card__body bm-hint" style={{ paddingBottom: 0 }}>
        {t('units.residentsHint')}
      </p>
      <QueryContent query={occupancies} isEmpty={(data) => data.items.length === 0} empty={t('units.residentsEmpty')}>
        {(data) => (
          <>
            <div className="bm-table-wrap">
              <table className="bm-table" style={{ minWidth: 640 }}>
                <thead>
                  <tr>
                    <th scope="col">{t('households.householdCode')}</th>
                    <th scope="col">{t('period.effective')}</th>
                    <th scope="col">{t('period.status')}</th>
                    <th scope="col">{t('common.recordedAt')}</th>
                  </tr>
                </thead>
                <tbody>
                  {data.items.map((occupancy) => (
                    <tr key={occupancy.occupancyId}>
                      <th scope="row">
                        <HouseholdRef id={occupancy.householdId} />
                      </th>
                      <td className="bm-tabular">{formatPeriod(occupancy.validFrom, occupancy.validTo)}</td>
                      <td>
                        <PeriodBadge validFrom={occupancy.validFrom} validTo={occupancy.validTo} />
                      </td>
                      <td className="bm-tabular">{formatDateTime(occupancy.recordedAt)}</td>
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
  )
}
