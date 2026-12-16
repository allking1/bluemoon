// CHỈ DÙNG CHO DEV. Mock module collection (BM-013, BM-014, BM-016) theo docs/api/collection.md và DTO
// trên nhánh `collection`. Khi tắt mock billing/contribution, phần phân bổ tương ứng không dùng được.
import { createHash, randomBytes } from 'node:crypto'
import { billingGateway } from './billing.ts'
import { contributionValidator } from './contribution.ts'
import {
  badRequest,
  business,
  conflict,
  enumParam,
  intParam,
  notFound,
  ok,
  pageParams,
  paginate,
  requireRole,
  Validator,
  type Route,
} from './http.ts'
import { businessDate, nowIso, parseDecimal, type Payment, type Receipt, type Store } from './store.ts'

const STATUSES: readonly Payment['status'][] = ['POSTED', 'VOIDED']
const METHODS: readonly Payment['paymentMethod'][] = ['CASH', 'BANK_TRANSFER']

type BackendPerson = { id: number; fullName: string }

const documentNumber = (prefix: string, instant: string) =>
  `${prefix}-${businessDate(new Date(instant)).replaceAll('-', '')}-${randomBytes(4).toString('hex').toUpperCase()}`

function instantParam(query: URLSearchParams, name: string): string | null {
  const raw = query.get(name)
  if (raw === null || raw === '') return null
  if (Number.isNaN(Date.parse(raw)) || !raw.includes('T')) throw badRequest('TYPE_MISMATCH', `Parameter ${name} has invalid type`)
  return new Date(raw).toISOString()
}

