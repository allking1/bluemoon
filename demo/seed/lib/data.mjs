// Dữ liệu giả hoàn toàn cho môi trường demo LAN.
// CCCD dùng tiền tố 099 (không trùng mã tỉnh thật), SĐT 0900xxxxxx, email @bluemoon.demo.

const SURNAMES = ['Nguyễn', 'Trần', 'Lê', 'Phạm', 'Hoàng', 'Huỳnh', 'Phan', 'Vũ', 'Võ', 'Đặng', 'Bùi', 'Đỗ']
const MIDDLES_M = ['Văn', 'Minh', 'Quốc', 'Đức', 'Thanh', 'Gia', 'Hữu', 'Tuấn']
const MIDDLES_F = ['Thị', 'Ngọc', 'Thu', 'Hồng', 'Phương', 'Khánh', 'Lan', 'Thảo']
const NAMES_M = ['An', 'Bình', 'Dũng', 'Huy', 'Khang', 'Long', 'Nam', 'Phong', 'Quân', 'Sơn', 'Thành', 'Việt']
const NAMES_F = ['Anh', 'Chi', 'Hà', 'Hương', 'Linh', 'Mai', 'Nga', 'Oanh', 'Quỳnh', 'Trang', 'Uyên', 'Yến']

const pad = (n, len) => String(n).padStart(len, '0')

export const ADMIN_PERSON = {
  fullName: 'Nguyễn Quản Trị',
  dateOfBirth: '1985-03-15',
  gender: 'MALE',
  identityNumber: '099000000001',
  phoneNumber: '0900000001',
  email: 'demo.admin@bluemoon.demo',
}

export const NAMED_STAFF_AND_RESIDENTS = [
  {
    key: 'manager',
    username: 'manager',
    role: 'MANAGER',
    fullName: 'Trần Ban Quản Lý',
    dateOfBirth: '1987-06-20',
    gender: 'MALE',
    identityNumber: '099000000002',
    phoneNumber: '0900000002',
    email: 'demo.manager@bluemoon.demo',
    claimedUnitCode: null,
  },
  {
    key: 'accountant',
    username: 'accountant',
    role: 'ACCOUNTANT',
    fullName: 'Lê Thị Kế Toán',
    dateOfBirth: '1990-09-12',
    gender: 'FEMALE',
    identityNumber: '099000000003',
    phoneNumber: '0900000003',
    email: 'demo.accountant@bluemoon.demo',
    claimedUnitCode: null,
  },
  {
    key: 'cudan.an',
    username: 'cudan.an',
    role: 'USER',
    fullName: 'Nguyễn Minh An',
    dateOfBirth: '1991-04-10',
    gender: 'MALE',
    identityNumber: '099000000004',
    phoneNumber: '0900000004',
    email: 'demo.an@bluemoon.demo',
    claimedUnitCode: 'A-0201',
  },
  {
    key: 'cudan.cu',
    username: 'cudan.cu',
    role: 'USER',
    fullName: 'Phạm Hoàng Cửu',
    dateOfBirth: '1982-11-05',
    gender: 'MALE',
    identityNumber: '099000000005',
    phoneNumber: '0900000005',
    email: 'demo.cu@bluemoon.demo',
    claimedUnitCode: 'A-0201',
  },
  {
    key: 'cudan.binh',
    username: 'cudan.binh',
    role: 'USER',
    fullName: 'Hoàng Thanh Bình',
    dateOfBirth: '1988-07-19',
    gender: 'MALE',
    identityNumber: '099000000006',
    phoneNumber: '0900000006',
    email: 'demo.binh@bluemoon.demo',
    claimedUnitCode: 'A-0202',
  },
  {
    key: 'cudan.chi',
    username: 'cudan.chi',
    role: 'USER',
    fullName: 'Vũ Ngọc Chi',
    dateOfBirth: '1993-02-24',
    gender: 'FEMALE',
    identityNumber: '099000000007',
    phoneNumber: '0900000007',
    email: 'demo.chi@bluemoon.demo',
    claimedUnitCode: 'A-0203',
  },
  {
    key: 'cudan.dung',
    username: 'cudan.dung',
    role: 'USER',
    fullName: 'Đặng Quốc Dũng',
    dateOfBirth: '1984-08-30',
    gender: 'MALE',
    identityNumber: '099000000008',
    phoneNumber: '0900000008',
    email: 'demo.dung@bluemoon.demo',
    claimedUnitCode: 'A-0204',
  },
  {
    key: 'cudan.em',
    username: 'cudan.em',
    role: 'USER',
    fullName: 'Bùi Thu Em',
    dateOfBirth: '1994-12-03',
    gender: 'FEMALE',
    identityNumber: '099000000009',
    phoneNumber: '0900000009',
    email: 'demo.em@bluemoon.demo',
    claimedUnitCode: 'K-0103',
  },
]

export const PENDING_AND_REJECTED_ACCOUNTS = [
  { username: 'cudan.cho1', claimedFullName: 'Đỗ Khánh Hòa', claimedUnitCode: 'A-0501', action: 'PENDING' },
  { username: 'cudan.cho2', claimedFullName: 'Phan Hữu Lộc', claimedUnitCode: 'A-0602', action: 'PENDING' },
  {
    username: 'cudan.tuchoi',
    claimedFullName: 'Võ Minh Tạm',
    claimedUnitCode: 'A-9999',
    action: 'REJECT',
    reviewReason: 'Mã căn hộ tự khai chưa khớp hồ sơ chủ sở hữu; vui lòng kiểm tra lại và gửi đơn mới',
  },
]

