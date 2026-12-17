import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { generateMonthlyInvoices, type MonthlyGeneration } from '../../api/billing'
import { FormDialog } from '../../components/Dialog'
import { CheckboxField, DateField, MonthField } from '../../components/form'
import { addMonths, currentMonth } from '../../lib/dates'
import { formatMonth } from '../../lib/format'
import { first, hasErrors, requiredDate } from '../../lib/validation'

/**
 * Lập hóa đơn hàng loạt cho một kỳ (BM-011): mọi căn đang hoạt động, các loại phí bắt buộc đang bật
 * tính theo diện tích hoặc cố định. Căn thiếu người chịu phí/đơn giá được báo lại, không chặn cả lô.
 */
export function GenerateMonthlyDialog({ onClose, onGenerated }: { onClose: () => void; onGenerated: (result: MonthlyGeneration) => void }) {
  const { t } = useTranslation()
  const [month, setMonth] = useState(currentMonth())
  const [dueDate, setDueDate] = useState(`${currentMonth()}-15`)
  const [issueNow, setIssueNow] = useState(false)
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const chooseMonth = (value: string) => {
    setMonth(value)
    if (value) setDueDate(`${value}-15`)
  }

  return (
    <FormDialog
      title={t('invoices.generateTitle')}
      submitLabel={t('invoices.generate')}
      onClose={onClose}
      validate={() => {
        const result = {
          month: month ? null : t('validation.required'),
          dueDate: first(requiredDate(dueDate), dueDate && dueDate < `${month}-01` ? t('invoices.dueDateRule') : null),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        onGenerated(await generateMonthlyInvoices({ billingMonth: month, dueDate, issueImmediately: issueNow }))
      }}
    >
      <p className="bm-muted">{t('invoices.generateIntro')}</p>
      <div className="bm-grid-2">
        <MonthField
          label={t('invoices.billingMonth')}
          value={month}
          onChange={chooseMonth}
          error={errors.month}
          hint={t('invoices.billingMonthHint')}
        />
        <DateField label={t('invoices.dueDate')} value={dueDate} onChange={setDueDate} error={errors.dueDate} hint={t('invoices.dueDateHint')} />
      </div>
      <div className="bm-row">
        <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => chooseMonth(addMonths(currentMonth(), -1))}>
          {formatMonth(addMonths(currentMonth(), -1))}
        </button>
        <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => chooseMonth(currentMonth())}>
          {formatMonth(currentMonth())}
        </button>
      </div>
      <CheckboxField label={t('invoices.issueImmediately')} checked={issueNow} onChange={setIssueNow} hint={t('invoices.generateIssueHint')} />
    </FormDialog>
  )
}
