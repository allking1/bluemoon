import { useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { searchPersons, type Person } from '../../api/identity'
import { useCanWritePersons } from '../../auth/useRoles'
import { TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatDate } from '../../lib/format'
import { usePageTitle } from '../../lib/usePageTitle'
import { usePageSize } from '../../lib/pageSize'
import { useQuery } from '../../lib/useQuery'
import { PersonFormDialog } from './PersonFormDialog'

/** Hồ sơ người dùng chung cho cư dân, chủ hộ, chủ sở hữu, người chịu phí. MANAGER/ADMIN sửa, kế toán chỉ xem. */
export function PersonsPage() {
  const { t } = useTranslation()
  const pageSize = usePageSize()
  usePageTitle('nav.persons')
  const canWrite = useCanWritePersons()
  const [draft, setDraft] = useState({ fullName: '', identityNumber: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState<Person | 'new' | null>(null)
  const persons = useQuery(
    () => searchPersons({ fullName: filters.fullName.trim(), identityNumber: filters.identityNumber.trim(), page, size: pageSize }),
    [filters.fullName, filters.identityNumber, page, pageSize],
  )

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

  return (
    <div>
      <PageHeader
        title={t('nav.persons')}
        description={t('persons.description')}
        actions={
          canWrite && (
            <button type="button" className="bm-btn bm-btn--primary" onClick={() => setEditing('new')}>
              {t('persons.create')}
            </button>
          )
        }
      />
      <section className="bm-card">
        <form className="bm-filters" onSubmit={applyFilters} role="search">
          <TextField label={t('person.fullName')} value={draft.fullName} onChange={(fullName) => setDraft({ ...draft, fullName })} />
          <TextField
            label={t('person.identityNumber')}
            value={draft.identityNumber}
            onChange={(identityNumber) => setDraft({ ...draft, identityNumber })}
            inputMode="numeric"
          />
          <button type="submit" className="bm-btn bm-btn--secondary">
            {t('common.search')}
          </button>
        </form>
        <QueryContent query={persons} isEmpty={(data) => data.items.length === 0} empty={t('persons.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 820 }}>
                  <caption>{t('persons.caption')}</caption>
                  <thead>
                    <tr>
                      <th scope="col">{t('person.fullName')}</th>
                      <th scope="col">{t('person.dateOfBirth')}</th>
                      <th scope="col">{t('person.gender')}</th>
                      <th scope="col">{t('person.identityNumber')}</th>
                      <th scope="col">{t('person.phoneNumber')}</th>
                      <th scope="col">{t('person.email')}</th>
                      {canWrite && (
                        <th scope="col" className="bm-actions">
                          {t('common.actions')}
                        </th>
                      )}
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((person) => (
                      <tr key={person.id}>
                        <th scope="row">
                          {person.fullName} <span className="bm-muted bm-tabular">#{person.id}</span>
                        </th>
                        <td className="bm-tabular">{formatDate(person.dateOfBirth)}</td>
                        <td>{person.gender ? t(`enum.Gender.${person.gender}`) : '—'}</td>
                        <td className="bm-tabular">{person.identityNumber ?? '—'}</td>
                        <td className="bm-tabular">{person.phoneNumber ?? '—'}</td>
                        <td>{person.email ?? '—'}</td>
                        {canWrite && (
                          <td className="bm-actions">
                            <button type="button" className="bm-btn bm-btn--link" onClick={() => setEditing(person)}>
                              {t('common.edit')}
                              <span className="sr-only"> {person.fullName}</span>
                            </button>
                          </td>
                        )}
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
      {editing !== null && (
        <PersonFormDialog
          person={editing === 'new' ? undefined : editing}
          onClose={() => {
            setEditing(null)
            persons.reload() // sau xung đột phiên bản, lần sửa tiếp theo dùng version mới
          }}
          onSaved={() => persons.reload()}
        />
      )}
    </div>
  )
}
