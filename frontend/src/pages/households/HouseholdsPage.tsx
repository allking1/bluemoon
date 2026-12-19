import { useRef, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router'
import type { Person } from '../../api/identity'
import { createHousehold, searchHouseholds, type HouseholdStatus } from '../../api/residency'
import { useIsManager } from '../../auth/useRoles'
import { StatusBadge } from '../../components/Badge'
import { FormDialog } from '../../components/Dialog'
import { DateField, SelectField, TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { PersonPicker } from '../../components/pickers'
import { QueryContent } from '../../components/QueryStates'
import { PersonName } from '../../components/refs'
import { todayIso } from '../../lib/dates'
import { formatDate } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { first, hasErrors, maxLength, required, requiredDate } from '../../lib/validation'

const STATUSES: readonly HouseholdStatus[] = ['ACTIVE', 'CLOSED']

export function HouseholdsPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.households')
  const canWrite = useIsManager()
  const navigate = useNavigate()
  const [draft, setDraft] = useState<{ householdCode: string; status: HouseholdStatus | '' }>({ householdCode: '', status: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [creating, setCreating] = useState(false)
  const households = useQuery(
    () => searchHouseholds({ householdCode: filters.householdCode.trim(), status: filters.status, page, size: pageSize }),
    [filters.householdCode, filters.status, page, pageSize],
  )

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

  return (
    <div>
      <PageHeader
        title={t('nav.households')}
        description={t('households.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setCreating(true)}>
              {t('households.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={applyFilters} role="search">
          <TextField label={t('households.householdCode')} value={draft.householdCode} onChange={(householdCode) => setDraft({ ...draft, householdCode })} />
          <SelectField<HouseholdStatus>
            label={t('households.status')}
            value={draft.status}
            onChange={(status) => setDraft({ ...draft, status })}
            options={STATUSES.map((value) => ({ value, label: t(`enum.HouseholdStatus.${value}`) }))}
            placeholder={t('form.all')}
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.apply')}
          </button>
        </form>
        <QueryContent query={households} isEmpty={(data) => data.items.length === 0} empty={t('households.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 720 }}>
                  <caption>{t('households.caption', { total: data.totalElements })}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('households.householdCode')}</th>
                      <th scope="col">{t('households.head')}</th>
                      <th scope="col">{t('households.headSince')}</th>
                      <th scope="col">{t('households.status')}</th>
                      <th scope="col">{t('households.closedOn')}</th>
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((household) => (
                      <tr key={household.householdId}>
                        <th scope="row">
                          <Link to={`/households/${household.householdId}`} style={{ textDecoration: 'none' }}>
                            {household.householdCode}
                          </Link>
                        </th>
                        <td>{household.headPersonId ? <PersonName id={household.headPersonId} /> : '—'}</td>
                        <td className="bm-tabular">{formatDate(household.validFrom)}</td>
                        <td>
                          <StatusBadge status={household.status} label={t(`enum.HouseholdStatus.${household.status}`)} />
                        </td>
                        <td className="bm-tabular">{formatDate(household.closedOn)}</td>
                        <td className="bm-actions">
                          <Link to={`/households/${household.householdId}`}>
                            {t('common.view')}
                            <span className="sr-only"> {household.householdCode}</span>
                          </Link>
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
      {creating && <CreateHouseholdDialog onClose={() => setCreating(false)} onCreated={(id) => navigate(`/households/${id}`)} />}
    </div>
  )
}

/** Tạo hộ cùng chủ hộ ban đầu trong một transaction; ngày bắt đầu có thể ở quá khứ hoặc tương lai (BM-008). */
function CreateHouseholdDialog({ onClose, onCreated }: { onClose: () => void; onCreated: (id: number) => void }) {
  const { t } = useTranslation()
  const [code, setCode] = useState('')
  const [head, setHead] = useState<Person | null>(null)
  const [validFrom, setValidFrom] = useState(todayIso())
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  // Ref thay vì state: onDone chạy ngay sau onSubmit, trước khi state kịp cập nhật.
  const createdId = useRef<number | null>(null)

  return (
    <FormDialog
      title={t('households.createTitle')}
      submitLabel={t('households.create')}
      onClose={onClose}
      onDone={() => createdId.current !== null && onCreated(createdId.current)}
      validate={() => {
        const result = {
          code: first(required(code), maxLength(code, 40)),
          head: head ? null : t('validation.selectPerson'),
          validFrom: requiredDate(validFrom),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!head) return
        const created = await createHousehold({ householdCode: code.trim(), headPersonId: head.id, validFrom })
        createdId.current = created.householdId
      }}
    >
      <TextField label={t('households.householdCode')} value={code} onChange={setCode} error={errors.code} />
      <PersonPicker label={t('households.head')} value={head} onChange={setHead} error={errors.head} />
      <DateField label={t('households.headSince')} value={validFrom} onChange={setValidFrom} error={errors.validFrom} hint={t('households.anyDateHint')} />
    </FormDialog>
  )
}
