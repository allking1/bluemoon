import { useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { getInvoice, searchInvoices, type Invoice, type InvoiceSummary } from '../../api/billing'
import { ApiError } from '../../api/client'
import { PAYMENT_METHODS, recordPayment, type Payment, type PaymentMethod, type ReceiptInput } from '../../api/collection'
import { searchCampaigns, type Campaign } from '../../api/contribution'
import type { Person } from '../../api/identity'
import { MAX_PAGE_SIZE } from '../../api/page'
import type { Household } from '../../api/residency'
import { Alert } from '../../components/Alert'
import { FormDialog } from '../../components/Dialog'
import { EntityPicker } from '../../components/EntityPicker'
import { CheckboxField, DateTimeField, SelectField, TextField } from '../../components/form'
import { HouseholdPicker, PersonPicker } from '../../components/pickers'
import i18n from '../../i18n'
import { businessDateTimeLocal, fromBusinessDateTimeLocal, lastEffectiveDay } from '../../lib/dates'
import { formatDate, formatMonth } from '../../lib/format'
import { personLookup } from '../../lib/lookups'
import { formatVnd, parseWholeVnd, sumWholeVnd } from '../../lib/money'
import { useQuery } from '../../lib/useQuery'
import { first, hasErrors, maxLength, required } from '../../lib/validation'

export type PaymentPrefill = { kind: 'invoice'; invoice: Invoice } | { kind: 'campaign'; campaign: Campaign }

type FeeAllocation = { invoice: Invoice; lines: Record<number, { include: boolean; amount: string }> }
type ContributionDraft = { key: number; campaignId: string; household: Household | null; amount: string }

let nextKey = 1
const feeAllocation = (invoice: Invoice): FeeAllocation => ({
  invoice,
  lines: Object.fromEntries(
    invoice.lines.filter((line) => line.remainingAmount > 0).map((line) => [line.id, { include: true, amount: String(line.remainingAmount) }]),
  ),
})
const emptyContribution = (campaignId = ''): ContributionDraft => ({ key: nextKey++, campaignId, household: null, amount: '' })
const newKey = (): string => {
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID()
  const b = crypto.getRandomValues(new Uint8Array(16))
  b[6] = (b[6] & 0x0f) | 0x40 // version 4
  b[8] = (b[8] & 0x3f) | 0x80 // variant RFC 4122
  const h = Array.from(b, (x) => x.toString(16).padStart(2, '0')).join('')
  return `${h.slice(0, 8)}-${h.slice(8, 12)}-${h.slice(12, 16)}-${h.slice(16, 20)}-${h.slice(20)}`
}

/**
 * Ghi nhận một lần thu tiền thực nhận (BM-013, BM-016): một người nộp, một phương thức, nhiều khoản phân bổ
 * vào dòng phí của hóa đơn đã phát hành và/hoặc đóng góp tự nguyện theo đợt + hộ. Không thu vượt nợ.
 *
 * Idempotency-Key tạo một lần cho mỗi lần mở hộp thoại: nhấn lưu lại sau lỗi mạng sẽ gửi đúng khóa cũ và
 * server trả bản đã ghi thay vì tạo thêm khoản thu. Khi server đã từ chối (lỗi 4xx), dữ liệu sẽ được sửa
 * trước khi gửi lại, nên đổi sang khóa mới để không bị IDEMPOTENCY_KEY_CONFLICT.
 */
export function RecordPaymentDialog({
  prefill,
  onClose,
  onSaved,
}: {
  prefill?: PaymentPrefill
  onClose: () => void
  onSaved: (payment: Payment) => void
}) {
  const { t } = useTranslation()
  const idempotencyKey = useRef(newKey())
  const prefillPersonId = prefill?.kind === 'invoice' ? prefill.invoice.billedPersonId : null
  const prefillPerson = useQuery(() => (prefillPersonId ? personLookup.get(prefillPersonId) : Promise.resolve(null)), [prefillPersonId])
  const [payerMode, setPayerMode] = useState<'person' | 'name'>('person')
  const [payerChoice, setPayerChoice] = useState<Person | null | undefined>(undefined)
  const payer = payerChoice === undefined ? (prefillPerson.data ?? null) : payerChoice
  const [payerName, setPayerName] = useState('')
  const [method, setMethod] = useState<PaymentMethod | ''>('CASH')
  const [bankReference, setBankReference] = useState('')
  const [receivedAt, setReceivedAt] = useState(businessDateTimeLocal())
  const [fees, setFees] = useState<FeeAllocation[]>(prefill?.kind === 'invoice' ? [feeAllocation(prefill.invoice)] : [])
  const [contributions, setContributions] = useState<ContributionDraft[]>(
    prefill?.kind === 'campaign' ? [emptyContribution(String(prefill.campaign.campaignId))] : [],
  )
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const [addingInvoice, setAddingInvoice] = useState(false)
  const openCampaigns = useQuery(async () => (await searchCampaigns({ status: 'OPEN', page: 0, size: MAX_PAGE_SIZE })).items, [])

  const feeAmounts = fees.flatMap((allocation) =>
    Object.values(allocation.lines)
      .filter((line) => line.include)
      .map((line) => parseWholeVnd(line.amount) ?? '0'),
  )
  const contributionAmounts = contributions.map((item) => parseWholeVnd(item.amount) ?? '0')
  const total = sumWholeVnd([...feeAmounts, ...contributionAmounts])

  function buildReceipts(): ReceiptInput[] {
    const receipts: ReceiptInput[] = []
    for (const allocation of fees) {
      for (const [lineId, line] of Object.entries(allocation.lines)) {
        if (!line.include) continue
        receipts.push({ purposeType: 'FEE', invoiceLineId: Number(lineId), campaignId: null, householdId: null, amount: parseWholeVnd(line.amount) ?? '' })
      }
    }
    for (const item of contributions) {
      receipts.push({
        purposeType: 'CONTRIBUTION',
        invoiceLineId: null,
        campaignId: Number(item.campaignId),
        householdId: item.household?.householdId ?? 0,
        amount: parseWholeVnd(item.amount) ?? '',
      })
    }
    return receipts
  }

  function validate(): boolean {
    const result: Record<string, string | null> = {
      payer: payerMode === 'person' ? (payer ? null : t('validation.selectPerson')) : first(required(payerName), maxLength(payerName, 200)),
      method: method ? null : t('validation.required'),
      bankReference: method === 'BANK_TRANSFER' ? first(required(bankReference), maxLength(bankReference, 100)) : null,
      receivedAt: !receivedAt ? t('validation.required') : receivedAt > businessDateTimeLocal() ? t('payments.receivedAtFuture') : null,
      receipts: buildReceipts().length === 0 ? t('payments.noReceipts') : null,
    }
    for (const allocation of fees) {
      for (const line of allocation.invoice.lines) {
        const draft = allocation.lines[line.id]
        if (!draft?.include) continue
        const amount = parseWholeVnd(draft.amount)
        result[`fee-${line.id}`] = !amount ? t('validation.wholeVnd') : Number(amount) > line.remainingAmount ? t('payments.exceedsRemaining') : null
      }
    }
    contributions.forEach((item) => {
      result[`campaign-${item.key}`] = item.campaignId ? null : t('validation.required')
      result[`household-${item.key}`] = item.household ? null : t('validation.selectHousehold')
      result[`amount-${item.key}`] = parseWholeVnd(item.amount) ? null : t('validation.wholeVnd')
    })
    setErrors(result)
    return !hasErrors(result)
  }

  async function submit() {
    if (!method) return
    try {
      const payment = await recordPayment(
        {
          payerPersonId: payerMode === 'person' ? (payer?.id ?? null) : null,
          payerName: payerMode === 'name' ? payerName.trim() : null,
          totalAmount: total,
          paymentMethod: method,
          bankReference: method === 'BANK_TRANSFER' ? bankReference.trim() : null,
          receivedAt: fromBusinessDateTimeLocal(receivedAt),
          receipts: buildReceipts(),
        },
        idempotencyKey.current,
      )
      onSaved(payment)
    } catch (error) {
      if (error instanceof ApiError && error.status !== 0) idempotencyKey.current = newKey()
      throw error
    }
  }

  const updateFeeLine = (invoiceId: number, lineId: number, patch: Partial<{ include: boolean; amount: string }>) =>
    setFees(
      fees.map((allocation) =>
        allocation.invoice.id === invoiceId
          ? { ...allocation, lines: { ...allocation.lines, [lineId]: { ...allocation.lines[lineId], ...patch } } }
          : allocation,
      ),
    )
  const updateContribution = (key: number, patch: Partial<ContributionDraft>) =>
    setContributions(contributions.map((item) => (item.key === key ? { ...item, ...patch } : item)))

  return (
    <FormDialog wide title={t('payments.recordTitle')} submitLabel={t('payments.recordSubmit', { total: formatVnd(Number(total)) })} onClose={onClose} validate={validate} onSubmit={submit}>
      <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="bm-card__title" style={{ marginBottom: 8 }}>
          {t('payments.payerSection')}
        </legend>
        <div className="bm-row">
          <CheckboxField label={t('payments.payerIsResident')} checked={payerMode === 'person'} onChange={(checked) => setPayerMode(checked ? 'person' : 'name')} />
        </div>
        {payerMode === 'person' ? (
          <PersonPicker label={t('payments.payer')} value={payer} onChange={setPayerChoice} error={errors.payer} hint={t('payments.payerHint')} />
        ) : (
          <TextField label={t('payments.payerName')} value={payerName} onChange={setPayerName} error={errors.payer} hint={t('payments.payerNameHint')} />
        )}
        <div className="bm-grid-2">
          <SelectField<PaymentMethod>
            label={t('payments.method')}
            value={method}
            onChange={setMethod}
            options={PAYMENT_METHODS.map((value) => ({ value, label: t(`enum.PaymentMethod.${value}`) }))}
            error={errors.method}
          />
          <DateTimeField label={t('payments.receivedAt')} value={receivedAt} onChange={setReceivedAt} error={errors.receivedAt} hint={t('payments.receivedAtHint')} max={businessDateTimeLocal()} />
        </div>
        {method === 'BANK_TRANSFER' && (
          <TextField label={t('payments.bankReference')} value={bankReference} onChange={setBankReference} error={errors.bankReference} hint={t('payments.bankReferenceHint')} />
        )}
      </fieldset>

      <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0 }}>
        <legend className="bm-card__title" style={{ marginBottom: 8 }}>
          {t('payments.allocations')}
        </legend>
        <p className="bm-hint">{t('payments.allocationsHint')}</p>
        {errors.receipts && <Alert tone="danger">{errors.receipts}</Alert>}

        {fees.map((allocation) => (
          <div key={allocation.invoice.id} className="bm-line-row" style={{ gridTemplateColumns: '1fr' }}>
            <div className="bm-row" style={{ justifyContent: 'space-between' }}>
              <strong className="bm-tabular">
                {allocation.invoice.invoiceNumber} · {allocation.invoice.unitCodeSnapshot} · {formatMonth(allocation.invoice.billingMonth)}
              </strong>
              <button type="button" className="bm-btn bm-btn--link" onClick={() => setFees(fees.filter((item) => item !== allocation))}>
                {t('payments.removeInvoice')}
              </button>
            </div>
            {allocation.invoice.lines.filter((line) => line.remainingAmount > 0).length === 0 && <p className="bm-hint">{t('payments.invoicePaid')}</p>}
            {allocation.invoice.lines
              .filter((line) => line.remainingAmount > 0)
              .map((line) => {
                const draft = allocation.lines[line.id]
                return (
                  <div key={line.id} className="bm-grid-2" style={{ alignItems: 'end' }}>
                    <CheckboxField
                      label={line.descriptionSnapshot}
                      checked={draft?.include ?? false}
                      onChange={(include) => updateFeeLine(allocation.invoice.id, line.id, { include })}
                      hint={t('payments.lineRemaining', { amount: formatVnd(line.remainingAmount) })}
                    />
                    {draft?.include && (
                      <TextField
                        label={t('payments.amount')}
                        value={draft.amount}
                        onChange={(amount) => updateFeeLine(allocation.invoice.id, line.id, { amount })}
                        error={errors[`fee-${line.id}`]}
                        inputMode="numeric"
                      />
                    )}
                  </div>
                )
              })}
          </div>
        ))}

        {contributions.map((item, index) => (
          <div key={item.key} className="bm-line-row" style={{ gridTemplateColumns: '1fr' }}>
            <div className="bm-row" style={{ justifyContent: 'space-between' }}>
              <strong>{t('payments.contributionNumber', { number: index + 1 })}</strong>
              <button type="button" className="bm-btn bm-btn--link" onClick={() => setContributions(contributions.filter((entry) => entry.key !== item.key))}>
                {t('payments.removeContribution')}
              </button>
            </div>
            <div className="bm-grid-2">
              <SelectField<string>
                label={t('payments.campaign')}
                value={item.campaignId}
                onChange={(campaignId) => updateContribution(item.key, { campaignId })}
                options={(openCampaigns.data ?? []).map((campaign) => ({
                  value: String(campaign.campaignId),
                  label: `${campaign.campaignCode} · ${campaign.campaignName}`,
                }))}
                placeholder={t('form.choose')}
                error={errors[`campaign-${item.key}`]}
                hint={campaignHint(openCampaigns.data?.find((campaign) => String(campaign.campaignId) === item.campaignId))}
              />
              <TextField
                label={t('payments.amount')}
                value={item.amount}
                onChange={(amount) => updateContribution(item.key, { amount })}
                error={errors[`amount-${item.key}`]}
                inputMode="numeric"
              />
            </div>
            <HouseholdPicker
              label={t('payments.household')}
              value={item.household}
              onChange={(household) => updateContribution(item.key, { household })}
              error={errors[`household-${item.key}`]}
              hint={t('payments.householdHint')}
            />
          </div>
        ))}

        {addingInvoice ? (
          <InvoicePicker
            onPick={async (summary) => {
              setAddingInvoice(false)
              if (fees.some((item) => item.invoice.id === summary.id)) return
              const invoice = await getInvoice(summary.id)
              setFees((current) => [...current, feeAllocation(invoice)])
            }}
          />
        ) : null}
        <div className="bm-row">
          <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => setAddingInvoice(true)}>
            {t('payments.addInvoice')}
          </button>
          <button type="button" className="bm-btn bm-btn--secondary bm-btn--small" onClick={() => setContributions([...contributions, emptyContribution()])}>
            {t('payments.addContribution')}
          </button>
        </div>
      </fieldset>

      <dl className="bm-totals">
        <div>
          <dt>{t('payments.total')}</dt>
          <dd>{formatVnd(Number(total))}</dd>
        </div>
      </dl>
    </FormDialog>
  )
}

