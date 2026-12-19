import { useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { Person } from '../../api/identity'
import { approveVerification, pendingVerifications, rejectVerification, type VerificationRequest } from '../../api/identity'
import { ActiveFilterBar, type FilterChip } from '../../components/ActiveFilterBar'
import { Alert } from '../../components/Alert'
import { ColumnHeader } from '../../components/ColumnFilterHeader'
import { FormDialog } from '../../components/Dialog'
import { TextField } from '../../components/form'
import { PageHeader } from '../../components/PageHeader'
import { Pagination } from '../../components/Pagination'
import { PersonPicker } from '../../components/pickers'
import { QueryContent } from '../../components/QueryStates'
import { businessDateOf } from '../../lib/dates'
import { formatDateTime } from '../../lib/format'
import {
  compareDate,
  compareText,
  compareVietnameseName,
  matchesDateRange,
  matchesText,
  type DateRange,
  type SortState,
} from '../../lib/tableSort'
import { usePageTitle } from '../../lib/usePageTitle'
import { useHybridPagedTable } from '../../lib/useTableData'
import { notifyVerificationsChanged } from '../../lib/events'
import { blankToNull, first, hasErrors, maxLength, required } from '../../lib/validation'
import { PersonFormDialog } from '../persons/PersonFormDialog'

type Action = { kind: 'approve' | 'reject'; request: VerificationRequest }

const VERIFICATION_COMPARATORS = {
  claimedFullName: (a: VerificationRequest, b: VerificationRequest) => compareVietnameseName(a.claimedFullName, b.claimedFullName),
  claimedUnitCode: (a: VerificationRequest, b: VerificationRequest) => compareText(a.claimedUnitCode, b.claimedUnitCode),
  username: (a: VerificationRequest, b: VerificationRequest) => compareText(a.username, b.username),
  submittedAt: (a: VerificationRequest, b: VerificationRequest) => compareDate(a.submittedAt, b.submittedAt),
}

/** ADMIN đối chiếu đơn tự khai với hồ sơ Person rồi duyệt hoặc từ chối (identity mục 3, L-06). */
export function VerificationsPage() {
  const { t } = useTranslation()
  usePageTitle('nav.verifications')
  const [page, setPage] = useState(0)
  const [action, setAction] = useState<Action | null>(null)
  const [sort, setSort] = useState<SortState>(null)
  const [nameFilter, setNameFilter] = useState('')
  const [unitFilter, setUnitFilter] = useState('')
  const [usernameFilter, setUsernameFilter] = useState('')
  const [submittedRange, setSubmittedRange] = useState<DateRange>({ from: '', to: '' })

  const hasClientFilter = Boolean(nameFilter.trim() || unitFilter.trim() || usernameFilter.trim() || submittedRange.from || submittedRange.to)

  const pending = useHybridPagedTable<VerificationRequest>({
    fetchPage: (p, size) => pendingVerifications(p, size),
    deps: [],
    page,
    sort,
    hasClientFilter,
    clientFilterKey: JSON.stringify([nameFilter, unitFilter, usernameFilter, submittedRange]),
    clientFilter: (req) =>
      matchesText(req.claimedFullName, nameFilter) &&
      matchesText(req.claimedUnitCode, unitFilter) &&
      matchesText(req.username, usernameFilter) &&
      matchesDateRange(businessDateOf(req.submittedAt), submittedRange),
    comparators: VERIFICATION_COMPARATORS,
  })
  const done = () => {
    pending.reload()
    notifyVerificationsChanged()
  }

  function clearAll() {
    setPage(0)
    setSort(null)
    setNameFilter('')
    setUnitFilter('')
    setUsernameFilter('')
    setSubmittedRange({ from: '', to: '' })
  }

  const chips = useMemo<FilterChip[]>(() => {
    const list: FilterChip[] = []
    if (nameFilter.trim()) list.push({ id: 'name', label: `${t('verification.claimedFullName')}: ${nameFilter.trim()}`, onRemove: () => { setPage(0); setNameFilter('') } })
    if (unitFilter.trim()) list.push({ id: 'unit', label: `${t('verification.claimedUnitCode')}: ${unitFilter.trim()}`, onRemove: () => { setPage(0); setUnitFilter('') } })
    if (usernameFilter.trim()) list.push({ id: 'user', label: `${t('auth.login.username')}: ${usernameFilter.trim()}`, onRemove: () => { setPage(0); setUsernameFilter('') } })
    if (submittedRange.from || submittedRange.to) list.push({ id: 'submitted', label: `${t('verification.submittedAt')}: ${submittedRange.from || '…'} – ${submittedRange.to || '…'}`, onRemove: () => { setPage(0); setSubmittedRange({ from: '', to: '' }) } })
    if (sort) {
      const colLabel: Record<string, string> = {
        claimedFullName: t('verification.claimedFullName'),
        claimedUnitCode: t('verification.claimedUnitCode'),
        username: t('auth.login.username'),
        submittedAt: t('verification.submittedAt'),
      }
      list.push({ id: 'sort', label: `${colLabel[sort.key] ?? sort.key} ${sort.dir === 'asc' ? '↑' : '↓'}`, onRemove: () => setSort(null) })
    }
    return list
  }, [nameFilter, unitFilter, usernameFilter, submittedRange, sort, t])

  return (
    <div>
      <PageHeader title={t('nav.verifications')} description={t('verification.description')} />
      <section className="bm-card">
        <ActiveFilterBar chips={chips} onClearAll={clearAll} />
        <QueryContent query={pending} isEmpty={(data) => data.items.length === 0} empty={t('verification.empty')}>
          {(data) => (
            <>
              <div className="bm-table-wrap">
                <table className="bm-table" style={{ minWidth: 820 }}>
                  <caption>{t('verification.caption')}</caption>
                  <thead>
                    <tr>
                      <ColumnHeader
                        label={t('verification.claimedFullName')}
                        columnKey="claimedFullName"
                        sortMode="name"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: nameFilter, onChange: (v) => { setPage(0); setNameFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('verification.claimedUnitCode')}
                        columnKey="claimedUnitCode"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: unitFilter, onChange: (v) => { setPage(0); setUnitFilter(v) } }}
                      />
                      <ColumnHeader
                        label={t('auth.login.username')}
                        columnKey="username"
                        sortMode="text"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'text', value: usernameFilter, onChange: (v) => { setPage(0); setUsernameFilter(v) } }}
                      />
                      <th scope="col">{t('profile.accountId')}</th>
                      <ColumnHeader
                        label={t('verification.submittedAt')}
                        columnKey="submittedAt"
                        sortMode="date"
                        sort={sort}
                        onSort={(next) => { setPage(0); setSort(next) }}
                        filter={{ kind: 'dateRange', from: submittedRange.from, to: submittedRange.to, onChange: (from, to) => { setPage(0); setSubmittedRange({ from, to }) } }}
                      />
                      <th scope="col" className="bm-actions">
                        {t('common.actions')}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {data.items.map((request) => (
                      <tr key={request.requestId}>
                        <th scope="row">{request.claimedFullName}</th>
                        <td>{request.claimedUnitCode ?? '—'}</td>
                        <td>{request.username}</td>
                        <td className="bm-tabular">#{request.accountId}</td>
                        <td className="bm-tabular">{formatDateTime(request.submittedAt)}</td>
                        <td className="bm-actions">
                          <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ kind: 'approve', request })}>
                            {t('verification.approve')}
                            <span className="sr-only"> {request.claimedFullName}</span>
                          </button>
                          <button type="button" className="bm-btn bm-btn--link" onClick={() => setAction({ kind: 'reject', request })}>
                            {t('verification.reject')}
                            <span className="sr-only"> {request.claimedFullName}</span>
                          </button>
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
      {action?.kind === 'approve' && <ApproveDialog request={action.request} onClose={() => setAction(null)} onDone={done} />}
      {action?.kind === 'reject' && <RejectDialog request={action.request} onClose={() => setAction(null)} onDone={done} />}
    </div>
  )
}

