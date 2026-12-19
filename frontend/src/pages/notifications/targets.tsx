// Chọn đối tượng nhận thông báo theo tầng và theo hộ, dựa trên dữ liệu thật của chung cư.
// Chỉ dùng cho MANAGER/ACCOUNTANT (được xem /units, /households); ADMIN dùng ô nhập ở form.
import { Fragment, useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { RoleCode } from '../../api/auth'
import { searchAccounts, searchPersons, type UserProfile } from '../../api/identity'
import type { ManagedNotification } from '../../api/notification'
import { fetchAllPages } from '../../api/page'
import { searchUnits } from '../../api/property'
import { listHouseholdOccupancies, listUnitOccupancies, searchHouseholds, type Household } from '../../api/residency'
import { Alert } from '../../components/Alert'
import { LoadingRows } from '../../components/QueryStates'
import { todayIso } from '../../lib/dates'
import { errorMessage } from '../../lib/errors'
import { accountLookup, householdLookup, personLookup, unitLookup } from '../../lib/lookups'
import { useCanReadPropertyAndResidency, useRoles } from '../../auth/useRoles'
import { useQuery } from '../../lib/useQuery'

const MAX_RESULTS = 20
const MAX_UNIT_MATCHES = 10

/** Các tầng đang có căn ACTIVE, kèm số căn của mỗi tầng; sắp tăng dần. */
function useActiveFloors() {
  return useQuery(async () => {
    const all = await fetchAllPages((page, size) => searchUnits({ status: 'ACTIVE', page, size }))
    const counts = new Map<number, number>()
    for (const unit of all.items) counts.set(unit.floorNumber, (counts.get(unit.floorNumber) ?? 0) + 1)
    return [...counts.entries()].sort((a, b) => a[0] - b[0]).map(([floor, units]) => ({ floor, units }))
  }, [])
}

/**
 * Lưới các tầng có thật (có căn đang hoạt động). Không gõ số tầng tự do nên không chọn được tầng không tồn tại.
 * Có chọn theo khoảng, chọn tất cả, bỏ chọn; luôn hiện tổng số tầng và số căn đã chọn.
 */
export function FloorTargets({ value, onChange, error }: { value: number[]; onChange: (floors: number[]) => void; error?: string | null }) {
  const { t } = useTranslation()
  const floors = useActiveFloors()
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')

  if (floors.error) return <Alert tone="danger">{errorMessage(floors.error)}</Alert>
  if (!floors.data) return <LoadingRows />
  const available = floors.data
  if (available.length === 0) return <Alert tone="info">{t('notifications.floorsNone')}</Alert>

  const selected = new Set(value)
  // Tầng đã lưu trong bản nháp nhưng nay không còn căn hoạt động: vẫn hiện để có thể bỏ.
  const stale = value.filter((floor) => !available.some((item) => item.floor === floor))
  const unitCount = available.filter((item) => selected.has(item.floor)).reduce((sum, item) => sum + item.units, 0)
  const sorted = (next: Iterable<number>) => [...new Set(next)].sort((a, b) => a - b)
  const toggle = (floor: number) => onChange(selected.has(floor) ? value.filter((item) => item !== floor) : sorted([...value, floor]))

  function addRange() {
    if (from === '' || to === '') return
    const low = Math.min(Number(from), Number(to))
    const high = Math.max(Number(from), Number(to))
    onChange(sorted([...value, ...available.filter((item) => item.floor >= low && item.floor <= high).map((item) => item.floor)]))
  }

  return (
    <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0, gap: 10 }}>
      <legend className="bm-label">{t('notifications.floors')}</legend>
      <p className="bm-hint" style={{ margin: 0 }}>
        {t('notifications.floorsPickHint')}
      </p>
      <div className="bm-row" style={{ gap: 8, alignItems: 'flex-end' }}>
        <label className="bm-stack" style={{ gap: 4 }}>
          <span className="bm-hint">{t('notifications.floorFrom')}</span>
          <select className="bm-select" value={from} onChange={(event) => setFrom(event.target.value)}>
            <option value="">—</option>
            {available.map((item) => (
              <option key={item.floor} value={item.floor}>
                {item.floor}
              </option>
            ))}
          </select>
        </label>
        <label className="bm-stack" style={{ gap: 4 }}>
          <span className="bm-hint">{t('notifications.floorTo')}</span>
          <select className="bm-select" value={to} onChange={(event) => setTo(event.target.value)}>
            <option value="">—</option>
            {available.map((item) => (
              <option key={item.floor} value={item.floor}>
                {item.floor}
              </option>
            ))}
          </select>
        </label>
        <button type="button" className="bm-btn bm-btn--secondary" onClick={addRange} disabled={from === '' || to === ''}>
          {t('notifications.floorAddRange')}
        </button>
        <button type="button" className="bm-btn bm-btn--link" onClick={() => onChange(available.map((item) => item.floor))}>
          {t('notifications.floorAll')}
        </button>
        <button type="button" className="bm-btn bm-btn--link" onClick={() => onChange([])} disabled={value.length === 0}>
          {t('notifications.floorNone')}
        </button>
      </div>
      <div className="bm-floor-grid">
        {available.map((item) => (
          <button
            key={item.floor}
            type="button"
            className="bm-floor"
            aria-pressed={selected.has(item.floor)}
            onClick={() => toggle(item.floor)}
          >
            <span className="bm-floor__name">{t('notifications.floorName', { floor: item.floor })}</span>
            <span className="bm-hint">{t('notifications.floorUnits', { count: item.units })}</span>
          </button>
        ))}
        {stale.map((floor) => (
          <button key={floor} type="button" className="bm-floor" aria-pressed onClick={() => toggle(floor)}>
            <span className="bm-floor__name">{t('notifications.floorName', { floor })}</span>
            <span className="bm-hint">{t('notifications.floorStale')}</span>
          </button>
        ))}
      </div>
      <p className="bm-hint" style={{ margin: 0 }} aria-live="polite">
        {value.length === 0 ? t('notifications.floorNoneSelected') : t('notifications.floorSummary', { floors: value.length, units: unitCount })}
      </p>
      {error && <p className="bm-field-error">{error}</p>}
    </fieldset>
  )
}

