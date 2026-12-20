import { INVOICE_STATUSES, type InvoicePaymentStatus, type InvoiceSummary } from '../../api/billing'
import { compareDate, compareNumber, compareRank, compareText, compareVietnameseName } from '../../lib/tableSort'

export const PAYMENT_STATUS_OPTIONS: readonly InvoicePaymentStatus[] = ['UNPAID', 'PARTIALLY_PAID', 'PAID']

export const INVOICE_COMPARATORS = {
  invoiceNumber: (a: InvoiceSummary, b: InvoiceSummary) => compareText(a.invoiceNumber, b.invoiceNumber),
  unitCodeSnapshot: (a: InvoiceSummary, b: InvoiceSummary) => compareText(a.unitCodeSnapshot, b.unitCodeSnapshot),
  billingMonth: (a: InvoiceSummary, b: InvoiceSummary) => compareDate(a.billingMonth, b.billingMonth),
  billedPersonNameSnapshot: (a: InvoiceSummary, b: InvoiceSummary) =>
    compareVietnameseName(a.billedPersonNameSnapshot, b.billedPersonNameSnapshot),
  totalAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.totalAmount, b.totalAmount),
  remainingAmount: (a: InvoiceSummary, b: InvoiceSummary) => compareNumber(a.remainingAmount, b.remainingAmount),
  status: (a: InvoiceSummary, b: InvoiceSummary) => compareRank(INVOICE_STATUSES)(a.status, b.status),
  dueDate: (a: InvoiceSummary, b: InvoiceSummary) => compareDate(a.dueDate, b.dueDate),
}

export function matchInvoiceStatuses(invoice: InvoiceSummary, selected: readonly string[]): boolean {
  if (selected.length === 0) return true
  const docStatuses = selected.filter((s) => (INVOICE_STATUSES as readonly string[]).includes(s))
  const payStatuses = selected.filter((s) => (PAYMENT_STATUS_OPTIONS as readonly string[]).includes(s))
  const docOk = docStatuses.length === 0 || docStatuses.includes(invoice.status)
  const payOk = payStatuses.length === 0 || (invoice.status === 'ISSUED' && payStatuses.includes(invoice.paymentStatus))
  return docOk && payOk
}
