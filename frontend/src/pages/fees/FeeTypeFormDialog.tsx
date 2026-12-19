import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CALCULATION_METHODS, QUANTITY_SOURCES, type QuantitySource, createFeeType, updateFeeType, type CalculationMethod, type FeeType } from '../../api/billing'
import { FormDialog } from '../../components/Dialog'
import { CheckboxField, SelectField, TextField } from '../../components/form'
import { feeTypeLookup } from '../../lib/lookups'
import { first, hasErrors, maxLength, required } from '../../lib/validation'

/**
 * Tạo hoặc sửa loại phí (BM-010). Mã phí không đổi được sau khi tạo; phương pháp tính bị khóa
 * khi đã có đơn giá hoặc dòng hóa đơn dùng loại phí này (server trả FEE_TYPE_IN_USE).
 */
export function FeeTypeFormDialog({ feeType, onClose, onSaved }: { feeType?: FeeType; onClose: () => void; onSaved: (feeType: FeeType) => void }) {
  const { t } = useTranslation()
  const [feeCode, setFeeCode] = useState(feeType?.feeCode ?? '')
  const [feeName, setFeeName] = useState(feeType?.feeName ?? '')
  const [method, setMethod] = useState<CalculationMethod | ''>(feeType?.calculationMethod ?? '')
  const [quantitySource, setQuantitySource] = useState<QuantitySource>(feeType?.quantitySource ?? 'MANUAL')
  const [unitOfMeasure, setUnitOfMeasure] = useState(feeType?.unitOfMeasure ?? '')
  const [mandatory, setMandatory] = useState(feeType?.mandatory ?? false)
  const [active, setActive] = useState(feeType?.active ?? true)
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={feeType ? t('fees.editTitle', { code: feeType.feeCode }) : t('fees.createTitle')}
      submitLabel={feeType ? t('common.save') : t('fees.create')}
      onClose={onClose}
      validate={() => {
        const result = {
          feeCode: feeType
            ? null
            : first(required(feeCode), maxLength(feeCode, 40), /^[A-Za-z0-9_-]+$/.test(feeCode.trim()) ? null : t('validation.code')),
          feeName: first(required(feeName), maxLength(feeName, 150)),
          method: method ? null : t('validation.required'),
          unitOfMeasure: first(required(unitOfMeasure), maxLength(unitOfMeasure, 24)),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!method) return
        const input = { feeName: feeName.trim(), calculationMethod: method, quantitySource: method === 'QUANTITY_RATE' ? quantitySource : 'MANUAL' as const, unitOfMeasure: unitOfMeasure.trim(), mandatory, active }
        const saved = feeType
          ? await updateFeeType(feeType.id, { ...input, version: feeType.version })
          : await createFeeType({ ...input, feeCode: feeCode.trim().toUpperCase() })
        feeTypeLookup.invalidate(saved.id)
        onSaved(saved)
      }}
    >
      <div className="bm-grid-2">
        <TextField
          label={t('fees.feeCode')}
          value={feeCode}
          onChange={setFeeCode}
          error={errors.feeCode}
          hint={feeType ? t('fees.feeCodeLocked') : t('fees.feeCodeHint')}
          disabled={Boolean(feeType)}
          autoComplete="off"
        />
        <TextField label={t('fees.unitOfMeasure')} value={unitOfMeasure} onChange={setUnitOfMeasure} error={errors.unitOfMeasure} hint={t('fees.unitOfMeasureHint')} />
      </div>
      <TextField label={t('fees.feeName')} value={feeName} onChange={setFeeName} error={errors.feeName} />
      <SelectField<CalculationMethod>
        label={t('fees.method')}
        value={method}
        onChange={setMethod}
        options={CALCULATION_METHODS.map((value) => ({ value, label: t(`enum.CalculationMethod.${value}`) }))}
        placeholder={t('form.choose')}
        error={errors.method}
        hint={method ? t(`fees.methodHint.${method}`) : feeType ? t('fees.methodLockedHint') : undefined}
      />
      {method === 'QUANTITY_RATE' && <SelectField<QuantitySource>
        label={t('parking.quantitySource')}
        value={quantitySource}
        onChange={(value) => setQuantitySource(value || 'MANUAL')}
        options={QUANTITY_SOURCES.map((value) => ({ value, label: t(`parking.sources.${value}`) }))}
      />}
      <CheckboxField label={t('fees.mandatoryLabel')} checked={mandatory} onChange={setMandatory} hint={t('fees.mandatoryHint')} />
      <CheckboxField label={t('fees.activeLabel')} checked={active} onChange={setActive} hint={t('fees.activeHint')} />
    </FormDialog>
  )
}