type HouseholdHit = { household: Household; unitCode: string | null }

/** Căn đang ở hôm nay của một hộ, để hiển thị trong kết quả và trong danh sách đã chọn. */
function CurrentUnit({ householdId, known }: { householdId: number; known?: string | null }) {
  const unit = useQuery(async () => {
    if (known) return known
    const page = await listHouseholdOccupancies(householdId, { effectiveOn: todayIso(), page: 0, size: 1 })
    const occupancy = page.items[0]
    return occupancy ? ((await unitLookup.get(occupancy.unitId))?.unitCode ?? null) : null
  }, [householdId, known])
  return <>{unit.data ?? '—'}</>
}

function HeadName({ personId }: { personId: number | null }) {
  const person = useQuery(() => (personId ? personLookup.get(personId) : Promise.resolve(null)), [personId])
  return <>{person.data?.fullName ?? (personId ? `#${personId}` : '—')}</>
}

/** Nhãn của một hộ đã chọn: mã hộ · chủ hộ · căn đang ở. */
export function HouseholdTargetLabel({ id }: { id: number }) {
  const household = useQuery(() => householdLookup.get(id), [id])
  if (!household.data) return <span className="bm-tabular">#{id}</span>
  return (
    <span>
      <strong>{household.data.householdCode}</strong> · <HeadName personId={household.data.headPersonId} /> · <CurrentUnit householdId={id} />
    </span>
  )
}

/**
 * Tìm hộ theo mã hộ, họ tên chủ hộ hoặc mã căn đang ở; chọn nhiều hộ.
 * Backend chỉ lọc hộ theo mã, nên tìm theo chủ hộ và theo căn được ghép ở đây từ API person, unit, occupancy.
 */
