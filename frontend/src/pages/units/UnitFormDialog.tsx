import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { createUnit, UNIT_TYPES, updateUnit, type Unit, type UnitType } from '../../api/property'
import { FormDialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/form'
import { fromApiDecimal, normalizeDecimal } from '../../lib/decimal'
import { unitLookup } from '../../lib/lookups'
import { first, hasErrors, integerBetween, maxLength, positiveDecimal, required } from '../../lib/validation'

/**
 * Tạo căn DRAFT hoặc sửa căn (property mục 2.1, 2.4). Căn ACTIVE chỉ sửa được mã và tầng;
 * loại căn và diện tích bị khóa nhưng vẫn gửi đúng giá trị hiện có (O-05).
 */
export function UnitFormDialog({ unit, onClose, onSaved }: { unit?: Unit; onClose: () => void; onSaved: (unit: Unit) => void }) {
  const { t } = useTranslation()
  const locked = unit?.status === 'ACTIVE'
  const [unitCode, setUnitCode] = useState(unit?.unitCode ?? '')
  const [floor, setFloor] = useState(unit ? String(unit.floorNumber) : '')
  const [unitType, setUnitType] = useState<UnitType | ''>(unit?.unitType ?? '')
  const [area, setArea] = useState(fromApiDecimal(unit?.billableAreaM2 ?? null) ?? '')
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={unit ? t('units.editTitle', { code: unit.unitCode }) : t('units.createTitle')}
      submitLabel={unit ? t('common.save') : t('units.create')}
      onClose={onClose}
      validate={() => {
        const result = {
          unitCode: first(
            required(unitCode),
            maxLength(unitCode, 40),
            /^[A-Za-z0-9_-]+$/.test(unitCode.trim()) ? null : t('validation.unitCode'),
          ),
          floor: first(required(floor), integerBetween(floor, -5, 200)),
          unitType: unitType ? null : t('validation.required'),
          area: locked || !area.trim() ? null : positiveDecimal(area, 10, 2),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!unitType) return
        const input = {
          unitCode: unitCode.trim().toUpperCase(),
          floorNumber: Number(floor.trim()),
          unitType,
          billableAreaM2: area.trim() ? normalizeDecimal(area) : null,
        }
        const saved = unit ? await updateUnit(unit.id, { ...input, version: unit.version }) : await createUnit(input)
        unitLookup.invalidate(saved.id)
        onSaved(saved)
      }}
    >
      {!unit && <p className="bm-muted">{t('units.createIntro')}</p>}
      <div className="bm-grid-2">
        <TextField label={t('units.unitCode')} value={unitCode} onChange={setUnitCode} error={errors.unitCode} hint={t('units.unitCodeHint')} autoComplete="off" />
        <TextField label={t('units.floor')} value={floor} onChange={setFloor} error={errors.floor} hint={t('units.floorHint')} inputMode="numeric" />
      </div>
      <SelectField<UnitType>
        label={t('units.unitType')}
        value={unitType}
        onChange={setUnitType}
        options={UNIT_TYPES.map((value) => ({ value, label: t(`enum.UnitType.${value}`) }))}
        placeholder={t('form.choose')}
        error={errors.unitType}
        disabled={locked}
        hint={locked ? t('units.lockedAfterActive') : undefined}
      />
      <TextField
        label={t('units.billableArea')}
        value={area}
        onChange={setArea}
        error={errors.area}
        inputMode="decimal"
        disabled={locked}
        optional={!locked}
        hint={locked ? t('units.lockedAfterActive') : t('units.areaHint')}
      />
    </FormDialog>
  )
}
