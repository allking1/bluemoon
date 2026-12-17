// CHỈ DÙNG CHO DEV. Mock module billing (BM-010..012) theo docs/api/billing.md và DTO trên nhánh `billing`.
// Căn, người chịu phí và họ tên lấy từ backend thật bằng token của người gọi, nên hóa đơn khớp dữ liệu thật.
import {
  badRequest,
  boolParam,
  business,
  conflict,
  containsIgnoreCase,
  created,
  dateParam,
  enumParam,
  HttpError,
  intParam,
  isYearMonth,
  noContent,
  notFound,
  ok,
  pageParams,
  paginate,
  requireRole,
  Validator,
  type Ctx,
  type Route,
} from './http.ts'
import {
  CALCULATION_METHODS,
  fractionDigits,
  integerDigits,
  lineAmount,
  nowIso,
  parseDecimal,
  UNIT_TYPES,
  type FeeRate,
  type FeeType,
  type Invoice,
  type InvoiceLine,
  type InvoiceStatus,
  type Store,
  type UnitType,
} from './store.ts'

const INVOICE_STATUSES: readonly InvoiceStatus[] = ['DRAFT', 'ISSUED', 'CANCELLED']

type BackendUnit = { id: number; unitCode: string; unitType: UnitType; billableAreaM2: number | null; status: string }
type BackendResponsibility = { id: number; responsiblePersonId: number }
type BackendPerson = { id: number; fullName: string }
type Paged<T> = { items: T[]; totalPages: number }

type Recipient = {
  unit: BackendUnit
  responsibilityId: number
  billedPersonId: number
  billedPersonName: string
}

type LineInput = { feeTypeId: number; quantity: string | null; externalAmount: string | null; description: string | null }

