// Dựng dữ liệu riêng cho mỗi lần chạy qua API thật, để test chạy được cả trên DB dev mới chỉ có 4 tài khoản.
// Mỗi lần chạy tạo một căn hộ và một loại phí mới (mã có hậu tố thời gian), không đụng dữ liệu sẵn có.
import { apiAs, USERS, type Api } from './session'

export type IssuedInvoice = { invoiceId: number; lineId: number; amount: number; unitCode: string }

type Paged<T> = { items: T[] }
type Account = { accountId: number; username: string; person: { personId: number } | null }

const pad = (value: number) => String(value).padStart(2, '0')

export function stamp(): string {
  return Date.now().toString(36).toUpperCase()
}

export async function residentAccount(baseURL: string): Promise<Account> {
  const admin = await apiAs(baseURL, USERS.admin)
  try {
    const page = await admin.call<Paged<Account>>('GET', `/admin/accounts?username=${USERS.resident}&page=0&size=5`)
    const account = page.items.find((item) => item.username === USERS.resident)
    if (!account?.person) throw new Error('dev_resident chưa liên kết hồ sơ người; chạy lại frontend/dev/seed-dev-accounts.sh')
    return account
  } finally {
    await admin.dispose()
  }
}

/** Căn hộ mới do dev_resident sở hữu và chịu phí, kèm một hóa đơn tháng hiện tại đã phát hành. */
export async function createIssuedInvoiceForResident(baseURL: string): Promise<IssuedInvoice> {
  const resident = await residentAccount(baseURL)
  const personId = resident.person!.personId
  const suffix = stamp()
  const today = new Date()
  const billingMonth = `${today.getFullYear()}-${pad(today.getMonth() + 1)}`
  const since = `${today.getFullYear()}-01-01`
  const due = new Date(today.getFullYear(), today.getMonth() + 1, 15)
  const dueDate = `${due.getFullYear()}-${pad(due.getMonth() + 1)}-${pad(due.getDate())}`

  const manager = await apiAs(baseURL, USERS.manager)
  const accountant = await apiAs(baseURL, USERS.accountant)
  try {
    const unitCode = `E2E-${suffix}`
    const unit = await manager.call<{ id: number }>('POST', '/units', {
      unitCode,
      floorNumber: 3,
      unitType: 'APARTMENT',
      billableAreaM2: 60,
    })
    await manager.call('POST', `/units/${unit.id}/activate`)
    const ownership = await manager.call<{ id: number }>('POST', `/units/${unit.id}/ownerships`, {
      ownerPersonId: personId,
      sharePercentage: 100,
      validFrom: since,
    })
    await manager.call('POST', `/units/${unit.id}/billing-responsibilities`, {
      responsiblePersonId: personId,
      responsibilityType: 'OWNER',
      ownershipId: ownership.id,
      validFrom: since,
    })
    // Không bắt buộc để không lọt vào các lần lập hóa đơn hàng loạt khác trên DB dev.
    const feeType = await manager.call<{ id: number }>('POST', '/fee-types', {
      feeCode: `E2E_${suffix}`,
      feeName: `Phí kiểm thử E2E ${suffix}`,
      calculationMethod: 'FIXED',
      unitOfMeasure: 'căn',
      mandatory: false,
      active: true,
    })
    await manager.call('POST', `/fee-types/${feeType.id}/rates`, {
      unitType: 'APARTMENT',
      unitPrice: 150000,
      validFrom: since,
    })

    const draft = await accountant.call<{ id: number }>('POST', '/invoices', {
      unitId: unit.id,
      billingMonth,
      dueDate,
      lines: [{ feeTypeId: feeType.id }],
    })
    const issued = await accountant.call<{ id: number; totalAmount: number; lines: { id: number }[] }>(
      'POST',
      `/invoices/${draft.id}/issue`,
    )
    return { invoiceId: issued.id, lineId: issued.lines[0].id, amount: Number(issued.totalAmount), unitCode }
  } finally {
    await manager.dispose()
    await accountant.dispose()
  }
}

export async function withApi<T>(baseURL: string, username: string, run: (api: Api) => Promise<T>): Promise<T> {
  const api = await apiAs(baseURL, username)
  try {
    return await run(api)
  } finally {
    await api.dispose()
  }
}
