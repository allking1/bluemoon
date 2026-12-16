import type { ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { searchPersons, type Person } from '../api/identity'
import { MAX_PAGE_SIZE } from '../api/page'
import { searchUnits, type Unit } from '../api/property'
import { searchHouseholds, type Household } from '../api/residency'
import { formatArea } from '../lib/format'
import { EntityPicker } from './EntityPicker'

type PickerProps<T> = { label: string; hint?: string; error?: string | null; value: T | null; onChange: (value: T | null) => void }

/** Tìm hồ sơ người theo họ tên hoặc số CCCD (chuỗi chữ số). Chỉ MANAGER/ADMIN gọi được API này. */
export function PersonPicker({
  label,
  hint,
  error,
  value,
  onChange,
  initialQuery,
  extraAction,
}: PickerProps<Person> & { initialQuery?: string; extraAction?: ReactNode }) {
  const { t } = useTranslation()
  return (
    <EntityPicker<Person>
      label={label}
      hint={hint ?? t('picker.personHint')}
      error={error}
      placeholder={t('picker.personPlaceholder')}
      selected={value}
      onSelect={onChange}
      initialQuery={initialQuery}
      extraAction={extraAction}
      getKey={(person) => person.id}
      search={async (query) => {
        const byIdentity = /^\d{3,}$/.test(query)
        const page = await searchPersons(
          byIdentity ? { identityNumber: query, page: 0, size: 10 } : { fullName: query, page: 0, size: 10 },
        )
        return page.items
      }}
      renderItem={(person) => <PersonLabel person={person} />}
    />
  )
}

export function PersonLabel({ person }: { person: Person }) {
  const { t } = useTranslation()
  return (
    <span>
      <strong>{person.fullName}</strong>{' '}
      <span className="bm-muted bm-tabular">
        · {t('person.identityShort')} {person.identityNumber ?? '—'} · #{person.id}
      </span>
    </span>
  )
}

/** Tìm căn đang ACTIVE theo mã. `residentialOnly`: chỉ APARTMENT/PENTHOUSE (căn ở được, BM-009). */
export function UnitPicker({ label, hint, error, value, onChange, residentialOnly }: PickerProps<Unit> & { residentialOnly?: boolean }) {
  const { t } = useTranslation()
  return (
    <EntityPicker<Unit>
      label={label}
      hint={hint ?? (residentialOnly ? t('picker.unitResidentialHint') : t('picker.unitHint'))}
      error={error}
      placeholder={t('picker.unitPlaceholder')}
      selected={value}
      onSelect={onChange}
      getKey={(unit) => unit.id}
      search={async (query) => {
        const page = await searchUnits({ unitCode: query, status: 'ACTIVE', page: 0, size: MAX_PAGE_SIZE })
        return residentialOnly ? page.items.filter((unit) => unit.unitType !== 'KIOSK') : page.items
      }}
      renderItem={(unit) => (
        <span>
          <strong>{unit.unitCode}</strong>{' '}
          <span className="bm-muted">
            · {t('units.floorShort', { floor: unit.floorNumber })} · {t(`enum.UnitType.${unit.unitType}`)} ·{' '}
            {formatArea(unit.billableAreaM2)}
          </span>
        </span>
      )}
    />
  )
}

/** Tìm hộ theo mã hộ (mọi trạng thái; hộ đã đóng vẫn có thể nhận khoản đóng góp ghi lùi ngày). */
export function HouseholdPicker({ label, hint, error, value, onChange }: PickerProps<Household>) {
  const { t } = useTranslation()
  return (
    <EntityPicker<Household>
      label={label}
      hint={hint ?? t('picker.householdHint')}
      error={error}
      placeholder={t('picker.householdPlaceholder')}
      selected={value}
      onSelect={onChange}
      getKey={(household) => household.householdId}
      search={async (query) => (await searchHouseholds({ householdCode: query, page: 0, size: 20 })).items}
      renderItem={(household) => (
        <span>
          <strong>{household.householdCode}</strong>{' '}
          <span className="bm-muted">· {t(`enum.HouseholdStatus.${household.status}`)}</span>
        </span>
      )}
    />
  )
}
