import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { createInvoice, replaceInvoice, updateInvoice, type Invoice } from '../../api/billing'
import type { Unit } from '../../api/property'
import { Alert } from '../../components/Alert'
import { FormDialog } from '../../components/Dialog'
import { CheckboxField, DateField, MonthField, TextField } from '../../components/form'
import { UnitPicker } from '../../components/pickers'
import { currentMonth } from '../../lib/dates'
import { formatMonth } from '../../lib/format'
import { first, hasErrors, maxLength, required, requiredDate } from '../../lib/validation'
import { emptyLine, linesFromInvoice, linesValid, toLineInputs, useActiveFeeTypes, validateLines, type LineDraft, type LineErrors } from './invoiceLines'
import { InvoiceLinesEditor } from './InvoiceLinesEditor'

type Mode = { kind: 'create' } | { kind: 'edit'; invoice: Invoice } | { kind: 'replace'; invoice: Invoice }

/**
 * Lập hóa đơn nháp cho một căn, sửa hóa đơn nháp, hoặc lập hóa đơn thay thế (BM-011, L-08).
 * Người chịu phí và diện tích được chốt tại ngày 01 của kỳ (L-04), server tự lấy; form không hỏi.
 */
export function InvoiceFormDialog({ mode, onClose, onSaved }: { mode: Mode; onClose: () => void; onSaved: (invoice: Invoice) => void }) {
  const { t } = useTranslation()
  const source = mode.kind === 'create' ? null : mode.invoice
  const [unit, setUnit] = useState<Unit | null>(null)
  const [month, setMonth] = useState(source?.billingMonth ?? currentMonth())
  const [dueDate, setDueDate] = useState(source?.dueDate ?? '')
  const [lines, setLines] = useState<LineDraft[]>(source ? linesFromInvoice(source.lines) : [emptyLine()])
  const [reason, setReason] = useState('')
  const [issueNow, setIssueNow] = useState(false)
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const [lineErrors, setLineErrors] = useState<LineErrors[]>([])
  const feeTypes = useActiveFeeTypes()
  const needsReason = mode.kind === 'replace' && mode.invoice.status === 'ISSUED'

  const titles = {
    create: t('invoices.createTitle'),
    edit: t('invoices.editTitle', { number: source?.invoiceNumber ?? '' }),
    replace: t('invoices.replaceTitle', { number: source?.invoiceNumber ?? '' }),
  }

  return (
    <FormDialog
      title={titles[mode.kind]}
      submitLabel={mode.kind === 'edit' ? t('common.save') : mode.kind === 'replace' ? t('invoices.replace') : t('invoices.createDraft')}
      onClose={onClose}
      validate={() => {
        const monthStart = `${month}-01`
        const result = {
          unit: mode.kind === 'create' && !unit ? t('validation.selectUnit') : null,
          month: mode.kind === 'create' && !month ? t('validation.required') : null,
          dueDate: first(requiredDate(dueDate), dueDate && dueDate < monthStart ? t('invoices.dueDateRule') : null),
          reason: needsReason ? first(required(reason), maxLength(reason, 255)) : maxLength(reason, 255),
        }
        const perLine = validateLines(lines, feeTypes.data ?? [])
        setErrors(result)
        setLineErrors(perLine)
        return !hasErrors(result) && linesValid(perLine)
      }}
      onSubmit={async () => {
        const inputs = toLineInputs(lines, feeTypes.data ?? [])
        if (mode.kind === 'create' && unit) onSaved(await createInvoice({ unitId: unit.id, billingMonth: month, dueDate, lines: inputs }))
        if (mode.kind === 'edit') onSaved(await updateInvoice(mode.invoice.id, { dueDate, lines: inputs, version: mode.invoice.version }))
        if (mode.kind === 'replace') {
          onSaved(
            await replaceInvoice(mode.invoice.id, {
              cancellationReason: reason.trim() || null,
              dueDate,
              lines: inputs,
              issueImmediately: issueNow,
            }),
          )
        }
      }}
    >
      {mode.kind === 'create' ? (
        <>
          <p className="bm-muted">{t('invoices.createIntro')}</p>
          <UnitPicker label={t('invoices.unit')} value={unit} onChange={setUnit} error={errors.unit} />
          <div className="bm-grid-2">
            <MonthField label={t('invoices.billingMonth')} value={month} onChange={setMonth} error={errors.month} hint={t('invoices.billingMonthHint')} />
            <DateField label={t('invoices.dueDate')} value={dueDate} onChange={setDueDate} error={errors.dueDate} hint={t('invoices.dueDateHint')} />
          </div>
        </>
      ) : (
        <>
          <p className="bm-muted">
            {source?.unitCodeSnapshot} · {t('invoices.monthLabel', { month: formatMonth(source?.billingMonth) })}
          </p>
          {mode.kind === 'replace' && <Alert tone="warning">{needsReason ? t('invoices.replaceIssuedEffect') : t('invoices.replaceCancelledEffect')}</Alert>}
          <DateField label={t('invoices.dueDate')} value={dueDate} onChange={setDueDate} error={errors.dueDate} hint={t('invoices.dueDateHint')} />
          {needsReason && (
            <TextField label={t('invoices.cancellationReason')} value={reason} onChange={setReason} error={errors.reason} hint={t('invoices.cancellationReasonHint')} />
          )}
        </>
      )}
      <InvoiceLinesEditor lines={lines} onChange={setLines} errors={lineErrors} />
      {mode.kind === 'replace' && (
        <CheckboxField label={t('invoices.issueImmediately')} checked={issueNow} onChange={setIssueNow} hint={t('invoices.issueImmediatelyHint')} />
      )}
    </FormDialog>
  )
}
