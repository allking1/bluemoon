import { useTranslation } from 'react-i18next'
import { Alert } from '../../components/Alert'
import { SelectField, TextField } from '../../components/form'
import { LoadingRows } from '../../components/QueryStates'
import { emptyLine, useActiveFeeTypes, type LineDraft, type LineErrors } from './invoiceLines'

/**
 * Soạn các dòng phí của hóa đơn. Theo phương pháp tính: theo diện tích và cố định do server tự tính
 * từ diện tích căn và đơn giá hiệu lực ngày 01 của kỳ; theo số lượng nhập số lượng; khoản ngoài nhập số tiền.
 */
export function InvoiceLinesEditor({
  lines,
  onChange,
  errors,
}: {
  lines: LineDraft[]
  onChange: (lines: LineDraft[]) => void
  errors: readonly LineErrors[]
}) {
  const { t } = useTranslation()
  const feeTypes = useActiveFeeTypes()
  const update = (key: number, patch: Partial<LineDraft>) => onChange(lines.map((line) => (line.key === key ? { ...line, ...patch } : line)))

  if (feeTypes.data === undefined) return feeTypes.error ? <Alert tone="danger">{t('invoices.feeTypesFailed')}</Alert> : <LoadingRows rows={2} />
  const options = feeTypes.data.map((feeType) => ({ value: String(feeType.id), label: `${feeType.feeCode} · ${feeType.feeName}` }))

  return (
    <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0 }}>
      <legend className="bm-label" style={{ marginBottom: 8 }}>
        {t('invoices.lines')}
      </legend>
      <p className="bm-hint">{t('invoices.linesHint')}</p>
      {lines.map((line, index) => {
        const feeType = feeTypes.data?.find((item) => String(item.id) === line.feeTypeId)
        const lineErrors = errors[index] ?? {}
        return (
          <div key={line.key} className="bm-line-row">
            <SelectField<string>
              label={t('invoices.lineNumber', { number: index + 1 })}
              value={line.feeTypeId}
              onChange={(feeTypeId) => update(line.key, { feeTypeId, quantity: '', externalAmount: '' })}
              options={options}
              placeholder={t('form.choose')}
              error={lineErrors.feeTypeId}
            />
            {feeType?.calculationMethod === 'QUANTITY_RATE' ? (
              <TextField
                label={t('invoices.quantity', { unit: feeType.unitOfMeasure })}
                value={line.quantity}
                onChange={(quantity) => update(line.key, { quantity })}
                error={lineErrors.quantity}
                inputMode="decimal"
              />
            ) : feeType?.calculationMethod === 'EXTERNAL_AMOUNT' ? (
              <TextField
                label={t('invoices.externalAmount')}
                value={line.externalAmount}
                onChange={(externalAmount) => update(line.key, { externalAmount })}
                error={lineErrors.externalAmount}
                inputMode="numeric"
              />
            ) : (
              <div className="bm-field">
                <span className="bm-label">{t('invoices.amount')}</span>
                <span className="bm-line-row__auto">{feeType ? t(`invoices.autoAmount.${feeType.calculationMethod}`) : '—'}</span>
              </div>
            )}
            <TextField
              label={t('invoices.lineDescription')}
              value={line.description}
              onChange={(description) => update(line.key, { description })}
              error={lineErrors.description}
              optional
            />
            <button
              type="button"
              className="bm-icon-btn"
              aria-label={t('invoices.removeLine', { number: index + 1 })}
              disabled={lines.length === 1}
              onClick={() => onChange(lines.filter((item) => item.key !== line.key))}
            >
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
                <path d="M6 6l12 12M18 6L6 18" />
              </svg>
            </button>
          </div>
        )
      })}
      <div>
        <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => onChange([...lines, emptyLine()])}>
          {t('invoices.addLine')}
        </button>
      </div>
    </fieldset>
  )
}
