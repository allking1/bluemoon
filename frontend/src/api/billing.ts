// Contract: docs/api/billing.md (BM-010..012) và DTO của module billing.
// Tiền (VND) là số nguyên; đơn giá và số lượng gửi dạng chuỗi thập phân (DecimalString) như property.
import { apiDownload, apiRequest } from './client'
import { queryString, type Paged } from './page'
import type { DecimalString, UnitType } from './property'

export type CalculationMethod = 'AREA_RATE' | 'QUANTITY_RATE' | 'FIXED' | 'EXTERNAL_AMOUNT'
export const CALCULATION_METHODS: readonly CalculationMethod[] = ['AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT']

export const QUANTITY_SOURCES = ['MANUAL', 'HOUSEHOLD_MOTORBIKE', 'HOUSEHOLD_CAR'] as const
export type QuantitySource = typeof QUANTITY_SOURCES[number]

export type InvoiceStatus = 'DRAFT' | 'ISSUED' | 'CANCELLED'
export const INVOICE_STATUSES: readonly InvoiceStatus[] = ['DRAFT', 'ISSUED', 'CANCELLED']
export type InvoicePaymentStatus = 'UNPAID' | 'PARTIALLY_PAID' | 'PAID'

export type FeeType = {
  id: number
  feeCode: string
  feeName: string
  calculationMethod: CalculationMethod
  quantitySource?: QuantitySource
  unitOfMeasure: string
  mandatory: boolean
  active: boolean
  createdAt: string
  version: number
}

export type FeeTypeInput = Pick<FeeType, 'feeName' | 'calculationMethod' | 'unitOfMeasure' | 'mandatory' | 'active' | 'quantitySource'>

export type FeeRate = {
  id: number
  feeTypeId: number
  unitType: UnitType
  unitPrice: number
  validFrom: string
  validTo: string | null
  recordedAt: string
  closedByAccountId: number | null
  closedAt: string | null
}

export type InvoiceLine = {
  id: number
  lineNumber: number
  feeTypeId: number
  feeRateId: number | null
  descriptionSnapshot: string
  calculationMethodSnapshot: CalculationMethod
  unitOfMeasureSnapshot: string
  quantity: number
  unitPrice: number
  amount: number
  paidAmount: number
  remainingAmount: number
}

export type InvoiceSummary = {
  id: number
  invoiceNumber: string
  unitId: number
  /** YYYY-MM */
  billingMonth: string
  revisionNumber: number
  billedPersonId: number
  billedPersonNameSnapshot: string
  unitCodeSnapshot: string
  unitTypeSnapshot: UnitType
  dueDate: string
  status: InvoiceStatus
  paymentStatus: InvoicePaymentStatus
  totalAmount: number
  totalPaidAmount: number
  remainingAmount: number
  issuedAt: string | null
  version: number
}

export type Invoice = InvoiceSummary & {
  responsibilityId: number
  billableAreaM2Snapshot: number
  replacesInvoiceId: number | null
  createdByAccountId: number
  createdAt: string
  issuedByAccountId: number | null
  cancelledByAccountId: number | null
  cancelledAt: string | null
  cancellationReason: string | null
  lines: InvoiceLine[]
}

/**
 * Một dòng phí khi lập/sửa hóa đơn. Theo phương pháp tính của loại phí:
 * AREA_RATE và FIXED để trống cả hai (server tự lấy diện tích/1), QUANTITY_RATE cần `quantity`,
 * EXTERNAL_AMOUNT cần `externalAmount` (VND nguyên).
 */
export type InvoiceLineInput = {
  feeTypeId: number
  quantity: DecimalString | null
  externalAmount: DecimalString | null
  description: string | null
}

export type SkippedUnit = { unitId: number; unitCode: string; reasonCode: string; reasonMessage: string }

export type MonthlyGeneration = {
  billingMonth: string
  totalActiveUnits: number
  createdCount: number
  skippedCount: number
  createdInvoices: InvoiceSummary[]
  skippedUnits: SkippedUnit[]
}