export function HouseholdTargets({ value, onChange, error }: { value: number[]; onChange: (ids: number[]) => void; error?: string | null }) {
  const { t } = useTranslation()
  const households = useQuery(
    () => fetchAllPages((page, size) => searchHouseholds({ status: 'ACTIVE', page, size })).then((all) => all.items),
    [],
  )
  const [query, setQuery] = useState('')
  const [hits, setHits] = useState<HouseholdHit[] | null>(null)
  const [busy, setBusy] = useState(false)
  const [searchError, setSearchError] = useState<string | null>(null)

  async function search() {
    const text = query.trim()
    if (!text || !households.data) return
    setBusy(true)
    setSearchError(null)
    try {
      const all = households.data
      const byId = new Map(all.map((household) => [household.householdId, household]))
      const needle = text.toLowerCase()
      const found = new Map<number, HouseholdHit>()
      for (const household of all) {
        if (household.householdCode.toLowerCase().includes(needle)) found.set(household.householdId, { household, unitCode: null })
      }
      const [persons, units] = await Promise.all([
        searchPersons({ fullName: text, page: 0, size: MAX_RESULTS }),
        searchUnits({ unitCode: text, status: 'ACTIVE', page: 0, size: MAX_UNIT_MATCHES }),
      ])
      const headIds = new Set(persons.items.map((person) => person.id))
      for (const household of all) {
        if (household.headPersonId && headIds.has(household.headPersonId) && !found.has(household.householdId)) {
          found.set(household.householdId, { household, unitCode: null })
        }
      }
      const today = todayIso()
      const occupancies = await Promise.all(
        units.items.map(async (unit) => ({ unit, page: await listUnitOccupancies(unit.id, { effectiveOn: today, page: 0, size: 1 }) })),
      )
      for (const { unit, page } of occupancies) {
        const household = page.items[0] && byId.get(page.items[0].householdId)
        if (household) found.set(household.householdId, { household, unitCode: unit.unitCode })
      }
      setHits([...found.values()].slice(0, MAX_RESULTS))
    } catch (err) {
      setSearchError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const add = (ids: number[]) => onChange([...new Set([...value, ...ids])])
  const notChosen = (hits ?? []).filter((hit) => !value.includes(hit.household.householdId))

  return (
    <div className="bm-stack" style={{ gap: 10 }}>
      <div className="bm-row" style={{ gap: 8, alignItems: 'flex-end' }} role="search">
        <label className="bm-stack" style={{ gap: 4, flex: '1 1 260px' }}>
          <span className="bm-label">{t('notifications.householdSearch')}</span>
          <input
            className="bm-input"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder={t('notifications.householdSearchPlaceholder')}
            onKeyDown={(event) => {
              // Ô tìm nằm trong form của hộp thoại: Enter chỉ tìm, không gửi thông báo.
              if (event.key === 'Enter') {
                event.preventDefault()
                void search()
              }
            }}
          />
        </label>
        <button type="button" className="bm-btn bm-btn--secondary" onClick={() => void search()} disabled={busy || !households.data || !query.trim()}>
          {busy ? t('common.loading') : t('common.search')}
        </button>
      </div>
      <p className="bm-hint" style={{ margin: 0 }}>
        {t('notifications.householdSearchHint')}
      </p>
      {households.error ? <Alert tone="danger">{errorMessage(households.error)}</Alert> : null}
      {searchError && <Alert tone="danger">{searchError}</Alert>}
      {hits !== null &&
        (hits.length === 0 ? (
          <p className="bm-muted" style={{ margin: 0 }}>
            {t('notifications.householdNoResult')}
          </p>
        ) : (
          <div className="bm-stack" style={{ gap: 6 }}>
            <div className="bm-row" style={{ justifyContent: 'space-between' }}>
              <span className="bm-hint">{t('notifications.householdResults', { count: hits.length })}</span>
              {notChosen.length > 1 && (
                <button type="button" className="bm-btn bm-btn--link" onClick={() => add(notChosen.map((hit) => hit.household.householdId))}>
                  {t('notifications.householdAddAll', { count: notChosen.length })}
                </button>
              )}
            </div>
            <ul className="bm-pick-list">
              {hits.map(({ household, unitCode }) => {
                const chosen = value.includes(household.householdId)
                return (
                  <li key={household.householdId} className="bm-pick-list__item">
                    <span>
                      <strong>{household.householdCode}</strong>
                      <span className="bm-hint">
                        {' '}
                        · {t('notifications.householdHead')}: <HeadName personId={household.headPersonId} /> · {t('notifications.householdUnit')}:{' '}
                        <CurrentUnit householdId={household.householdId} known={unitCode} />
                      </span>
                    </span>
                    <button type="button" className="bm-btn bm-btn--secondary" disabled={chosen} onClick={() => add([household.householdId])}>
                      {chosen ? t('notifications.householdChosen') : t('notifications.householdAdd')}
                    </button>
                  </li>
                )
              })}
            </ul>
          </div>
        ))}
      {error && <p className="bm-field-error">{error}</p>}
    </div>
  )
}


/** Nhãn của một tài khoản đã chọn: tên đăng nhập · họ tên. */
export function AccountTargetLabel({ id }: { id: number }) {
  const account = useQuery(() => accountLookup.get(id), [id])
  if (!account.data) return <span className="bm-tabular">#{id}</span>
  return (
    <span>
      <strong>{account.data.username}</strong>
      {account.data.person && <> · {account.data.person.fullName}</>}
    </span>
  )
}

/**
 * Tìm tài khoản đang hoạt động theo tên đăng nhập, họ tên hoặc vai trò; chọn nhiều tài khoản.
 * Chỉ ADMIN gọi được GET /admin/accounts. API chỉ lọc theo tên đăng nhập, nên tải danh sách tài khoản
 * ACTIVE một lần rồi lọc ở đây (số tài khoản của một chung cư nhỏ).
 */
export function AccountTargets({ value, onChange, error }: { value: number[]; onChange: (ids: number[]) => void; error?: string | null }) {
  const { t } = useTranslation()
  const accounts = useQuery(
    () => fetchAllPages((page, size) => searchAccounts({ status: 'ACTIVE', page, size })).then((all) => all.items),
    [],
  )
  const [query, setQuery] = useState('')
  if (accounts.error) return <Alert tone="danger">{errorMessage(accounts.error)}</Alert>
  if (!accounts.data) return <LoadingRows />

  const needle = query.trim().toLowerCase()
  const roleName = (account: UserProfile) => account.roles.map((role) => t(`enum.RoleCode.${role}`)).join(', ')
  const hits = needle
    ? accounts.data.filter(
        (account) =>
          account.username.toLowerCase().includes(needle) ||
          (account.person?.fullName.toLowerCase().includes(needle) ?? false) ||
          roleName(account).toLowerCase().includes(needle),
      )
    : []
  const notChosen = hits.filter((account) => !value.includes(account.accountId))
  const add = (ids: number[]) => onChange([...new Set([...value, ...ids])])

  return (
    <div className="bm-stack" style={{ gap: 10 }}>
      <label className="bm-stack" style={{ gap: 4 }}>
        <span className="bm-label">{t('notifications.accountSearch')}</span>
        <input
          className="bm-input"
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder={t('notifications.accountSearchPlaceholder')}
          onKeyDown={(event) => {
            // Lọc ngay khi gõ; Enter không gửi form của hộp thoại.
            if (event.key === 'Enter') event.preventDefault()
          }}
        />
      </label>
      <p className="bm-hint" style={{ margin: 0 }}>
        {t('notifications.accountSearchHint', { count: accounts.data.length })}
      </p>
      {needle &&
        (hits.length === 0 ? (
          <p className="bm-muted" style={{ margin: 0 }}>
            {t('notifications.accountNoResult')}
          </p>
        ) : (
          <div className="bm-stack" style={{ gap: 6 }}>
            <div className="bm-row" style={{ justifyContent: 'space-between' }}>
              <span className="bm-hint">{t('notifications.accountResults', { count: hits.length })}</span>
              {notChosen.length > 1 && (
                <button type="button" className="bm-btn bm-btn--link" onClick={() => add(notChosen.map((account) => account.accountId))}>
                  {t('notifications.householdAddAll', { count: notChosen.length })}
                </button>
              )}
            </div>
            <ul className="bm-pick-list">
              {hits.slice(0, MAX_RESULTS * 2).map((account) => {
                const chosen = value.includes(account.accountId)
                return (
                  <li key={account.accountId} className="bm-pick-list__item">
                    <span>
                      <strong>{account.username}</strong>
                      <span className="bm-hint">
                        {' '}
                        · {account.person?.fullName ?? t('notifications.accountNoPerson')} · {roleName(account)}
                      </span>
                    </span>
                    <button type="button" className="bm-btn bm-btn--secondary" disabled={chosen} onClick={() => add([account.accountId])}>
                      {chosen ? t('notifications.householdChosen') : t('notifications.householdAdd')}
                    </button>
                  </li>
                )
              })}
            </ul>
          </div>
        ))}
      {error && <p className="bm-field-error">{error}</p>}
    </div>
  )
}

const ROLE_CODES: readonly string[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const isRoleCode = (value: string): value is RoleCode => ROLE_CODES.includes(value)

/** "1, 2, 3, 5, 7, 8" → "1–3, 5, 7–8". */
function floorRanges(values: readonly string[]): string {
  const floors = [...new Set(values.map(Number).filter(Number.isFinite))].sort((a, b) => a - b)
  const parts: string[] = []
  for (let i = 0; i < floors.length; ) {
    let j = i
    while (j + 1 < floors.length && floors[j + 1] === floors[j] + 1) j += 1
    parts.push(i === j ? String(floors[i]) : `${floors[i]}–${floors[j]}`)
    i = j + 1
  }
  return parts.join(', ')
}

function UnitCode({ id }: { id: number }) {
  const unit = useQuery(() => unitLookup.get(id), [id])
  return <>{unit.data?.unitCode ?? `#${id}`}</>
}
function HouseholdCode({ id }: { id: number }) {
  const household = useQuery(() => householdLookup.get(id), [id])
  return <>{household.data?.householdCode ?? `#${id}`}</>
}
function AccountName({ id }: { id: number }) {
  const account = useQuery(() => accountLookup.get(id), [id])
  return <>{account.data?.username ?? `#${id}`}</>
}

/** Liệt kê tối đa `limit` mục rồi "+N". */
function NameList({ ids, limit, render }: { ids: number[]; limit: number; render: (id: number) => ReactNode }) {
  const { t } = useTranslation()
  const shown = ids.slice(0, limit)
  return (
    <>
      {shown.map((id, index) => (
        <Fragment key={id}>
          {index > 0 && ', '}
          {render(id)}
        </Fragment>
      ))}
      {ids.length > limit && <> {t('notifications.targetMore', { count: ids.length - limit })}</>}
    </>
  )
}

/**
 * Mô tả đối tượng nhận bằng thông tin có nghĩa thay cho ID: tên vai trò, khoảng tầng, mã căn, mã hộ, tên đăng nhập.
 * Người không được tra cứu căn/hộ/tài khoản thấy số lượng (không gọi API sẽ bị 403).
 * `compact`: dùng trong bảng, chỉ hiện vài mục đầu.
 */
export function TargetSummary({ item, compact = false }: { item: ManagedNotification; compact?: boolean }) {
  const { t } = useTranslation()
  const canReadUnits = useCanReadPropertyAndResidency()
  const canReadAccounts = useRoles().includes('ADMIN')
  const limit = compact ? 3 : 50
  const ids = item.targetValues.map(Number).filter((id) => Number.isInteger(id) && id > 0)
  let detail: ReactNode = null
  switch (item.targetType) {
    case 'BY_ROLE':
      detail = item.targetValues.map((role) => (isRoleCode(role) ? t(`enum.RoleCode.${role}`) : role)).join(', ')
      break
    case 'BY_FLOOR':
      detail = t('notifications.targetFloors', { floors: floorRanges(item.targetValues) })
      break
    case 'BY_UNIT':
      detail = canReadUnits ? <NameList ids={ids} limit={limit} render={(id) => <UnitCode id={id} />} /> : t('notifications.targetUnitCount', { count: ids.length })
      break
    case 'BY_HOUSEHOLD':
      detail = canReadUnits ? <NameList ids={ids} limit={limit} render={(id) => <HouseholdCode id={id} />} /> : t('notifications.targetHouseholdCount', { count: ids.length })
      break
    case 'SPECIFIC_ACCOUNTS':
      detail = canReadAccounts ? <NameList ids={ids} limit={limit} render={(id) => <AccountName id={id} />} /> : t('notifications.targetAccountCount', { count: ids.length })
      break
    default:
      detail = null
  }
  const audience = (item.targetType === 'BY_FLOOR' || item.targetType === 'BY_UNIT') && item.unitAudience ? t(`enum.UnitAudience.${item.unitAudience}`) : null
  return (
    <span>
      {t(`enum.NotificationTargetType.${item.targetType}`)}
      {detail && <div className="bm-hint">{detail}</div>}
      {audience && <div className="bm-hint">{audience}</div>}
    </span>
  )
}
