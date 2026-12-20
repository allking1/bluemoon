import { useTranslation } from 'react-i18next'
import { listMyUnits } from '../../api/property'
import { useAuth } from '../../auth/useAuth'
import { Alert } from '../../components/Alert'
import { Badge } from '../../components/Badge'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { lastEffectiveDay } from '../../lib/dates'
import { formatArea, formatDate, formatDateTime } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'

/**
 * Trang "Căn hộ của tôi" dành cho cư dân (USER).
 * Chỉ hiển thị danh sách chủ sở hữu khi backend trả `canViewOwners === true && owners !== null`
 * (chính người xem là chủ sở hữu hiện hành).
 */
export function MyUnitsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.myUnits')
  const { state } = useAuth()
  const linked = state.status === 'authenticated' && state.user.person !== null
  const units = useQuery(() => (linked ? listMyUnits() : Promise.resolve([])), [linked])

  return (
    <div>
      <PageHeader title={t('nav.myUnits')} description={t('myUnits.description')} />
      {!linked ? (
        <Alert tone="info">{t('myUnits.noPerson')}</Alert>
      ) : (
        <QueryContent query={units} isEmpty={(data) => data.length === 0} empty={t('myUnits.empty')}>
          {(data) => (
            <div className="bm-stack" style={{ gap: 18 }}>
              {data.map((unit) => (
                <section key={unit.id} className="bm-card">
                  <div className="bm-card__header">
                    <div className="bm-row" style={{ gap: 10 }}>
                      <h2 className="bm-card__title bm-nowrap">{unit.unitCode}</h2>
                      <Badge tone="neutral" label={t(`enum.UnitType.${unit.unitType}`)} />
                      <Badge tone="neutral" label={t('myUnits.floor', { floor: unit.floorNumber })} />
                    </div>
                    <div className="bm-row" style={{ gap: 6 }}>
                      {unit.relations.map((rel) => (
                        <Badge
                          key={rel}
                          tone={rel === 'OWNER' ? 'success' : 'info'}
                          label={t(`enum.MyUnitRelation.${rel}`)}
                        />
                      ))}
                    </div>
                  </div>
                  <div className="bm-card__body bm-stack" style={{ gap: 16 }}>
                    <dl className="bm-dl">
                      <div>
                        <dt>{t('myUnits.area')}</dt>
                        <dd className="bm-tabular">{formatArea(unit.billableAreaM2)}</dd>
                      </div>
                      <div>
                        <dt>{t('myUnits.activatedAt')}</dt>
                        <dd className="bm-tabular">{unit.activatedAt ? formatDateTime(unit.activatedAt) : '—'}</dd>
                      </div>
                      <div>
                        <dt>{t('myUnits.billingFlag')}</dt>
                        <dd>{unit.isBillingResponsible ? t('myUnits.billingYes') : t('myUnits.billingNo')}</dd>
                      </div>
                    </dl>

                    {unit.canViewOwners && unit.owners !== null ? (
                      <div className="bm-stack" style={{ gap: 8 }}>
                        <h3 className="bm-card__title">{t('myUnits.ownersTitle')}</h3>
                        <div className="bm-table-wrap">
                          <table className="bm-table">
                            <thead>
                              <tr>
                                <th scope="col">{t('myUnits.ownerName')}</th>
                                <th scope="col" className="bm-num">{t('myUnits.share')}</th>
                                <th scope="col">{t('myUnits.validFrom')}</th>
                                <th scope="col">{t('myUnits.validTo')}</th>
                              </tr>
                            </thead>
                            <tbody>
                              {unit.owners.map((owner) => (
                                <tr key={`${owner.ownerPersonId}-${owner.validFrom}`}>
                                  <th scope="row">{owner.ownerFullName}</th>
                                  <td className="bm-num">
                                    {owner.sharePercentage !== null ? `${owner.sharePercentage}%` : '—'}
                                  </td>
                                  <td className="bm-tabular">{formatDate(owner.validFrom)}</td>
                                  <td className="bm-tabular">
                                    {owner.validTo ? formatDate(lastEffectiveDay(owner.validTo)) : t('period.present')}
                                  </td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        </div>
                      </div>
                    ) : (
                      <Alert tone="info">{t('myUnits.ownersHiddenHint')}</Alert>
                    )}
                  </div>
                </section>
              ))}
            </div>
          )}
        </QueryContent>
      )}
    </div>
  )
}