export function searchFeeTypes(params: {
  feeCode?: string
  calculationMethod?: CalculationMethod | ''
  mandatory?: boolean | null
  active?: boolean | null
  page: number
  size: number
}): Promise<Paged<FeeType>> {
  return apiRequest(`/fee-types${queryString(params)}`)
}

export const getFeeType = (id: number) => apiRequest<FeeType>(`/fee-types/${id}`)

export const createFeeType = (input: FeeTypeInput & { feeCode: string }) =>
  apiRequest<FeeType>('/fee-types', { method: 'POST', json: input })

export const updateFeeType = (id: number, input: FeeTypeInput & { version: number }) =>
  apiRequest<FeeType>(`/fee-types/${id}`, { method: 'PUT', json: input })

export const listFeeRates = (feeTypeId: number, params: { unitType?: UnitType | ''; effectiveOn?: string } = {}) =>
  apiRequest<FeeRate[]>(`/fee-types/${feeTypeId}/rates${queryString(params)}`)

export const createFeeRate = (
  feeTypeId: number,
  body: { unitType: UnitType; unitPrice: DecimalString; validFrom: string; validTo: string | null },
) => apiRequest<FeeRate>(`/fee-types/${feeTypeId}/rates`, { method: 'POST', json: body })

export const closeFeeRate = (feeTypeId: number, feeRateId: number, validTo: string) =>
  apiRequest<FeeRate>(`/fee-types/${feeTypeId}/rates/${feeRateId}/close`, { method: 'POST', json: { validTo } })

export function searchInvoices(params: {
  unitId?: number | null
  billedPersonId?: number | null
  billingMonth?: string
  status?: InvoiceStatus | ''
  unitCode?: string
  page: number
  size: number
}): Promise<Paged<InvoiceSummary>> {
  return apiRequest(`/invoices${queryString(params)}`)
}

export const getInvoice = (id: number) => apiRequest<Invoice>(`/invoices/${id}`)

const XLSX = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'

/** Phiếu báo phí một hóa đơn. USER chỉ tải được hóa đơn của mình (L-07). */
export const exportInvoiceExcel = (id: number) => apiDownload(`/invoices/${id}/export/excel`, XLSX)

/** Bảng tổng hợp theo bộ lọc, tối đa 5000 hóa đơn (MANAGER/ACCOUNTANT). */
export const exportInvoicesExcel = (params: {
  unitId?: number | null
  billedPersonId?: number | null
  billingMonth?: string
  status?: InvoiceStatus | ''
  unitCode?: string
}) => apiDownload(`/invoices/export/excel${queryString(params)}`, XLSX)

export const createInvoice = (body: { unitId: number; billingMonth: string; dueDate: string; lines: InvoiceLineInput[] }) =>
  apiRequest<Invoice>('/invoices', { method: 'POST', json: body })

export const generateMonthlyInvoices = (body: { billingMonth: string; dueDate: string; issueImmediately: boolean }) =>
  apiRequest<MonthlyGeneration>('/invoices/generate-monthly', { method: 'POST', json: body })

export const updateInvoice = (id: number, body: { dueDate: string; lines: InvoiceLineInput[]; version: number }) =>
  apiRequest<Invoice>(`/invoices/${id}`, { method: 'PUT', json: body })

export const deleteInvoice = (id: number) => apiRequest<void>(`/invoices/${id}`, { method: 'DELETE' })

export const issueInvoice = (id: number) => apiRequest<Invoice>(`/invoices/${id}/issue`, { method: 'POST' })

export const cancelInvoice = (id: number, reason: string) =>
  apiRequest<Invoice>(`/invoices/${id}/cancel`, { method: 'POST', json: { reason } })

export const replaceInvoice = (
  id: number,
  body: { cancellationReason: string | null; dueDate: string; lines: InvoiceLineInput[]; issueImmediately: boolean },
) => apiRequest<Invoice>(`/invoices/${id}/replace`, { method: 'POST', json: body })
