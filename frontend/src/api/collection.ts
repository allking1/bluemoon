// Contract: docs/api/collection.md (BM-013, BM-014, BM-016) và DTO của module collection.
import { apiRequest } from './client'
import { queryString, type Paged } from './page'
import type { DecimalString } from './property'

export type PaymentMethod = 'CASH' | 'BANK_TRANSFER'
export const PAYMENT_METHODS: readonly PaymentMethod[] = ['CASH', 'BANK_TRANSFER']
export type PaymentStatus = 'POSTED' | 'VOIDED'
export const PAYMENT_STATUSES: readonly PaymentStatus[] = ['POSTED', 'VOIDED']
export type ReceiptPurposeType = 'FEE' | 'CONTRIBUTION'

export type Receipt = {
  id: number
  receiptNumber: string
  purposeType: ReceiptPurposeType
  invoiceLineId: number | null
  campaignId: number | null
  householdId: number | null
  amount: number
}

export type PaymentSummary = {
  id: number
  paymentNumber: string
  payerPersonId: number | null
  payerNameSnapshot: string
  totalAmount: number
  paymentMethod: PaymentMethod
  bankReference: string | null
  receivedAt: string
  status: PaymentStatus
  receiptCount: number
  version: number
}

export type Payment = Omit<PaymentSummary, 'receiptCount'> & {
  recordedByAccountId: number
  recordedAt: string
  idempotencyKey: string
  voidedByAccountId: number | null
  voidedAt: string | null
  voidReason: string | null
  receipts: Receipt[]
}

export type ReceiptInput =
  | { purposeType: 'FEE'; invoiceLineId: number; campaignId: null; householdId: null; amount: DecimalString }
  | { purposeType: 'CONTRIBUTION'; invoiceLineId: null; campaignId: number; householdId: number; amount: DecimalString }

export type RecordPaymentInput = {
  payerPersonId: number | null
  payerName: string | null
  totalAmount: DecimalString
  paymentMethod: PaymentMethod
  bankReference: string | null
  /** Thời điểm thực nhận (ISO UTC); null = bây giờ. */
  receivedAt: string | null
  receipts: ReceiptInput[]
}

/**
 * Ghi nhận thu kèm header Idempotency-Key. Gửi lại cùng khóa và cùng nội dung trả về bản đã ghi (200),
 * nên nhấn hai lần hoặc thử lại sau lỗi mạng không tạo hai khoản thu.
 */
export const recordPayment = (input: RecordPaymentInput, idempotencyKey: string) =>
  apiRequest<Payment>('/payments', { method: 'POST', json: input, headers: { 'Idempotency-Key': idempotencyKey } })

export const voidPayment = (id: number, reason: string) =>
  apiRequest<Payment>(`/payments/${id}/void`, { method: 'POST', json: { reason } })

export function searchPayments(params: {
  status?: PaymentStatus | ''
  paymentMethod?: PaymentMethod | ''
  payerPersonId?: number | null
  receivedFrom?: string | null
  receivedTo?: string | null
  paymentNumber?: string
  page: number
  size: number
}): Promise<Paged<PaymentSummary>> {
  return apiRequest(`/payments${queryString(params)}`)
}

export const getPayment = (id: number) => apiRequest<Payment>(`/payments/${id}`)

export type PaymentRequestStatus = 'PENDING' | 'SUBMITTED' | 'APPROVED' | 'REJECTED' | 'CANCELLED' | 'EXPIRED'
export const PAYMENT_REQUEST_STATUSES: readonly PaymentRequestStatus[] = [
  'PENDING',
  'SUBMITTED',
  'APPROVED',
  'REJECTED',
  'CANCELLED',
  'EXPIRED',
]

export type BankTransferInfo = {
  bankBin: string
  bankName: string
  accountNo: string
  accountName: string
}

export type PaymentRequestItem = {
  id: number
  purposeType: ReceiptPurposeType
  invoiceId: number | null
  invoiceLineId: number | null
  campaignId: number | null
  householdId: number | null
  amount: number
  descriptionSnapshot: string
}

export type PaymentRequest = {
  id: number
  referenceCode: string
  requesterAccountId: number
  payerPersonId: number
  payerNameSnapshot: string
  totalAmount: number
  status: PaymentRequestStatus
  qrPayload: string
  bankInfo: BankTransferInfo
  transferContent: string
  accountantMessage: string | null
  residentBankRef: string | null
  residentNote: string | null
  expiresAt: string
  createdAt: string
  submittedAt: string | null
  reviewedByAccountId: number | null
  reviewedAt: string | null
  reviewReason: string | null
  approvedPaymentId: number | null
  approvedPaymentStatus: PaymentStatus | null
  version: number
  items: PaymentRequestItem[]
}

export const searchPaymentRequests = (params: {
  status?: PaymentRequestStatus | ''
  referenceCode?: string
  payerPersonId?: number | null
  campaignId?: number
  page: number
  size: number
}) => apiRequest<Paged<PaymentRequest>>(`/payment-requests${queryString(params)}`)

export const listMyPaymentRequests = (params: {
  campaignId?: number
  status?: PaymentRequestStatus
  page: number
  size: number
}) => apiRequest<Paged<PaymentRequest>>(`/payment-requests/my${queryString(params)}`)

export const submitPaymentRequest = (id: number, body: { bankReference: string | null; note: string | null }) =>
  apiRequest<PaymentRequest>(`/payment-requests/${id}/submit`, { method: 'POST', json: body })

export const cancelPaymentRequest = (id: number) =>
  apiRequest<PaymentRequest>(`/payment-requests/${id}/cancel`, { method: 'POST' })

export const approvePaymentRequest = (
  id: number,
  body: { bankReference: string | null; receivedAt: string | null; note: string | null },
) => apiRequest<PaymentRequest>(`/payment-requests/${id}/approve`, { method: 'POST', json: body })

export const rejectPaymentRequest = (id: number, reason: string) =>
  apiRequest<PaymentRequest>(`/payment-requests/${id}/reject`, { method: 'POST', json: { reason } })

export const getInvoicePaymentRequest = async (invoiceId: number): Promise<PaymentRequest | null> =>
  (await apiRequest<PaymentRequest | undefined>(`/payment-requests/by-invoice/${invoiceId}`)) ?? null

export const ensureInvoicePaymentRequest = (invoiceId: number) =>
  apiRequest<PaymentRequest>(`/payment-requests/by-invoice/${invoiceId}`, { method: 'POST' })

export const createCampaignPaymentRequest = (campaignId: number, amount: string) =>
  apiRequest<PaymentRequest>(`/payment-requests/by-campaign/${campaignId}`, { method: 'POST', json: { amount } })
