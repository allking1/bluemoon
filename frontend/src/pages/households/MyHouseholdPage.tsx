import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { getMyHousehold, type MemberRole, type MyHouseholdMember } from '../../api/residency'
import { Alert } from '../../components/Alert'
import { PeriodBadge, StatusBadge } from '../../components/Badge'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { formatCount, formatDate, formatPeriod } from '../../lib/format'
import { compareDate, compareText, compareVietnameseName, matchesOptions, matchesText, sortItems, type SortState } from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'

const ROLES: readonly MemberRole[] = ['HEAD', 'MEMBER']

const MY_MEMBER_COMPARATORS = {
  fullName: (a: MyHouseholdMember, b: MyHouseholdMember) => compareVietnameseName(a.fullName, b.fullName),
  role: (a: MyHouseholdMember, b: MyHouseholdMember) => compareText(a.role, b.role),
  relationshipToHead: (a: MyHouseholdMember, b: MyHouseholdMember) => compareText(a.relationshipToHead, b.relationshipToHead),
  validFrom: (a: MyHouseholdMember, b: MyHouseholdMember) => compareDate(a.validFrom, b.validFrom),
}

/**
 * Hộ gia đình hiện tại của cư dân (BM-008b): mọi thành viên đang hiệu lực (HEAD hoặc MEMBER)
 * thuộc hộ ACTIVE đều xem được thông tin hộ, danh sách thành viên hiện tại và căn hộ đang cư trú.
 * Server tự xác định personId từ JWT; client không gửi ID.
 */
