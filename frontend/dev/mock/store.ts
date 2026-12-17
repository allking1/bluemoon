// CHỈ DÙNG CHO DEV. Dữ liệu của mock giữ trong bộ nhớ và ghi ra một file JSON (đã gitignore) để
// khởi động lại dev server không mất dữ liệu. Xóa file đó để làm lại từ dữ liệu mẫu.
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs'
import { dirname } from 'node:path'

export type UnitType = 'APARTMENT' | 'PENTHOUSE' | 'KIOSK'
export const UNIT_TYPES: readonly UnitType[] = ['APARTMENT', 'PENTHOUSE', 'KIOSK']

export type CalculationMethod = 'AREA_RATE' | 'QUANTITY_RATE' | 'FIXED' | 'EXTERNAL_AMOUNT'
export const CALCULATION_METHODS: readonly CalculationMethod[] = ['AREA_RATE', 'QUANTITY_RATE', 'FIXED', 'EXTERNAL_AMOUNT']

export type FeeType = {
  id: number
  feeCode: string
  feeName: string
  calculationMethod: CalculationMethod
  unitOfMeasure: string
  mandatory: boolean
  active: boolean
  createdAt: string
  version: number
}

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

export type InvoiceStatus = 'DRAFT' | 'ISSUED' | 'CANCELLED'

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
}

export type Invoice = {
  id: number
  invoiceNumber: string
  unitId: number
  billingMonth: string
  revisionNumber: number
  responsibilityId: number
  billedPersonId: number
  billedPersonNameSnapshot: string
  unitCodeSnapshot: string
  unitTypeSnapshot: UnitType
  billableAreaM2Snapshot: number
  dueDate: string
  status: InvoiceStatus
  replacesInvoiceId: number | null
  createdByAccountId: number
  createdAt: string
  issuedByAccountId: number | null
  issuedAt: string | null
  cancelledByAccountId: number | null
  cancelledAt: string | null
  cancellationReason: string | null
  version: number
  lines: InvoiceLine[]
}

export type Receipt = {
  id: number
  receiptNumber: string
  purposeType: 'FEE' | 'CONTRIBUTION'
  invoiceLineId: number | null
  campaignId: number | null
  householdId: number | null
  amount: number
}

export type Payment = {
  id: number
  paymentNumber: string
  payerPersonId: number | null
  payerNameSnapshot: string
  totalAmount: number
  paymentMethod: 'CASH' | 'BANK_TRANSFER'
  bankReference: string | null
  receivedAt: string
  recordedByAccountId: number
  recordedAt: string
  status: 'POSTED' | 'VOIDED'
  idempotencyKey: string
  requestHash: string
  voidedByAccountId: number | null
  voidedAt: string | null
  voidReason: string | null
  version: number
  receipts: Receipt[]
}

export type Campaign = {
  campaignId: number
  campaignCode: string
  campaignName: string
  description: string | null
  startsOn: string
  endsOn: string | null
  status: 'DRAFT' | 'OPEN' | 'CLOSED'
  createdByAccountId: number | null
  createdAt: string
  openedByAccountId: number | null
  openedAt: string | null
  closedByAccountId: number | null
  closedAt: string | null
  version: number
}

export type NotificationMessage = {
  messageId: number
  sourceType: 'MANUAL' | 'SYSTEM'
  category: string
  priority: string
  title: string
  content: string
  targetType: string
  unitAudience: string | null
  targetValues: string[]
  referenceType: string | null
  referenceId: number | null
  status: 'DRAFT' | 'PUBLISHED'
  createdByAccountId: number | null
  publishedByAccountId: number | null
  publishedAt: string | null
  createdAt: string
  version: number
}

export type NotificationRecipient = {
  recipientId: number
  messageId: number
  accountId: number
  deliveredAt: string
  readAt: string | null
}

export type State = {
  sequences: Record<string, number>
  feeTypes: FeeType[]
  feeRates: FeeRate[]
  invoices: Invoice[]
  payments: Payment[]
  campaigns: Campaign[]
  messages: NotificationMessage[]
  recipients: NotificationRecipient[]
}

export const BUSINESS_ZONE = 'Asia/Ho_Chi_Minh'

/** Ngày YYYY-MM-DD theo giờ Việt Nam của một thời điểm (mặc định bây giờ). */
export function businessDate(instant: Date = new Date()): string {
  return new Intl.DateTimeFormat('en-CA', { timeZone: BUSINESS_ZONE, year: 'numeric', month: '2-digit', day: '2-digit' }).format(instant)
}

export const nowIso = () => new Date().toISOString()