export function billingRoutes(store: Store): Route[] {
  const state = store.state
  const findFeeType = (id: number) => state.feeTypes.find((item) => item.id === id) ?? null
  const findInvoice = (id: number) => {
    const invoice = state.invoices.find((item) => item.id === id)
    if (!invoice) throw notFound('Invoice')
    return invoice
  }

  /** Đơn giá hiệu lực tại `onDate` cho loại căn, theo khoảng [validFrom, validTo). */
  const rateOn = (feeTypeId: number, unitType: UnitType, onDate: string) =>
    state.feeRates.find(
      (rate) => rate.feeTypeId === feeTypeId && rate.unitType === unitType && rate.validFrom <= onDate && (rate.validTo === null || rate.validTo > onDate),
    ) ?? null

  async function recipientFor(ctx: Ctx, unitId: number, monthStart: string): Promise<Recipient | null> {
    const unit = await ctx.backend<BackendUnit>(`/units/${unitId}`)
    if (unit.status !== 'ACTIVE') throw conflict('UNIT_NOT_ACTIVE', 'Unit is not active')
    const responsibilities = await ctx.backend<BackendResponsibility[]>(`/units/${unitId}/billing-responsibilities?effectiveOn=${monthStart}`)
    const responsibility = responsibilities[0]
    if (!responsibility) return null
    const person = await ctx.backend<BackendPerson>(`/persons/${responsibility.responsiblePersonId}`)
    return { unit, responsibilityId: responsibility.id, billedPersonId: person.id, billedPersonName: person.fullName }
  }

  function readLines(validator: Validator, field = 'lines'): LineInput[] {
    const raw = validator.body[field]
    if (raw === undefined || raw === null || (Array.isArray(raw) && raw.length === 0)) {
      validator.fail(field, 'lines must not be empty')
      return []
    }
    if (!Array.isArray(raw)) throw badRequest('INVALID_REQUEST_BODY', 'lines must be an array')
    return raw.map((item, index): LineInput => {
      const line = new Validator(item)
      const feeTypeId = line.integer('feeTypeId', { required: true })
      const quantityRaw = line.body.quantity
      const externalRaw = line.body.externalAmount
      const quantity = quantityRaw === undefined || quantityRaw === null ? null : parseDecimal(quantityRaw)
      const externalAmount = externalRaw === undefined || externalRaw === null ? null : parseDecimal(externalRaw)
      if (quantityRaw !== undefined && quantityRaw !== null) {
        if (quantity === null || Number(quantity) <= 0) validator.fail(`${field}[${index}].quantity`, 'quantity must be strictly positive')
        else if (fractionDigits(quantity) > 4 || integerDigits(quantity) > 10) validator.fail(`${field}[${index}].quantity`, 'quantity has invalid precision')
      }
      if (externalRaw !== undefined && externalRaw !== null) {
        if (externalAmount === null || Number(externalAmount) < 1) validator.fail(`${field}[${index}].externalAmount`, 'externalAmount must be positive')
        else if (fractionDigits(externalAmount) > 0) validator.fail(`${field}[${index}].externalAmount`, 'externalAmount must be whole VND')
      }
      const description = line.string('description', { max: 255 })
      for (const [key, message] of Object.entries(line.errors)) validator.fail(`${field}[${index}].${key}`, message)
      return { feeTypeId: feeTypeId ?? 0, quantity, externalAmount, description: description || null }
    })
  }

  function buildLines(inputs: LineInput[], recipient: Recipient, monthStart: string): InvoiceLine[] {
    if (inputs.length === 0) throw business('INVOICE_EMPTY_LINES', 'Invoice must have at least one line')
    const seen = new Set<number>()
    for (const input of inputs) {
      if (seen.has(input.feeTypeId)) throw business('DUPLICATE_FEE_TYPE_IN_INVOICE', 'Each fee type may appear only once')
      seen.add(input.feeTypeId)
    }
    return inputs.map((input, index) => {
      const feeType = findFeeType(input.feeTypeId)
      if (!feeType) throw notFound('FeeType')
      if (!feeType.active) throw conflict('FEE_TYPE_NOT_ACTIVE', `Fee type ${feeType.feeCode} is not active`)
      const method = feeType.calculationMethod
      let quantity: number
      let unitPrice: number
      let feeRateId: number | null = null
      if (method === 'EXTERNAL_AMOUNT') {
        if (input.externalAmount === null || input.quantity !== null) {
          throw business('INVOICE_LINE_INVALID_INPUT', 'EXTERNAL_AMOUNT line requires externalAmount > 0 and no quantity')
        }
        quantity = 1
        unitPrice = Number(input.externalAmount)
      } else {
        if (input.externalAmount !== null) throw business('INVOICE_LINE_INVALID_INPUT', 'externalAmount is only allowed for EXTERNAL_AMOUNT fee types')
        const rate = rateOn(feeType.id, recipient.unit.unitType, monthStart)
        if (!rate) throw conflict('FEE_RATE_NOT_FOUND_FOR_UNIT_TYPE', `No rate for ${feeType.feeCode} and ${recipient.unit.unitType}`)
        feeRateId = rate.id
        unitPrice = rate.unitPrice
        if (method === 'AREA_RATE') {
          if (input.quantity !== null) throw business('INVOICE_LINE_INVALID_INPUT', 'AREA_RATE line derives quantity automatically')
          quantity = recipient.unit.billableAreaM2 ?? 0
        } else if (method === 'FIXED') {
          if (input.quantity !== null && Number(input.quantity) !== 1) throw business('INVOICE_LINE_INVALID_INPUT', 'FIXED line quantity must be omitted or 1')
          quantity = 1
        } else {
          if (input.quantity === null) throw business('INVOICE_LINE_INVALID_INPUT', 'QUANTITY_RATE line requires quantity > 0')
          quantity = Number(input.quantity)
        }
      }
      return {
        id: store.nextId('invoiceLine'),
        lineNumber: index + 1,
        feeTypeId: feeType.id,
        feeRateId,
        descriptionSnapshot: input.description ?? feeType.feeName,
        calculationMethodSnapshot: method,
        unitOfMeasureSnapshot: feeType.unitOfMeasure,
        quantity,
        unitPrice,
        amount: lineAmount(quantity, unitPrice),
        paidAmount: 0,
      }
    })
  }

  const monthStartOf = (month: string) => `${month}-01`
  const invoiceNumber = (month: string, unitCode: string, revision: number) => `INV-${month.replace('-', '')}-${unitCode}-R${revision}`

  function validateDueDate(monthStart: string, dueDate: string | null) {
    if (dueDate === null || dueDate < monthStart) throw business('INVALID_DUE_DATE', 'dueDate must be on or after the 1st day of billingMonth')
  }

  function newInvoice(recipient: Recipient, month: string, dueDate: string, actorId: number, revision: number, replacesInvoiceId: number | null): Invoice {
    return {
      id: store.nextId('invoice'),
      invoiceNumber: invoiceNumber(month, recipient.unit.unitCode, revision),
      unitId: recipient.unit.id,
      billingMonth: month,
      revisionNumber: revision,
      responsibilityId: recipient.responsibilityId,
      billedPersonId: recipient.billedPersonId,
      billedPersonNameSnapshot: recipient.billedPersonName,
      unitCodeSnapshot: recipient.unit.unitCode,
      unitTypeSnapshot: recipient.unit.unitType,
      billableAreaM2Snapshot: recipient.unit.billableAreaM2 ?? 0,
      dueDate,
      status: 'DRAFT',
      replacesInvoiceId,
      createdByAccountId: actorId,
      createdAt: nowIso(),
      issuedByAccountId: null,
      issuedAt: null,
      cancelledByAccountId: null,
      cancelledAt: null,
      cancellationReason: null,
      version: 0,
      lines: [],
    }
  }

  const issue = (invoice: Invoice, actorId: number) => {
    invoice.status = 'ISSUED'
    invoice.issuedByAccountId = actorId
    invoice.issuedAt = nowIso()
    invoice.version += 1
  }

  const hasPayments = (invoice: Invoice) => invoice.lines.some((line) => line.paidAmount > 0)

  function totals(invoice: Invoice) {
    const totalAmount = invoice.lines.reduce((sum, line) => sum + line.amount, 0)
    const totalPaidAmount = invoice.lines.reduce((sum, line) => sum + line.paidAmount, 0)
    const paymentStatus = totalPaidAmount === 0 ? 'UNPAID' : totalPaidAmount >= totalAmount ? 'PAID' : 'PARTIALLY_PAID'
    return { totalAmount, totalPaidAmount, remainingAmount: totalAmount - totalPaidAmount, paymentStatus }
  }

  function toResponse(invoice: Invoice) {
    const { lines, ...rest } = invoice
    return {
      ...rest,
      ...totals(invoice),
      lines: lines.map((line) => ({ ...line, remainingAmount: line.amount - line.paidAmount })),
    }
  }

  function toSummary(invoice: Invoice) {
    return {
      id: invoice.id,
      invoiceNumber: invoice.invoiceNumber,
      unitId: invoice.unitId,
      billingMonth: invoice.billingMonth,
      revisionNumber: invoice.revisionNumber,
      billedPersonId: invoice.billedPersonId,
      billedPersonNameSnapshot: invoice.billedPersonNameSnapshot,
      unitCodeSnapshot: invoice.unitCodeSnapshot,
      unitTypeSnapshot: invoice.unitTypeSnapshot,
      dueDate: invoice.dueDate,
      status: invoice.status,
      ...totals(invoice),
      issuedAt: invoice.issuedAt,
      version: invoice.version,
    }
  }

  const activeInvoiceFor = (unitId: number, month: string) =>
    state.invoices.find((item) => item.unitId === unitId && item.billingMonth === month && item.status !== 'CANCELLED')

  async function listActiveUnits(ctx: Ctx): Promise<BackendUnit[]> {
    const units: BackendUnit[] = []
    for (let page = 0; ; page += 1) {
      const result = await ctx.backend<Paged<BackendUnit>>(`/units?status=ACTIVE&page=${page}&size=100`)
      units.push(...result.items)
      if (page + 1 >= result.totalPages) return units
    }
  }

  return [
    // ---------- BM-010: loại phí và đơn giá ----------
    {
      method: 'POST',
      pattern: /^\/api\/v1\/fee-types$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER')
        const v = new Validator(ctx.body)
        const feeCodeRaw = v.string('feeCode', { required: true, max: 40 })
        const feeName = v.string('feeName', { required: true, max: 150 })
        const calculationMethod = v.enumValue('calculationMethod', CALCULATION_METHODS, true)
        const unitOfMeasure = v.string('unitOfMeasure', { required: true, max: 24 })
        const mandatory = v.bool('mandatory', true)
        const active = v.bool('active', true)
        v.done()
        const feeCode = (feeCodeRaw ?? '').toUpperCase()
        if (!/^[A-Z0-9_-]{1,40}$/.test(feeCode)) throw business('FEE_CODE_INVALID', 'feeCode may contain only A-Z, 0-9, - and _')
        if (state.feeTypes.some((item) => item.feeCode === feeCode)) throw conflict('FEE_CODE_EXISTS', 'feeCode already exists')
        const feeType: FeeType = {
          id: store.nextId('feeType'),
          feeCode,
          feeName: feeName ?? '',
          calculationMethod: calculationMethod ?? 'FIXED',
          unitOfMeasure: unitOfMeasure ?? '',
          mandatory: mandatory ?? false,
          active: active ?? false,
          createdAt: nowIso(),
          version: 0,
        }
        state.feeTypes.push(feeType)
        store.save()
        return created(feeType, `/api/v1/fee-types/${feeType.id}`)
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/fee-types$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT')
        const { page, size } = pageParams(ctx.query)
        const method = enumParam(ctx.query, 'calculationMethod', CALCULATION_METHODS)
        const mandatory = boolParam(ctx.query, 'mandatory')
        const active = boolParam(ctx.query, 'active')
        const feeCode = ctx.query.get('feeCode')
        const items = state.feeTypes.filter(
          (item) =>
            containsIgnoreCase(item.feeCode, feeCode) &&
            (method === null || item.calculationMethod === method) &&
            (mandatory === null || item.mandatory === mandatory) &&
            (active === null || item.active === active),
        )
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/fee-types\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT')
        const feeType = findFeeType(Number(ctx.params[0]))
        if (!feeType) throw notFound('FeeType')
        return ok(feeType)
      },
    },
    {
      method: 'PUT',
      pattern: /^\/api\/v1\/fee-types\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER')
        const feeType = findFeeType(Number(ctx.params[0]))
        if (!feeType) throw notFound('FeeType')
        const v = new Validator(ctx.body)
        const feeName = v.string('feeName', { required: true, max: 150 })
        const calculationMethod = v.enumValue('calculationMethod', CALCULATION_METHODS, true)
        const unitOfMeasure = v.string('unitOfMeasure', { required: true, max: 24 })
        const mandatory = v.bool('mandatory', true)
        const active = v.bool('active', true)
        const version = v.integer('version', { required: true, min: 0 })
        v.done()
        if (version !== feeType.version) throw conflict('FEE_TYPE_VERSION_CONFLICT', 'Fee type was modified', 'CONCURRENCY_CONFLICT')
        if (calculationMethod !== feeType.calculationMethod) {
          const used =
            state.feeRates.some((rate) => rate.feeTypeId === feeType.id) ||
            state.invoices.some((invoice) => invoice.lines.some((line) => line.feeTypeId === feeType.id))
          if (used) throw conflict('FEE_TYPE_IN_USE', 'Cannot change calculationMethod after rates or invoice lines exist')
        }
        Object.assign(feeType, {
          feeName,
          calculationMethod,
          unitOfMeasure,
          mandatory,
          active,
          version: feeType.version + 1,
        })
        store.save()
        return ok(feeType)
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/fee-types\/(\d+)\/rates$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER')
        const feeType = findFeeType(Number(ctx.params[0]))
        if (!feeType) throw notFound('FeeType')
        const v = new Validator(ctx.body)
        const unitType = v.enumValue('unitType', UNIT_TYPES, true)
        const priceRaw = v.body.unitPrice
        const unitPrice = priceRaw === undefined || priceRaw === null ? null : parseDecimal(priceRaw)
        if (priceRaw === undefined || priceRaw === null) v.fail('unitPrice', 'unitPrice is required')
        else if (unitPrice === null || Number(unitPrice) < 0.0001) v.fail('unitPrice', 'unitPrice must be strictly positive')
        else if (fractionDigits(unitPrice) > 4 || integerDigits(unitPrice) > 14) v.fail('unitPrice', 'unitPrice has invalid precision')
        const validFrom = v.date('validFrom', true)
        const validTo = v.date('validTo')
        v.done()
        if (feeType.calculationMethod === 'EXTERNAL_AMOUNT') throw business('FEE_TYPE_METHOD_MISMATCH', 'EXTERNAL_AMOUNT fee types have no rates')
        if (validFrom && validTo && validTo <= validFrom) throw business('INVALID_EFFECTIVE_PERIOD', 'validTo must be after validFrom')
        const overlaps = state.feeRates.some(
          (rate) =>
            rate.feeTypeId === feeType.id &&
            rate.unitType === unitType &&
            (validTo === null || rate.validFrom < validTo) &&
            (rate.validTo === null || (validFrom !== null && rate.validTo > validFrom)),
        )
        if (overlaps) throw conflict('FEE_RATE_OVERLAP', 'Rate period overlaps an existing rate')
        const rate: FeeRate = {
          id: store.nextId('feeRate'),
          feeTypeId: feeType.id,
          unitType: unitType ?? 'APARTMENT',
          unitPrice: Number(unitPrice),
          validFrom: validFrom ?? '',
          validTo,
          recordedAt: nowIso(),
          closedByAccountId: null,
          closedAt: null,
        }
        state.feeRates.push(rate)
        store.save()
        return created(rate, `/api/v1/fee-types/${feeType.id}/rates/${rate.id}`)
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/fee-types\/(\d+)\/rates$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT')
        const feeTypeId = Number(ctx.params[0])
        if (!findFeeType(feeTypeId)) throw notFound('FeeType')
        const unitType = enumParam(ctx.query, 'unitType', UNIT_TYPES)
        const effectiveOn = dateParam(ctx.query, 'effectiveOn')
        const rates = state.feeRates
          .filter(
            (rate) =>
              rate.feeTypeId === feeTypeId &&
              (unitType === null || rate.unitType === unitType) &&
              (effectiveOn === null || (rate.validFrom <= effectiveOn && (rate.validTo === null || rate.validTo > effectiveOn))),
          )
          .sort((a, b) => UNIT_TYPES.indexOf(a.unitType) - UNIT_TYPES.indexOf(b.unitType) || b.validFrom.localeCompare(a.validFrom))
        return ok(rates)
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/fee-types\/(\d+)\/rates\/(\d+)\/close$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER')
        const rate = state.feeRates.find((item) => item.id === Number(ctx.params[1]) && item.feeTypeId === Number(ctx.params[0]))
        if (!rate) throw notFound('FeeRate')
        const v = new Validator(ctx.body)
        const validTo = v.date('validTo', true)
        v.done()
        if (rate.validTo !== null) throw conflict('FEE_RATE_ALREADY_CLOSED', 'Rate is already closed')
        if (validTo === null || validTo <= rate.validFrom) throw business('INVALID_EFFECTIVE_PERIOD', 'validTo must be after validFrom')
        rate.validTo = validTo
        rate.closedByAccountId = actor.accountId
        rate.closedAt = nowIso()
        store.save()
        return ok(rate)
      },
    },

    // ---------- BM-011 / BM-012: hóa đơn ----------
    {
      method: 'POST',
      pattern: /^\/api\/v1\/invoices$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const v = new Validator(ctx.body)
        const unitId = v.integer('unitId', { required: true, min: 1 })
        const month = v.yearMonth('billingMonth', true)
        const dueDate = v.date('dueDate', true)
        const inputs = readLines(v)
        v.done()
        const monthStart = monthStartOf(month ?? '')
        validateDueDate(monthStart, dueDate)
        const recipient = await recipientFor(ctx, unitId ?? 0, monthStart)
        if (!recipient) throw conflict('UNIT_NO_BILLING_RESPONSIBILITY', 'Unit has no billing responsibility on the 1st of billingMonth')
        if (activeInvoiceFor(recipient.unit.id, month ?? '')) throw conflict('INVOICE_ALREADY_EXISTS_FOR_MONTH', 'An invoice already exists for this unit and month')
        if (state.invoices.some((item) => item.unitId === recipient.unit.id && item.billingMonth === month)) {
          throw conflict('INVOICE_MONTH_REQUIRES_REPLACEMENT', 'A cancelled invoice exists; use replace instead')
        }
        const invoice = newInvoice(recipient, month ?? '', dueDate ?? '', actor.accountId, 1, null)
        invoice.lines = buildLines(inputs, recipient, monthStart)
        state.invoices.push(invoice)
        store.save()
        return created(toResponse(invoice), `/api/v1/invoices/${invoice.id}`)
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/invoices\/generate-monthly$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const v = new Validator(ctx.body)
        const month = v.yearMonth('billingMonth', true)
        const dueDate = v.date('dueDate', true)
        const issueImmediately = v.bool('issueImmediately') ?? false
        v.done()
        const monthStart = monthStartOf(month ?? '')
        validateDueDate(monthStart, dueDate)
        const feeTypes = state.feeTypes.filter(
          (item) => item.mandatory && item.active && (item.calculationMethod === 'AREA_RATE' || item.calculationMethod === 'FIXED'),
        )
        if (feeTypes.length === 0) throw business('INVOICE_EMPTY_LINES', 'No mandatory active AREA_RATE/FIXED fee types')
        const units = await listActiveUnits(ctx)
        const createdInvoices: Invoice[] = []
        const skippedUnits: { unitId: number; unitCode: string; reasonCode: string; reasonMessage: string }[] = []
        const skip = (unit: BackendUnit, reasonCode: string, reasonMessage: string) =>
          skippedUnits.push({ unitId: unit.id, unitCode: unit.unitCode, reasonCode, reasonMessage })
        for (const unit of units) {
          if (activeInvoiceFor(unit.id, month ?? '')) {
            skip(unit, 'SKIPPED_ALREADY_EXISTS', 'An active invoice already exists for this month')
            continue
          }
          if (state.invoices.some((item) => item.unitId === unit.id && item.billingMonth === month)) {
            skip(unit, 'SKIPPED_REQUIRES_MANUAL_REPLACEMENT', 'A cancelled invoice exists; replace it manually')
            continue
          }
          const recipient = await recipientFor(ctx, unit.id, monthStart)
          if (!recipient) {
            skip(unit, 'SKIPPED_MISSING_RESPONSIBILITY', 'No billing responsibility on the 1st of the month')
            continue
          }
          const missing = feeTypes.find((feeType) => !rateOn(feeType.id, unit.unitType, monthStart))
          if (missing) {
            skip(unit, 'SKIPPED_MISSING_FEE_RATE', `No rate for ${missing.feeCode} and ${unit.unitType}`)
            continue
          }
          const invoice = newInvoice(recipient, month ?? '', dueDate ?? '', actor.accountId, 1, null)
          invoice.lines = buildLines(
            feeTypes.map((feeType) => ({ feeTypeId: feeType.id, quantity: null, externalAmount: null, description: null })),
            recipient,
            monthStart,
          )
          if (issueImmediately) issue(invoice, actor.accountId)
          state.invoices.push(invoice)
          createdInvoices.push(invoice)
        }
        store.save()
        return ok({
          billingMonth: month,
          totalActiveUnits: units.length,
          createdCount: createdInvoices.length,
          skippedCount: skippedUnits.length,
          createdInvoices: createdInvoices.map(toSummary),
          skippedUnits,
        })
      },
    },
    // Mock không dựng file .xlsx theo template của backend; xuất Excel chỉ chạy với backend thật.
    {
      method: 'GET',
      pattern: /^\/api\/v1\/invoices\/(?:\d+\/)?export\/excel$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT', 'USER')
        throw new HttpError(501, 'NOT_IMPLEMENTED', 'Excel export is not available in the dev mock')
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/invoices$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER', 'ACCOUNTANT', 'USER')
        const { page, size } = pageParams(ctx.query)
        const unitId = intParam(ctx.query, 'unitId')
        let billedPersonId = intParam(ctx.query, 'billedPersonId')
        const monthRaw = ctx.query.get('billingMonth')
        if (monthRaw && !isYearMonth(monthRaw)) throw badRequest('TYPE_MISMATCH', 'billingMonth must be YYYY-MM')
        const status = enumParam(ctx.query, 'status', INVOICE_STATUSES)
        const unitCode = ctx.query.get('unitCode')
        const staff = actor.roles.includes('MANAGER') || actor.roles.includes('ACCOUNTANT')
        let allowed: readonly InvoiceStatus[] = INVOICE_STATUSES
        if (!staff) {
          // L-07: cư dân chỉ xem hóa đơn đã phát hành/đã hủy của chính mình.
          if (actor.personId === null) throw new HttpError(403, 'FORBIDDEN', 'Verified person profile is required')
          if (billedPersonId !== null && billedPersonId !== actor.personId) throw new HttpError(403, 'FORBIDDEN', 'USER can only search own invoices')
          billedPersonId = actor.personId
          allowed = ['ISSUED', 'CANCELLED']
        }
        const items = state.invoices
          .filter(
            (invoice) =>
              allowed.includes(invoice.status) &&
              (status === null || invoice.status === status) &&
              (unitId === null || invoice.unitId === unitId) &&
              (billedPersonId === null || invoice.billedPersonId === billedPersonId) &&
              (!monthRaw || invoice.billingMonth === monthRaw) &&
              containsIgnoreCase(invoice.unitCodeSnapshot, unitCode),
          )
          .sort((a, b) => b.billingMonth.localeCompare(a.billingMonth) || a.unitCodeSnapshot.localeCompare(b.unitCodeSnapshot) || b.id - a.id)
          .map(toSummary)
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/invoices\/(\d+)$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER', 'ACCOUNTANT', 'USER')
        const invoice = findInvoice(Number(ctx.params[0]))
        const staff = actor.roles.includes('MANAGER') || actor.roles.includes('ACCOUNTANT')
        if (!staff && (invoice.status === 'DRAFT' || invoice.billedPersonId !== actor.personId)) {
          throw new HttpError(403, 'FORBIDDEN', 'You do not have permission to view this invoice')
        }
        return ok(toResponse(invoice))
      },
    },
    {
      method: 'PUT',
      pattern: /^\/api\/v1\/invoices\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'ACCOUNTANT')
        const invoice = findInvoice(Number(ctx.params[0]))
        const v = new Validator(ctx.body)
        const dueDate = v.date('dueDate', true)
        const inputs = readLines(v)
        const version = v.integer('version', { required: true, min: 0 })
        v.done()
        if (version !== invoice.version) throw conflict('INVOICE_VERSION_CONFLICT', 'Invoice was modified', 'CONCURRENCY_CONFLICT')
        if (invoice.status !== 'DRAFT') throw conflict('INVOICE_NOT_DRAFT', 'Only DRAFT invoices can be edited')
        const monthStart = monthStartOf(invoice.billingMonth)
        validateDueDate(monthStart, dueDate)
        const recipient = await recipientFor(ctx, invoice.unitId, monthStart)
        if (!recipient) throw conflict('UNIT_NO_BILLING_RESPONSIBILITY', 'Unit has no billing responsibility on the 1st of billingMonth')
        invoice.lines = buildLines(inputs, recipient, monthStart)
        invoice.dueDate = dueDate ?? invoice.dueDate
        invoice.version += 1
        store.save()
        return ok(toResponse(invoice))
      },
    },
    {
      method: 'DELETE',
      pattern: /^\/api\/v1\/invoices\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'ACCOUNTANT')
        const invoice = findInvoice(Number(ctx.params[0]))
        if (invoice.status !== 'DRAFT') throw conflict('INVOICE_NOT_DRAFT', 'Only DRAFT invoices can be deleted')
        state.invoices.splice(state.invoices.indexOf(invoice), 1)
        store.save()
        return noContent()
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/invoices\/(\d+)\/issue$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const invoice = findInvoice(Number(ctx.params[0]))
        if (invoice.status !== 'DRAFT') throw conflict('INVOICE_NOT_DRAFT', 'Only DRAFT invoices can be issued')
        if (invoice.lines.length === 0) throw conflict('INVOICE_EMPTY_LINES', 'Invoice has no lines')
        issue(invoice, actor.accountId)
        store.save()
        return ok(toResponse(invoice))
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/invoices\/(\d+)\/cancel$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const invoice = findInvoice(Number(ctx.params[0]))
        const v = new Validator(ctx.body)
        const reason = v.string('reason', { required: true, max: 255 })
        v.done()
        if (invoice.status === 'CANCELLED') throw conflict('INVOICE_ALREADY_CANCELLED', 'Invoice is already cancelled')
        if (hasPayments(invoice)) throw conflict('INVOICE_HAS_PAYMENTS', 'Invoice has payments; void them first')
        invoice.status = 'CANCELLED'
        invoice.cancelledByAccountId = actor.accountId
        invoice.cancelledAt = nowIso()
        invoice.cancellationReason = reason
        invoice.version += 1
        store.save()
        return ok(toResponse(invoice))
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/invoices\/(\d+)\/replace$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'ACCOUNTANT')
        const previous = findInvoice(Number(ctx.params[0]))
        const v = new Validator(ctx.body)
        const reason = v.string('cancellationReason', { max: 255 })
        const dueDate = v.date('dueDate', true)
        const inputs = readLines(v)
        const issueImmediately = v.bool('issueImmediately') ?? false
        v.done()
        if (previous.status === 'DRAFT') throw conflict('INVOICE_NOT_REPLACEABLE_STATE', 'Edit the DRAFT invoice instead of replacing it')
        if (hasPayments(previous)) throw conflict('INVOICE_HAS_PAYMENTS', 'Invoice has payments; void them first')
        if (state.invoices.some((item) => item.replacesInvoiceId === previous.id)) throw conflict('INVOICE_ALREADY_REPLACED', 'Invoice has already been replaced')
        if (previous.status === 'ISSUED' && !reason) throw business('INVOICE_LINE_INVALID_INPUT', 'cancellationReason is required to replace an ISSUED invoice')
        const monthStart = monthStartOf(previous.billingMonth)
        validateDueDate(monthStart, dueDate)
        const recipient = await recipientFor(ctx, previous.unitId, monthStart)
        if (!recipient) throw conflict('UNIT_NO_BILLING_RESPONSIBILITY', 'Unit has no billing responsibility on the 1st of billingMonth')
        const lines = buildLines(inputs, recipient, monthStart)
        if (previous.status === 'ISSUED') {
          previous.status = 'CANCELLED'
          previous.cancelledByAccountId = actor.accountId
          previous.cancelledAt = nowIso()
          previous.cancellationReason = reason
          previous.version += 1
        }
        const revision = Math.max(...state.invoices.filter((item) => item.unitId === previous.unitId && item.billingMonth === previous.billingMonth).map((item) => item.revisionNumber)) + 1
        const invoice = newInvoice(recipient, previous.billingMonth, dueDate ?? '', actor.accountId, revision, previous.id)
        invoice.lines = lines
        if (issueImmediately) issue(invoice, actor.accountId)
        state.invoices.push(invoice)
        store.save()
        return created(toResponse(invoice), `/api/v1/invoices/${invoice.id}`)
      },
    },
  ]
}

/** Dùng bởi mock collection: phân bổ/hoàn đảo tiền vào dòng hóa đơn (BillingObligationGateway). */
export function billingGateway(store: Store) {
  const lineById = (lineId: number) => {
    for (const invoice of store.state.invoices) {
      const line = invoice.lines.find((item) => item.id === lineId)
      if (line) return { invoice, line }
    }
    throw notFound('InvoiceLine')
  }
  return {
    check(lineId: number, amount: number) {
      const { invoice, line } = lineById(lineId)
      if (invoice.status !== 'ISSUED') throw conflict('INVOICE_NOT_PAYABLE', 'Invoice is not ISSUED')
      if (amount > line.amount - line.paidAmount) throw conflict('PAYMENT_EXCEEDS_REMAINING_DEBT', 'Amount exceeds the remaining debt')
    },
    allocate(lineId: number, amount: number) {
      lineById(lineId).line.paidAmount += amount
    },
    reverse(lineId: number, amount: number) {
      const { line } = lineById(lineId)
      if (amount > line.paidAmount) throw conflict('PAYMENT_REVERSAL_EXCEEDS_PAID', 'Reversal exceeds paid amount')
      line.paidAmount -= amount
    },
  }
}
