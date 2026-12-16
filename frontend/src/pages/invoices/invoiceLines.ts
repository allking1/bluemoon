// Dòng phí nháp khi lập/sửa/thay thế hóa đơn: kiểm tra theo cách tính và đổi sang InvoiceLineInput.
import { searchFeeTypes, type FeeType, type InvoiceLine, type InvoiceLineInput } from '../../api/billing'
import { MAX_PAGE_SIZE } from '../../api/page'
import i18n from '../../i18n'
import { normalizeDecimal } from '../../lib/decimal'
import { parseWholeVnd } from '../../lib/money'
import { useQuery } from '../../lib/useQuery'
import { maxLength, positiveDecimal } from '../../lib/validation'

export type LineDraft = { key: number; feeTypeId: string; quantity: string; externalAmount: string; description: string }
export type LineErrors = Partial<Record<'feeTypeId' | 'quantity' | 'externalAmount' | 'description', string>>

let nextKey = 1
export const emptyLine = (): LineDraft => ({ key: nextKey++, feeTypeId: '', quantity: '', externalAmount: '', description: '' })

/** Dòng nháp từ dòng hóa đơn có sẵn (sửa nháp, lập hóa đơn thay thế). */
export function linesFromInvoice(lines: readonly InvoiceLine[]): LineDraft[] {
  return lines.map((line) => ({
    key: nextKey++,
    feeTypeId: String(line.feeTypeId),
    quantity: line.calculationMethodSnapshot === 'QUANTITY_RATE' ? String(line.quantity) : '',
    externalAmount: line.calculationMethodSnapshot === 'EXTERNAL_AMOUNT' ? String(line.amount) : '',
    description: line.descriptionSnapshot,
  }))
}

/** Loại phí đang bật, dùng để chọn khi lập dòng hóa đơn (loại phí tắt bị server từ chối: FEE_TYPE_NOT_ACTIVE). */
export function useActiveFeeTypes() {
  return useQuery(async () => (await searchFeeTypes({ active: true, page: 0, size: MAX_PAGE_SIZE })).items, [])
}

/** Kiểm tra từng dòng theo phương pháp tính của loại phí; trả mảng lỗi cùng thứ tự. */
export function validateLines(lines: readonly LineDraft[], feeTypes: readonly FeeType[]): LineErrors[] {
  const seen = new Set<string>()
  return lines.map((line) => {
    const errors: LineErrors = {}
    const feeType = feeTypes.find((item) => String(item.id) === line.feeTypeId)
    if (!feeType) errors.feeTypeId = i18n.t('validation.required')
    else if (seen.has(line.feeTypeId)) errors.feeTypeId = i18n.t('invoices.duplicateFeeType')
    seen.add(line.feeTypeId)
    if (feeType?.calculationMethod === 'QUANTITY_RATE') errors.quantity = positiveDecimal(line.quantity, 10, 4) ?? undefined
    if (feeType?.calculationMethod === 'EXTERNAL_AMOUNT' && !parseWholeVnd(line.externalAmount)) errors.externalAmount = i18n.t('validation.wholeVnd')
    errors.description = maxLength(line.description, 255) ?? undefined
    return errors
  })
}

export const linesValid = (errors: readonly LineErrors[]) => errors.every((item) => Object.values(item).every((value) => !value))

export function toLineInputs(lines: readonly LineDraft[], feeTypes: readonly FeeType[]): InvoiceLineInput[] {
  return lines.map((line) => {
    const feeType = feeTypes.find((item) => String(item.id) === line.feeTypeId)
    const method = feeType?.calculationMethod
    return {
      feeTypeId: Number(line.feeTypeId),
      quantity: method === 'QUANTITY_RATE' ? normalizeDecimal(line.quantity) : null,
      externalAmount: method === 'EXTERNAL_AMOUNT' ? parseWholeVnd(line.externalAmount) : null,
      description: line.description.trim() || null,
    }
  })
}
