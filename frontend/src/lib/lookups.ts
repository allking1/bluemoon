// Bộ nhớ đệm tra cứu tên theo ID. API hộ/sở hữu/cư trú chỉ trả personId, unitId, householdId.
import { getFeeType, type FeeType } from '../api/billing'
import { getCampaign, type Campaign } from '../api/contribution'
import { getPerson, type Person, getAccount, type UserProfile } from '../api/identity'
import { getUnit, type Unit } from '../api/property'
import { getHousehold, type Household } from '../api/residency'

const stores: Map<number, unknown>[] = []

/** Xóa mọi bộ nhớ đệm tra cứu, gọi khi đổi tài khoản: kết quả (kể cả 403 lưu dạng null) phụ thuộc quyền người xem. */
export function clearLookupCaches() {
  for (const store of stores) store.clear()
}

function cached<T>(loader: (id: number) => Promise<T>) {
  const store = new Map<number, Promise<T | null>>()
  stores.push(store)
  return {
    get(id: number): Promise<T | null> {
      let entry = store.get(id)
      if (!entry) {
        entry = loader(id).catch(() => null) // 403/404: hiển thị ID thay cho tên
        store.set(id, entry)
      }
      return entry
    },
    invalidate(id: number) {
      store.delete(id)
    },
  }
}

export const personLookup = cached<Person>(getPerson)
export const accountLookup = cached<UserProfile>(getAccount)
export const unitLookup = cached<Unit>(getUnit)
export const householdLookup = cached<Household>(getHousehold)
export const feeTypeLookup = cached<FeeType>(getFeeType)
export const campaignLookup = cached<Campaign>(getCampaign)