function campaignHint(campaign: Campaign | undefined): string | undefined {
  if (!campaign) return undefined
  const end = campaign.endsOn ? formatDate(lastEffectiveDay(campaign.endsOn)) : i18n.t('period.present')
  return i18n.t('payments.campaignPeriod', { start: formatDate(campaign.startsOn), end })
}

/** Tìm hóa đơn đã phát hành theo mã căn để phân bổ tiền vào. */
function InvoicePicker({ onPick }: { onPick: (invoice: InvoiceSummary) => void }) {
  const { t } = useTranslation()
  return (
    <EntityPicker<InvoiceSummary>
      label={t('payments.findInvoice')}
      hint={t('payments.findInvoiceHint')}
      placeholder={t('picker.unitPlaceholder')}
      selected={null}
      onSelect={(invoice) => invoice && onPick(invoice)}
      getKey={(invoice) => invoice.id}
      search={async (query) =>
        (await searchInvoices({ unitCode: query, status: 'ISSUED', page: 0, size: 20 })).items.filter((invoice) => invoice.remainingAmount > 0)
      }
      renderItem={(invoice) => (
        <span>
          <strong className="bm-tabular">{invoice.invoiceNumber}</strong>{' '}
          <span className="bm-muted">
            · {invoice.billedPersonNameSnapshot} · {t('payments.lineRemaining', { amount: formatVnd(invoice.remainingAmount) })}
          </span>
        </span>
      )}
    />
  )
}
