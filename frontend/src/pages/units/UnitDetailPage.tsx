import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useParams, useSearchParams } from 'react-router'
import { activateUnit, deleteUnit, getUnit, listBillingResponsibilities, type Unit } from '../../api/property'
import { useIsManager } from '../../auth/useRoles'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { PageHeader } from '../../components/PageHeader'
import { QueryContent } from '../../components/QueryStates'
import { TabPanel, Tabs } from '../../components/Tabs'
import { todayIso } from '../../lib/dates'
import { formatArea, formatDateTime } from '../../lib/format'
import { unitLookup } from '../../lib/lookups'
import { usePageTitle } from '../../lib/usePageTitle'
import { useQuery } from '../../lib/useQuery'
import { NotFoundContent } from '../NotFoundPage'
import { BillingTab } from './BillingTab'
import { OwnershipTab } from './OwnershipTab'
import { UnitFormDialog } from './UnitFormDialog'
import { UnitInvoicesTab } from './UnitInvoicesTab'
import { UnitResidentsTab } from './UnitResidentsTab'

type TabId = 'ownership' | 'billing' | 'residents' | 'invoices'
const TAB_IDS: readonly TabId[] = ['ownership', 'billing', 'residents', 'invoices']

/** Hồ sơ căn: thông tin, sở hữu, người chịu phí, hộ đang ở (xem theo ngày hiệu lực) và hóa đơn. */
export function UnitDetailPage() {
  const { unitId } = useParams()
  const id = Number(unitId)
  if (!Number.isInteger(id) || id <= 0) return <NotFoundContent />
  return <UnitDetail key={id} id={id} />
}

function UnitDetail({ id }: { id: number }) {
  const { t } = useTranslation()
  usePageTitle('units.detailTitle')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [params, setParams] = useSearchParams()
  const tabParam = params.get('tab') as TabId | null
  const tab: TabId = tabParam && TAB_IDS.includes(tabParam) ? tabParam : 'ownership'
  const [dialog, setDialog] = useState<'edit' | 'activate' | 'delete' | null>(null)
  const [changes, setChanges] = useState(0)
  const unit = useQuery(() => getUnit(id), [id])
  // Người chịu phí hôm nay, để cảnh báo căn ACTIVE chưa có ai chịu phí (sẽ không phát hành được hóa đơn, L-09).
  const billingToday = useQuery(() => listBillingResponsibilities(id, todayIso()), [id, changes])

  const refresh = () => {
    unitLookup.invalidate(id)
    unit.reload()
    setChanges((value) => value + 1)
  }

  return (
    <QueryContent query={unit}>
      {(data) => (
        <div className="bm-stack" style={{ gap: 20 }}>
          <PageHeader
            breadcrumb={
              <>
                <Link to="/units">{t('nav.units')}</Link> › {data.unitCode}
              </>
            }
            title={
              <span className="bm-row" style={{ gap: 12 }}>
                {data.unitCode}
                <StatusBadge status={data.status} label={t(`enum.UnitStatus.${data.status}`)} />
              </span>
            }
            actions={
              canWrite && (
                <>
                  <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('edit')}>
                    {t('common.edit')}
                  </button>
                  {data.status === 'DRAFT' && (
                    <>
                      <button type="button" className="bm-btn bm-btn--primary" onClick={() => setDialog('activate')}>
                        {t('units.activate')}
                      </button>
                      <button type="button" className="bm-btn bm-btn--secondary" onClick={() => setDialog('delete')}>
                        {t('units.delete')}
                      </button>
                    </>
                  )}
                </>
              )
            }
          />

          {data.status === 'ACTIVE' && billingToday.data?.length === 0 && (
            <Alert tone="warning">{t('units.noBillingWarning')}</Alert>
          )}

          <section className="bm-card" aria-labelledby="unit-info">
            <div className="bm-card__header">
              <h2 id="unit-info" className="bm-card__title">
                {t('units.info')}
              </h2>
            </div>
            <UnitInfo unit={data} />
          </section>

          <div>
            <Tabs<TabId>
              label={t('units.detailTabs')}
              idPrefix="unit"
              active={tab}
              onChange={(next) => setParams({ tab: next }, { replace: true })}
              tabs={[
                { id: 'ownership', label: t('ownership.tab') },
                { id: 'billing', label: t('billing.tab') },
                { id: 'residents', label: t('units.residentsTab') },
                { id: 'invoices', label: t('units.invoicesTab') },
              ]}
            />
            <TabPanel id={tab} idPrefix="unit">
              {tab === 'ownership' && <OwnershipTab unit={data} canWrite={canWrite} onChanged={refresh} />}
              {tab === 'billing' && <BillingTab unit={data} canWrite={canWrite} onChanged={refresh} />}
              {tab === 'residents' && <UnitResidentsTab unitId={data.id} />}
              {tab === 'invoices' && <UnitInvoicesTab unit={data} />}
            </TabPanel>
          </div>

          {dialog === 'edit' && (
            <UnitFormDialog
              unit={data}
              onClose={() => {
                setDialog(null)
                unit.reload() // sau xung đột phiên bản, lần sửa tiếp theo dùng version mới
              }}
              onSaved={refresh}
            />
          )}
          {dialog === 'activate' && (
            <FormDialog
              title={t('units.activateTitle', { code: data.unitCode })}
              submitLabel={t('units.activate')}
              onClose={() => setDialog(null)}
              validate={() => data.billableAreaM2 !== null}
              onSubmit={async () => {
                await activateUnit(data.id)
              }}
              onDone={refresh}
            >
              {data.billableAreaM2 === null ? (
                <Alert tone="warning">{t('units.activateNeedsArea')}</Alert>
              ) : (
                <p>{t('units.activateEffect')}</p>
              )}
            </FormDialog>
          )}
          {dialog === 'delete' && (
            <FormDialog
              title={t('units.deleteTitle', { code: data.unitCode })}
              submitLabel={t('units.delete')}
              tone="danger"
              onClose={() => setDialog(null)}
              onSubmit={async () => {
                await deleteUnit(data.id)
                unitLookup.invalidate(data.id)
              }}
              onDone={() => navigate('/units', { replace: true })}
            >
              <p>{t('units.deleteEffect')}</p>
            </FormDialog>
          )}
        </div>
      )}
    </QueryContent>
  )
}

function UnitInfo({ unit }: { unit: Unit }) {
  const { t } = useTranslation()
  return (
    <dl className="bm-dl bm-card__body">
      <div>
        <dt>{t('units.floor')}</dt>
        <dd className="bm-tabular">{unit.floorNumber}</dd>
      </div>
      <div>
        <dt>{t('units.unitType')}</dt>
        <dd>{t(`enum.UnitType.${unit.unitType}`)}</dd>
      </div>
      <div>
        <dt>{t('units.billableArea')}</dt>
        <dd className="bm-tabular">{formatArea(unit.billableAreaM2)}</dd>
      </div>
      <div>
        <dt>{t('units.activatedAt')}</dt>
        <dd>{formatDateTime(unit.activatedAt)}</dd>
      </div>
      <div>
        <dt>{t('units.createdAt')}</dt>
        <dd>{formatDateTime(unit.createdAt)}</dd>
      </div>
      <div>
        <dt>{t('units.version')}</dt>
        <dd className="bm-tabular">v{unit.version}</dd>
      </div>
    </dl>
  )
}
