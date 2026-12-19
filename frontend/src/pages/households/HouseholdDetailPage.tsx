import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams, useSearchParams } from 'react-router'
import { closeHousehold, getHousehold } from '../../api/residency'
import { useIsManager } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { DateField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { TabPanel, Tabs } from '../../components/Tabs'
import { todayIso } from '../../lib/dates'
import { formatDate, formatDateTime } from '../../lib/format'
import { householdLookup } from '../../lib/lookups'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { first, notFuture, requiredDate } from '../../lib/validation'
import { NotFoundContent } from '../NotFoundPage'
import { ParkingCardsPanel } from '../parking/ParkingCardsPage'
import { HistoryTab } from './HistoryTab'
import { MembersTab } from './MembersTab'
import { ResidenceTab } from './ResidenceTab'

type TabId = 'members' | 'residence' | 'history' | 'parking'
const TAB_IDS: readonly TabId[] = ['members', 'residence', 'history', 'parking']

export function HouseholdDetailPage() {
  const { householdId } = useParams()
  const id = Number(householdId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <HouseholdDetail key={id} id={id} />
}

function HouseholdDetail({ id }: { id: number }) {
  const { t } = useTranslation()
  usePageTitle('households.detailTitle')
  const canWrite = useIsManager()
  const [params, setParams] = useSearchParams()
  const tabParam = params.get('tab') as TabId | null
  const tab: TabId = tabParam && TAB_IDS.includes(tabParam) ? tabParam : 'members'
  const [closing, setClosing] = useState(false)
  const [version, setVersion] = useState(0)
  const household = useQuery(() => getHousehold(id), [id])

  // Mọi thay đổi (thành viên, cư trú, hủy lịch) đều có thể đổi chủ hộ hiện tại và các tab khác.
  const refresh = () => {
    householdLookup.invalidate(id)
    household.reload()
    setVersion((value) => value + 1)
  }

  return (
    <QueryContent query={household}>
      {(data) => {
        const writable = canWrite && data.status === 'ACTIVE'
        return (
          <div className="bm-stack" style={{ gap: 20 }}>
            <PageHeader
              breadcrumb={
                <>
                  <Link to="/households">{t('nav.households')}</Link> › {data.householdCode}
                </>
              }
              title={
                <span className="bm-row" style={{ gap: 12 }}>
                  {data.householdCode}
                  <StatusBadge status={data.status} label={t(`enum.HouseholdStatus.${data.status}`)} />
                </span>
              }
              actions={
                writable && (
                  <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setClosing(true)}>
                    {t('households.close')}
                  </button>
                )
              }
            />

            <section className="bm-card" aria-labelledby="household-info">
              <div className="bm-card__header">
                <h2 id="household-info" className="bm-card__title">
                  {t('households.info')}
                </h2>
              </div>
              <dl className="bm-dl bm-card__body">
                <div>
                  <dt>{t('households.head')}</dt>
                  <dd>{data.headPersonId ? <PersonName id={data.headPersonId} /> : '—'}</dd>
                </div>
                <div>
                  <dt>{t('households.headSince')}</dt>
                  <dd className="bm-tabular">{formatDate(data.validFrom)}</dd>
                </div>
                <div>
                  <dt>{t('households.closedOn')}</dt>
                  <dd className="bm-tabular">{formatDate(data.closedOn)}</dd>
                </div>
                <div>
                  <dt>{t('common.createdAt')}</dt>
                  <dd className="bm-tabular">{formatDateTime(data.createdAt)}</dd>
                </div>
              </dl>
            </section>

            <div>
              <Tabs<TabId>
                label={t('households.detailTabs')}
                idPrefix="household"
                active={tab}
                onChange={(next) => setParams({ tab: next }, { replace: true })}
                tabs={[
                  { id: 'members', label: t('members.tab') },
                  { id: 'residence', label: t('residence.tab') },
                  { id: 'history', label: t('history.tab') },
                  { id: 'parking', label: t('parking.title') },
                ]}
              />
              <TabPanel id={tab} idPrefix="household">
                {tab === 'members' && <MembersTab key={version} household={data} writable={writable} onChanged={refresh} />}
                {tab === 'residence' && <ResidenceTab key={version} household={data} writable={writable} onChanged={refresh} />}
                {tab === 'parking' && <ParkingCardsPanel householdId={id} canIssue={writable} />}
                {tab === 'history' && <HistoryTab key={version} household={data} writable={writable} onChanged={refresh} />}
              </TabPanel>
            </div>

            {closing && <CloseHouseholdDialog householdId={data.householdId} code={data.householdCode} onClose={() => setClosing(false)} onDone={refresh} />}
          </div>
        )
      }}
    </QueryContent>
  )
}

/** Đóng hộ: kết thúc mọi thành viên đang mở; phải rời căn trước (BM-008c, BM-009). */
function CloseHouseholdDialog({ householdId, code, onClose, onDone }: { householdId: number; code: string; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const today = todayIso()
  const [closedOn, setClosedOn] = useState(todayIso())
  const [error, setError] = useState<string | null>(null)
  return (
    <FormDialog
      title={t('households.closeTitle', { code })}
      submitLabel={t('households.close')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = first(requiredDate(closedOn), notFuture(closedOn))
        setError(result)
        return result === null
      }}
      onSubmit={async () => {
        await closeHousehold(householdId, closedOn)
      }}
    >
      <Alert tone="warning">{t('households.closeWarning')}</Alert>
      {closedOn && closedOn < today && <Alert tone="warning">{t('households.backdatedCloseWarning')}</Alert>}
      <DateField label={t('households.closedOn')} value={closedOn} onChange={setClosedOn} error={error} max={today} hint={t('households.closedOnHint')} />
    </FormDialog>
  )
}