function seed(): State {
  const createdAt = '2026-01-01T00:00:00Z'
  const state: State = {
    sequences: {},
    feeTypes: [],
    feeRates: [],
    invoices: [],
    payments: [],
    campaigns: [],
    messages: [],
    recipients: [],
  }
  const feeTypes: Omit<FeeType, 'id' | 'createdAt' | 'version'>[] = [
    { feeCode: 'PHI_QUAN_LY', feeName: 'Phí quản lý chung cư', calculationMethod: 'AREA_RATE', unitOfMeasure: 'm²', mandatory: true, active: true },
    { feeCode: 'PHI_VE_SINH', feeName: 'Phí vệ sinh', calculationMethod: 'FIXED', unitOfMeasure: 'căn', mandatory: true, active: true },
    { feeCode: 'GUI_XE_MAY', feeName: 'Phí gửi xe máy', calculationMethod: 'QUANTITY_RATE', unitOfMeasure: 'xe', mandatory: false, active: true },
    { feeCode: 'TIEN_NUOC', feeName: 'Tiền nước', calculationMethod: 'EXTERNAL_AMOUNT', unitOfMeasure: 'kỳ', mandatory: false, active: true },
  ]
  for (const feeType of feeTypes) state.feeTypes.push({ ...feeType, id: nextId(state, 'feeType'), createdAt, version: 0 })
  const prices: Record<string, Record<UnitType, number>> = {
    PHI_QUAN_LY: { APARTMENT: 7000, PENTHOUSE: 9000, KIOSK: 12000 },
    PHI_VE_SINH: { APARTMENT: 30000, PENTHOUSE: 50000, KIOSK: 40000 },
    GUI_XE_MAY: { APARTMENT: 70000, PENTHOUSE: 70000, KIOSK: 70000 },
  }
  for (const feeType of state.feeTypes) {
    const byType = prices[feeType.feeCode]
    if (!byType) continue
    for (const unitType of UNIT_TYPES) {
      state.feeRates.push({
        id: nextId(state, 'feeRate'),
        feeTypeId: feeType.id,
        unitType,
        unitPrice: byType[unitType],
        validFrom: '2026-01-01',
        validTo: null,
        recordedAt: createdAt,
        closedByAccountId: null,
        closedAt: null,
      })
    }
  }
  state.campaigns.push(
    {
      campaignId: nextId(state, 'campaign'),
      campaignCode: 'TET-2027',
      campaignName: 'Quỹ Tết cho hộ khó khăn 2027',
      description: 'Đợt vận động tự nguyện dịp Tết Nguyên Đán',
      startsOn: '2026-12-01',
      endsOn: '2027-02-01',
      status: 'OPEN',
      createdByAccountId: null,
      createdAt: '2026-11-25T02:00:00Z',
      openedByAccountId: null,
      openedAt: '2026-11-30T02:00:00Z',
      closedByAccountId: null,
      closedAt: null,
      version: 1,
    },
    {
      campaignId: nextId(state, 'campaign'),
      campaignCode: 'KHUYEN-HOC-2027',
      campaignName: 'Quỹ khuyến học 2027',
      description: null,
      startsOn: '2027-05-01',
      endsOn: '2027-07-01',
      status: 'DRAFT',
      createdByAccountId: null,
      createdAt: '2026-12-01T02:00:00Z',
      openedByAccountId: null,
      openedAt: null,
      closedByAccountId: null,
      closedAt: null,
      version: 0,
    },
  )
  state.messages.push({
    messageId: nextId(state, 'message'),
    sourceType: 'MANUAL',
    category: 'MAINTENANCE',
    priority: 'IMPORTANT',
    title: 'Bảo trì thang máy sảnh A',
    content: 'Ban quản lý bảo trì thang máy sảnh A từ 09:00 đến 11:00 ngày 15/12/2026. Mong cư dân thông cảm.',
    targetType: 'ALL_ACTIVE_ACCOUNTS',
    unitAudience: null,
    targetValues: [],
    referenceType: null,
    referenceId: null,
    status: 'PUBLISHED',
    createdByAccountId: null,
    publishedByAccountId: null,
    publishedAt: '2026-12-10T02:00:00Z',
    createdAt: '2026-12-10T01:30:00Z',
    version: 0,
  })
  return state
}

export function nextId(state: State, name: string): number {
  const value = (state.sequences[name] ?? 0) + 1
  state.sequences[name] = value
  return value
}

export class Store {
  readonly state: State
  readonly #file: string

  constructor(file: string) {
    this.#file = file
    this.state = existsSync(file) ? (JSON.parse(readFileSync(file, 'utf8')) as State) : seed()
    this.save()
  }

  nextId(name: string) {
    return nextId(this.state, name)
  }

  save() {
    mkdirSync(dirname(this.#file), { recursive: true })
    writeFileSync(this.#file, JSON.stringify(this.state, null, 2))
  }
}

// ---------- Số thập phân: tính bằng số nguyên ×10⁴ để không dính sai số dấu phẩy động ----------

const SCALE = 10_000n

export const DECIMAL_PATTERN = /^\d+(\.\d+)?$/

/** Nhận số hoặc chuỗi thập phân không âm; trả null nếu sai định dạng. */
export function parseDecimal(value: unknown): string | null {
  if (typeof value === 'number' && Number.isFinite(value) && value >= 0) return String(value)
  if (typeof value === 'string' && DECIMAL_PATTERN.test(value.trim())) return value.trim()
  return null
}

export function fractionDigits(decimal: string) {
  const dot = decimal.indexOf('.')
  return dot === -1 ? 0 : decimal.length - dot - 1
}

export function integerDigits(decimal: string) {
  return decimal.split('.')[0].replace(/^0+(?=\d)/, '').length
}

function scaled(decimal: string): bigint {
  const [whole, frac = ''] = decimal.split('.')
  return BigInt(whole) * SCALE + BigInt((frac + '0000').slice(0, 4))
}

/** Thành tiền VND = làm tròn HALF_UP(số lượng × đơn giá) về đồng (L-09). */
export function lineAmount(quantity: number, unitPrice: number): number {
  const product = scaled(String(quantity)) * scaled(String(unitPrice))
  return Number((product + SCALE * SCALE / 2n) / (SCALE * SCALE))
}
