import { useMemo, useState, type FormEvent } from 'react'
import { useTranslation } from 'react-i18next'
import { searchPersons, type Gender, type Person } from '../../api/identity'
import { useCanWritePersons } from '../../auth/useRoles'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { QueryContent } from '../../components/QueryStates'
import { formatDate } from '../../lib/format'
import {
  compareDate,
  compareText,
  compareVietnameseName,
  matchesDateRange,
  matchesOptions,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { PersonFormDialog } from './PersonFormDialog'

const GENDERS: readonly Gender[] = ['MALE', 'FEMALE', 'OTHER', 'UNSPECIFIED']

const PERSON_COMPARATORS = {
  fullName: (a: Person, b: Person) => compareVietnameseName(a.fullName, b.fullName),
  dateOfBirth: (a: Person, b: Person) => compareDate(a.dateOfBirth, b.dateOfBirth),
  gender: (a: Person, b: Person) => compareText(a.gender, b.gender),
  identityNumber: (a: Person, b: Person) => compareText(a.identityNumber, b.identityNumber),
  phoneNumber: (a: Person, b: Person) => compareText(a.phoneNumber, b.phoneNumber),
  email: (a: Person, b: Person) => compareText(a.email, b.email),
}

/** Hồ sơ người dùng chung cho cư dân, chủ hộ, chủ sở hữu, người chịu phí. MANAGER/ADMIN sửa, kế toán chỉ xem. */
export function PersonsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.persons')
  const canWrite = useCanWritePersons()
  const [draft, setDraft] = useState({ fullName: '', identityNumber: '' })
  const [filters, setFilters] = useState(draft)
  const [page, setPage] = useState(0)
  const [editing, setEditing] = useState<Person | 'new' | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [dobRange, setDobRange] = useState<DateRange>({ from: '', to: '' })
  const [genderFilter, setGenderFilter] = useState<string[]>([])
  const [phoneFilter, setPhoneFilter] = useState('')
  const [emailFilter, setEmailFilter] = useState('')

  const hasClientFilter = Boolean(dobRange.from || dobRange.to || genderFilter.length > 0 || phoneFilter.trim() || emailFilter.trim())

  const persons = useHybridPagedTable<Person>({
    fetchPage: (p, size) =>
      searchPersons({ fullName: filters.fullName.trim(), identityNumber: filters.identityNumber.trim(), page: p, size }),
    deps: [filters.fullName, filters.identityNumber],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([dobRange, genderFilter, phoneFilter, emailFilter]),
    clientFilter: (person) =>
      matchesDateRange(person.dateOfBirth, dobRange) &&
      matchesOptions(person.gender, genderFilter) &&
      matchesText(person.phoneNumber, phoneFilter) &&
      matchesText(person.email, emailFilter),
    comparators: PERSON_COMPARATORS,
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setPage(0)
    setFilters(draft)
  }

  function updateFullName(fullName: string) {
    setPage(0)
    setDraft((d) => ({ ...d, fullName }))
    setFilters((f) => ({ ...f, fullName }))
  }

  function updateIdentity(identityNumber: string) {
    setPage(0)
    setDraft((d) => ({ ...d, identityNumber }))
    setFilters((f) => ({ ...f, identityNumber }))
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setDraft({ fullName: '', identityNumber: '' })
    setFilters({ fullName: '', identityNumber: '' })
    setDobRange({ from: '', to: '' })
    setGenderFilter([])
    setPhoneFilter('')
    setEmailFilter('')
  }

  const genderOptions = GENDERS.map((value) => ({ value, label: t(`enum.Gender.${value}`) }))

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (filters.fullName.trim()) list.push({ id: 'fullName', label: `${t('person.fullName')}: ${filters.fullName.trim()}`, onRemove: () => updateFullName('') })
    if (dobRange.from || dobRange.to) list.push({ id: 'dob', label: `${t('person.dateOfBirth')}: ${dobRange.from || '…'} – ${dobRange.to || '…'}`, onRemove: () => { setPage(0); setDobRange({ from: '', to: '' }) } })
    if (genderFilter.length > 0) list.push({ id: 'gender', label: `${t('person.gender')}: ${genderFilter.map((v) => t(`enum.Gender.${v as Gender}`)).join(', ')}`, onRemove: () => { setPage(0); setGenderFilter([]) } })
    if (filters.identityNumber.trim()) list.push({ id: 'idNum', label: `${t('person.identityNumber')}: ${filters.identityNumber.trim()}`, onRemove: () => updateIdentity('') })
    if (phoneFilter.trim()) list.push({ id: 'phone', label: `${t('person.phoneNumber')}: ${phoneFilter.trim()}`, onRemove: () => { setPage(0); setPhoneFilter('') } })
    if (emailFilter.trim()) list.push({ id: 'email', label: `${t('person.email')}: ${emailFilter.trim()}`, onRemove: () => { setPage(0); setEmailFilter('') } })
    if (sort) {
      const colLabel: Record<string, string> = {
        fullName: t('person.fullName'),
        dateOfBirth: t('person.dateOfBirth'),
        gender: t('person.gender'),
        identityNumber: t('person.identityNumber'),
        phoneNumber: t('person.phoneNumber'),
        email: t('person.email'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [filters, dobRange, genderFilter, phoneFilter, emailFilter, sort, t])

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
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={persons} isEmpty={(data) => data.items.length === 0} empty={t('persons.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 820 }}>
                  <caption>{t('persons.caption')}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('person.fullName')}
                        columnKey="fullName"
                        sortMode="name"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.fullName, onChange: updateFullName }}
                      />
                      <ColumnHeader
                        label={t('person.dateOfBirth')}
                        columnKey="dateOfBirth"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: dobRange.from, to: dobRange.to, onChange: (from, to) => { setPage(0); setDobRange({ from, to }) } }}
                      />
                      <ColumnHeader
                        label={t('person.gender')}
                        columnKey="gender"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'options', options: genderOptions, selected: genderFilter, onChange: (next) => { setPage(0); setGenderFilter(next) } }}
                      />
                      <ColumnHeader
                        label={t('person.identityNumber')}
                        columnKey="identityNumber"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: filters.identityNumber, inputMode: 'numeric', onChange: updateIdentity }}
                      />
                      <ColumnHeader
                        label={t('person.phoneNumber')}
                        columnKey="phoneNumber"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: phoneFilter, inputMode: 'numeric', onChange: (v) => { setPage(0); setPhoneFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('person.email')}
                        columnKey="email"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: emailFilter, onChange: (v) => { setPage(0); setEmailFilter(v) } }}
                      />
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