function ClaimSummary({ request }: { request: VerificationRequest }) {
  const { t } = useTranslation()
  return (
    <dl className="bm-dl">
      <div>
        <dt>{t('verification.claimedFullName')}</dt>
        <dd>{request.claimedFullName}</dd>
      </div>
      <div>
        <dt>{t('verification.claimedUnitCode')}</dt>
        <dd>{request.claimedUnitCode ?? '—'}</dd>
      </div>
      <div>
        <dt>{t('auth.login.username')}</dt>
        <dd>{request.username}</dd>
      </div>
    </dl>
  )
}

function ApproveDialog({ request, onClose, onDone }: { request: VerificationRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [person, setPerson] = useState<Person | null>(null)
  const [evidenceRef, setEvidenceRef] = useState('')
  const [reviewReason, setReviewReason] = useState<string>(t('verification.defaultReviewReason'))
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const [creatingPerson, setCreatingPerson] = useState(false)

  // Form tạo hồ sơ nằm ngoài form duyệt (HTML không cho lồng form); <dialog> thứ hai tự nổi lên trên.
  return (
    <>
    <FormDialog
      title={t('verification.approveTitle')}
      submitLabel={t('verification.approve')}
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          person: person ? null : t('validation.selectPerson'),
          evidenceRef: first(required(evidenceRef), maxLength(evidenceRef, 255)),
          reviewReason: first(required(reviewReason), maxLength(reviewReason, 255)),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!person) return
        await approveVerification(request.requestId, {
          matchedPersonId: person.id,
          evidenceRef: evidenceRef.trim(),
          reviewReason: reviewReason.trim(),
        })
      }}
    >
      <ClaimSummary request={request} />
      <PersonPicker
        label={t('verification.matchedPerson')}
        hint={t('verification.matchedPersonHint')}
        value={person}
        onChange={setPerson}
        error={errors.person}
        initialQuery={request.claimedFullName}
        extraAction={
          <p className="bm-hint">
            {t('verification.noPersonYet')}{' '}
            <button type="button" className="bm-btn bm-btn--link" onClick={() => setCreatingPerson(true)}>
              {t('verification.createPerson', { name: request.claimedFullName })}
            </button>
          </p>
        }
      />
      <TextField label={t('verification.evidenceRef')} value={evidenceRef} onChange={setEvidenceRef} error={errors.evidenceRef} hint={t('verification.evidenceHint')} />
      <TextField label={t('verification.reviewReason')} value={reviewReason} onChange={setReviewReason} error={errors.reviewReason} />
      <Alert tone="info">{t('verification.approveEffect')}</Alert>
    </FormDialog>
    {creatingPerson && (
      <PersonFormDialog
        initialFullName={request.claimedFullName}
        onClose={() => setCreatingPerson(false)}
        onSaved={(created) => setPerson(created)}
      />
    )}
    </>
  )
}

function RejectDialog({ request, onClose, onDone }: { request: VerificationRequest; onClose: () => void; onDone: () => void }) {
  const { t } = useTranslation()
  const [reviewReason, setReviewReason] = useState('')
  const [evidenceRef, setEvidenceRef] = useState('')
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={t('verification.rejectTitle')}
      submitLabel={t('verification.reject')}
      tone="danger"
      onClose={onClose}
      onDone={onDone}
      validate={() => {
        const result = {
          reviewReason: first(required(reviewReason), maxLength(reviewReason, 255)),
          evidenceRef: maxLength(evidenceRef, 255),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        await rejectVerification(request.requestId, { reviewReason: reviewReason.trim(), evidenceRef: blankToNull(evidenceRef) })
      }}
    >
      <ClaimSummary request={request} />
      <TextField label={t('verification.rejectReason')} value={reviewReason} onChange={setReviewReason} error={errors.reviewReason} hint={t('verification.rejectReasonHint')} />
      <TextField label={t('verification.evidenceRef')} value={evidenceRef} onChange={setEvidenceRef} error={errors.evidenceRef} optional />
    </FormDialog>
  )
}