export function MyHouseholdPage() {
  const { t } = useTranslation()
  usePageTitle('nav.myHousehold')
  const query = useQuery(() => getMyHousehold(), [])
  const [sort, setSort] = useState<SortState>(null)
  const [nameFilter, setNameFilter] = useState('')
  const [roleFilter, setRoleFilter] = useState<string[]>([])
  const roleOptions = ROLES.map((value) => ({ value, label: t(`enum.MemberRole.${value}`) }))

  return (
    <div className="bm-stack" style={{ gap: 20 }}>
      <PageHeader title={t('nav.myHousehold')} description={t('myHousehold.description')} />
      <QueryContent query={query}>
        {(data) => {
          const household = data.household ?? null
          if (!data.inHousehold || !household) {
            return (
              <Alert tone="info">
                <strong>{t('myHousehold.notInHouseholdTitle')}</strong>
                <p style={{ margin: '6px 0 0' }}>{t('myHousehold.notInHouseholdBody')}</p>
              </Alert>
            )
          }

          const head = data.members.find((member) => member.role === 'HEAD') ?? null
          const occupancy = data.currentOccupancy ?? null

          return (
            <div className="bm-stack" style={{ gap: 20 }}>
              <section className="bm-card" aria-labelledby="my-household-info">
                <div className="bm-card__header">
                  <h2 id="my-household-info" className="bm-card__title">
                    <span className="bm-row" style={{ gap: 10 }}>
                      <span>{household.householdCode}</span>
                      <StatusBadge status={household.status} label={t(`enum.HouseholdStatus.${household.status}`)} />
                      {data.myRole && <span className="bm-chip">{t(`enum.MemberRole.${data.myRole}`)}</span>}
                    </span>
                  </h2>
                </div>
                <dl className="bm-dl bm-card__body">
                  <div>
                    <dt>{t('households.head')}</dt>
                    <dd>{head?.fullName ?? '—'}</dd>
                  </div>
                  <div>
                    <dt>{t('households.headSince')}</dt>
                    <dd className="bm-tabular">{formatDate(household.validFrom)}</dd>
                  </div>
                  <div>
                    <dt>{t('myHousehold.myRole')}</dt>
                    <dd>{data.myRole ? t(`enum.MemberRole.${data.myRole}`) : '—'}</dd>
                  </div>
                  <div>
                    <dt>{t('myHousehold.memberCount')}</dt>
                    <dd className="bm-tabular">{formatCount(data.members.length)}</dd>
                  </div>
                </dl>
              </section>

              <section className="bm-card" aria-labelledby="my-household-residence">
                <div className="bm-card__header">
                  <h2 id="my-household-residence" className="bm-card__title">
                    {t('myHousehold.residenceTitle')}
                  </h2>
                </div>
                {occupancy ? (
                  <dl className="bm-dl bm-card__body">
                    <div>
                      <dt>{t('units.unitCode')}</dt>
                      <dd style={{ fontWeight: 700, color: 'var(--bm-heading)' }}>{occupancy.unitCode}</dd>
                    </div>
                    <div>
                      <dt>{t('units.unitType')}</dt>
                      <dd>{t(`enum.UnitType.${occupancy.unitType}`)}</dd>
                    </div>
                    <div>
                      <dt>{t('period.effective')}</dt>
                      <dd className="bm-tabular">{formatPeriod(occupancy.validFrom, occupancy.validTo ?? null)}</dd>
                    </div>
                    <div>
                      <dt>{t('period.status')}</dt>
                      <dd>
                        <PeriodBadge validFrom={occupancy.validFrom} validTo={occupancy.validTo ?? null} />
                      </dd>
                    </div>
                  </dl>
                ) : (
                  <div className="bm-card__body">
                    <p className="bm-muted">{t('myHousehold.noOccupancy')}</p>
                  </div>
                )}
              </section>

              <section className="bm-card" aria-labelledby="my-household-members">
                <div className="bm-card__header">
                  <h2 id="my-household-members" className="bm-card__title">
                    {t('myHousehold.membersTitle')}
                  </h2>
                </div>
                <div className="bm-table-wrap">
                  <table className="bm-table" style={{ minWidth: 680 }}>
                    <caption>{t('myHousehold.membersCaption', { total: data.members.length })}</caption>
                    <thead>
                      <tr>
                        <ColumnHeader
                          label={t('person.fullName')}
                          columnKey="fullName"
                          sortMode="name"
                          sort={sort}
                          onSort={setSort}
                          filter={{ kind: 'text', value: nameFilter, onChange: setNameFilter }}
                        />
                        <ColumnHeader
                          label={t('members.role')}
                          columnKey="role"
                          sortMode="text"
                          sort={sort}
                          onSort={setSort}
                          filter={{ kind: 'options', options: roleOptions, selected: roleFilter, onChange: setRoleFilter }}
                        />
                        <th scope="col">{t('members.relationship')}</th>
                        <ColumnHeader label={t('period.effective')} columnKey="validFrom" sortMode="date" sort={sort} onSort={setSort} />
                      </tr>
                    </thead>
                    <tbody>
                      {sortItems(
                        data.members.filter(
                          (member) => matchesText(member.fullName, nameFilter) && matchesOptions(member.role, roleFilter),
                        ),
                        sort,
                        MY_MEMBER_COMPARATORS,
                      ).map((member) => {
                        const isSelf = data.myMembershipId != null && member.membershipId === data.myMembershipId
                        return (
                          <tr key={member.membershipId}>
                            <th scope="row">
                              <span className="bm-row" style={{ gap: 8 }}>
                                <span>{member.fullName ?? `#${member.personId}`}</span>
                                {isSelf && <span className="bm-chip">{t('myHousehold.youTag')}</span>}
                              </span>
                            </th>
                            <td>{t(`enum.MemberRole.${member.role}`)}</td>
                            <td>{member.relationshipToHead || '—'}</td>
                            <td className="bm-tabular">{formatPeriod(member.validFrom, member.validTo ?? null)}</td>
                          </tr>
                        )
                      })}
                    </tbody>
                  </table>
                </div>
                <div className="bm-card__body">
                  <p className="bm-hint">{t('myHousehold.editByManager')}</p>
                </div>
              </section>
            </div>
          )
        }}
      </QueryContent>
    </div>
  )
}