export function collectionRoutes(store: Store): Route[] {
  const state = store.state
  const gateway = billingGateway(store)
  const validateContribution = contributionValidator(store)
  const find = (id: number) => {
    const payment = state.payments.find((item) => item.id === id)
    if (!payment) throw notFound('Payment')
    return payment
  }
  const toSummary = (payment: Payment) => ({
    id: payment.id,
    paymentNumber: payment.paymentNumber,
    payerPersonId: payment.payerPersonId,
    payerNameSnapshot: payment.payerNameSnapshot,
    totalAmount: payment.totalAmount,
    paymentMethod: payment.paymentMethod,
    bankReference: payment.bankReference,
    receivedAt: payment.receivedAt,
    status: payment.status,
    receiptCount: payment.receipts.length,
    version: payment.version,
  })
  const toResponse = (payment: Payment) => {
    const { requestHash: _hash, ...rest } = payment
    void _hash
    return rest
  }

  return [
    {
      method: 'POST',
      pattern: /^\/api\/v1\/payments$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const key = ctx.header('Idempotency-Key')?.trim() ?? ''
        if (!/^[\x21-\x7E]{1,64}$/.test(key)) throw business('INVALID_IDEMPOTENCY_KEY', 'Idempotency-Key must be 1..64 visible ASCII characters')
        const requestHash = createHash('sha256').update(JSON.stringify(ctx.body ?? null)).digest('hex')
        const replay = state.payments.find((item) => item.recordedByAccountId === actor.accountId && item.idempotencyKey === key)
        if (replay) {
          if (replay.requestHash !== requestHash) throw conflict('IDEMPOTENCY_KEY_CONFLICT', 'Idempotency-Key was used with a different payload')
          return ok(toResponse(replay))
        }

        const v = new Validator(ctx.body)
        const payerPersonId = v.integer('payerPersonId')
        const payerName = v.string('payerName', { max: 200 })
        const totalRaw = v.body.totalAmount
        const total = totalRaw === undefined || totalRaw === null ? null : parseDecimal(totalRaw)
        if (totalRaw === undefined || totalRaw === null) v.fail('totalAmount', 'totalAmount is required')
        else if (total === null || Number(total) < 1) v.fail('totalAmount', 'totalAmount must be positive')
        else if (total.includes('.') && Number(total) % 1 !== 0) v.fail('totalAmount', 'totalAmount must be whole VND')
        const paymentMethod = v.enumValue('paymentMethod', METHODS, true)
        const bankReferenceRaw = v.string('bankReference', { max: 100 })
        const receivedAtRaw = v.body.receivedAt
        const receiptsRaw = v.body.receipts
        if (!Array.isArray(receiptsRaw) || receiptsRaw.length === 0) v.fail('receipts', 'receipts must not be empty')
        v.done()

        const now = nowIso()
        let receivedAt = now
        if (receivedAtRaw !== undefined && receivedAtRaw !== null) {
          if (typeof receivedAtRaw !== 'string' || Number.isNaN(Date.parse(receivedAtRaw))) throw badRequest('INVALID_REQUEST_BODY', 'receivedAt is invalid')
          receivedAt = new Date(receivedAtRaw).toISOString()
        }
        if (receivedAt > now) throw business('INVALID_RECEIVED_AT', 'receivedAt cannot be in the future')
        const totalAmount = Number(total)
        if (payerPersonId === null && !payerName) throw business('INVALID_PAYER_INFO', 'payerPersonId or payerName is required')
        if (payerPersonId !== null && payerPersonId <= 0) throw business('INVALID_PAYER_INFO', 'payerPersonId is invalid')

        type Item = Omit<Receipt, 'id' | 'receiptNumber'>
        const items: Item[] = (receiptsRaw as unknown[]).map((raw) => {
          const r = new Validator(raw)
          const purposeType = r.enumValue('purposeType', ['FEE', 'CONTRIBUTION'] as const, true)
          const invoiceLineId = r.integer('invoiceLineId')
          const campaignId = r.integer('campaignId')
          const householdId = r.integer('householdId')
          const amount = parseDecimal(r.body.amount)
          r.done()
          if (amount === null || Number(amount) < 1 || Number(amount) % 1 !== 0) throw business('INVALID_PAYMENT_AMOUNT', 'Receipt amount must be a positive whole VND')
          return { purposeType: purposeType ?? 'FEE', invoiceLineId, campaignId, householdId, amount: Number(amount) }
        })
        const seen = new Set<string>()
        for (const item of items) {
          if (item.purposeType === 'FEE') {
            if (!item.invoiceLineId || item.campaignId !== null || item.householdId !== null) throw business('INVALID_RECEIPT_TARGET', 'FEE receipt requires invoiceLineId only')
          } else if (item.invoiceLineId !== null || !item.campaignId || !item.householdId) {
            throw business('INVALID_RECEIPT_TARGET', 'CONTRIBUTION receipt requires campaignId and householdId only')
          }
          const target = item.purposeType === 'FEE' ? `F${item.invoiceLineId}` : `C${item.campaignId}-${item.householdId}`
          if (seen.has(target)) throw business('DUPLICATE_RECEIPT_TARGET', 'Receipt target is duplicated')
          seen.add(target)
        }
        if (items.reduce((sum, item) => sum + item.amount, 0) !== totalAmount) {
          throw business('PAYMENT_AMOUNT_MISMATCH', 'Sum of receipts must equal totalAmount')
        }
        const bankReference = bankReferenceRaw || null
        if (paymentMethod === 'BANK_TRANSFER' && bankReference === null) throw business('INVALID_BANK_REFERENCE', 'bankReference is required for BANK_TRANSFER')
        if (paymentMethod === 'CASH' && bankReference !== null) throw business('INVALID_BANK_REFERENCE', 'bankReference is not allowed for CASH')

        const receivedOn = businessDate(new Date(receivedAt))
        for (const item of items) {
          if (item.purposeType === 'FEE') gateway.check(item.invoiceLineId ?? 0, item.amount)
          else await validateContribution(ctx, item.campaignId ?? 0, item.householdId ?? 0, receivedOn)
        }
        let payerNameSnapshot = payerName ?? ''
        if (payerPersonId !== null) payerNameSnapshot = (await ctx.backend<BackendPerson>(`/persons/${payerPersonId}`)).fullName

        for (const item of items) if (item.purposeType === 'FEE') gateway.allocate(item.invoiceLineId ?? 0, item.amount)
        const payment: Payment = {
          id: store.nextId('payment'),
          paymentNumber: documentNumber('PAY', receivedAt),
          payerPersonId,
          payerNameSnapshot,
          totalAmount,
          paymentMethod: paymentMethod ?? 'CASH',
          bankReference,
          receivedAt,
          recordedByAccountId: actor.accountId,
          recordedAt: now,
          status: 'POSTED',
          idempotencyKey: key,
          requestHash,
          voidedByAccountId: null,
          voidedAt: null,
          voidReason: null,
          version: 0,
          receipts: items.map((item) => ({ ...item, id: store.nextId('receipt'), receiptNumber: documentNumber('RCP', receivedAt) })),
        }
        state.payments.push(payment)
        store.save()
        return { status: 201, body: toResponse(payment), headers: { Location: `/api/v1/payments/${payment.id}` } }
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/payments\/(\d+)\/void$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const payment = find(Number(ctx.params[0]))
        const v = new Validator(ctx.body)
        const reason = v.string('reason', { required: true, max: 255 })
        v.done()
        if (payment.status === 'VOIDED') throw conflict('PAYMENT_ALREADY_VOIDED', 'Payment is already voided')
        for (const receipt of payment.receipts) {
          if (receipt.purposeType === 'FEE' && receipt.invoiceLineId !== null) gateway.reverse(receipt.invoiceLineId, receipt.amount)
        }
        Object.assign(payment, { status: 'VOIDED', voidedByAccountId: actor.accountId, voidedAt: nowIso(), voidReason: reason, version: payment.version + 1 })
        store.save()
        return ok(toResponse(payment))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/payments$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'ACCOUNTANT', 'MANAGER')
        const { page, size } = pageParams(ctx.query)
        const status = enumParam(ctx.query, 'status', STATUSES)
        const method = enumParam(ctx.query, 'paymentMethod', METHODS)
        const payerPersonId = intParam(ctx.query, 'payerPersonId')
        const from = instantParam(ctx.query, 'receivedFrom')
        const to = instantParam(ctx.query, 'receivedTo')
        if (from && to && to <= from) throw business('INVALID_DATE_RANGE', 'receivedTo must be after receivedFrom')
        const number = ctx.query.get('paymentNumber')?.trim().toUpperCase()
        const items = state.payments
          .filter(
            (item) =>
              (status === null || item.status === status) &&
              (method === null || item.paymentMethod === method) &&
              (payerPersonId === null || item.payerPersonId === payerPersonId) &&
              (from === null || item.receivedAt >= from) &&
              (to === null || item.receivedAt < to) &&
              (!number || item.paymentNumber.includes(number)),
          )
          .sort((a, b) => b.receivedAt.localeCompare(a.receivedAt) || b.id - a.id)
          .map(toSummary)
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/payments\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'ACCOUNTANT', 'MANAGER')
        return ok(toResponse(find(Number(ctx.params[0]))))
      },
    },
  ]
}