// Sinh 52 Person giả bổ sung (tổng 61 Person cùng admin + 8 tài khoản đặt tên ở trên) với CCCD duy nhất 099000000010..099000000061.
export function buildExtraPersons(count = 52) {
  const list = []
  for (let i = 0; i < count; i += 1) {
    const seq = 10 + i
    const isMale = i % 2 === 0
    const surname = SURNAMES[i % SURNAMES.length]
    const middle = isMale ? MIDDLES_M[i % MIDDLES_M.length] : MIDDLES_F[i % MIDDLES_F.length]
    const given = isMale ? NAMES_M[(i * 3) % NAMES_M.length] : NAMES_F[(i * 3) % NAMES_F.length]
    const year = 1972 + (i % 30)
    const month = pad((i % 12) + 1, 2)
    const day = pad((i % 27) + 1, 2)
    list.push({
      key: `p${seq}`,
      fullName: `${surname} ${middle} ${given}`,
      dateOfBirth: `${year}-${month}-${day}`,
      gender: isMale ? 'MALE' : 'FEMALE',
      identityNumber: `099${pad(seq, 9)}`,
      phoneNumber: `0900${pad(seq, 6)}`,
      email: `demo.p${seq}@bluemoon.demo`,
    })
  }
  return list
}

// 30 căn: 3 KIOSK tầng 1, 24 APARTMENT tầng 2–7, 2 PENTHOUSE tầng 8, 1 căn DRAFT.
export const UNITS_SPEC = [
  { unitCode: 'K-0101', floorNumber: 1, unitType: 'KIOSK', billableAreaM2: '45.00', active: true },
  { unitCode: 'K-0102', floorNumber: 1, unitType: 'KIOSK', billableAreaM2: '52.50', active: true },
  { unitCode: 'K-0103', floorNumber: 1, unitType: 'KIOSK', billableAreaM2: '38.00', active: true },
  ...[2, 3, 4, 5, 6, 7].flatMap((floor) => {
    const areas = ['62.50', '75.00', '84.50', '96.00']
    return [1, 2, 3, 4].map((idx) => ({
      unitCode: `A-0${floor}0${idx}`,
      floorNumber: floor,
      unitType: 'APARTMENT',
      billableAreaM2: areas[(floor + idx) % areas.length],
      active: true,
    }))
  }),
  { unitCode: 'P-0801', floorNumber: 8, unitType: 'PENTHOUSE', billableAreaM2: '145.00', active: true },
  { unitCode: 'P-0802', floorNumber: 8, unitType: 'PENTHOUSE', billableAreaM2: '162.50', active: true },
  { unitCode: 'A-0803', floorNumber: 8, unitType: 'APARTMENT', billableAreaM2: null, active: false },
]

export const DEMO_ACCOUNTS_SUMMARY = [
  { username: 'admin', role: 'ADMIN', hint: 'Duyệt 2 đơn xác minh PENDING (cudan.cho1, cudan.cho2), quản trị tài khoản & vai trò' },
  { username: 'manager', role: 'MANAGER', hint: 'Xem 30 căn hộ, đồng sở hữu, chuyển nhượng A-0201, 20 hộ/cư trú, bảng giá, thông báo, đợt đóng góp' },
  { username: 'accountant', role: 'ACCOUNTANT', hint: 'Phát hành hóa đơn M0 (DRAFT), ghi thu (kể cả qua IP LAN), xem chứng từ VOID, xuất Excel, báo cáo' },
  { username: 'cudan.an', role: 'USER (chủ mới A-0201)', hint: 'Xem hóa đơn từ kỳ M-3 trở đi (L-07), tải Excel phiếu báo phí, hộp thư thông báo' },
  { username: 'cudan.cu', role: 'USER (chủ cũ A-0201)', hint: 'Vẫn xem được hóa đơn M-5, M-4 trước chuyển nhượng; không thấy hóa đơn sau chuyển nhượng (L-07)' },
  { username: 'cudan.binh', role: 'USER (đồng sở hữu A-0202)', hint: 'Đại diện chịu phí 50/50, xem hóa đơn và lịch sử thông báo' },
  { username: 'cudan.chi', role: 'USER (đồng sở hữu A-0203)', hint: 'Đại diện chịu phí (tỷ lệ sở hữu null), xem hóa đơn cá nhân' },
  { username: 'cudan.dung', role: 'USER (chủ căn cho thuê A-0204)', hint: 'Căn có hộ thuê H-004 nhưng chủ sở hữu vẫn chịu phí (L-03)' },
  { username: 'cudan.em', role: 'USER (thuê ki-ốt K-0103)', hint: 'BUILDING_TENANT thuê trực tiếp từ chung cư, xem hóa đơn ki-ốt' },
  { username: 'cudan.cho1', role: 'PENDING_VERIFICATION', hint: 'Màn hình chờ duyệt xác minh; bị chặn API nghiệp vụ (403)' },
]

export const PARKING_FEE_TYPES = [
  { feeCode: 'PARKING_MOTORBIKE', feeName: 'Phí gửi xe máy', quantitySource: 'HOUSEHOLD_MOTORBIKE', unitPrice: '70000' },
  { feeCode: 'PARKING_CAR', feeName: 'Phí gửi ô tô', quantitySource: 'HOUSEHOLD_CAR', unitPrice: '1200000' },
]
