import crypto from 'node:crypto'
import fs from 'node:fs'
import mysql from 'mysql2/promise'
import { ApiClient } from './lib/api.mjs'
import {
  ADMIN_PERSON,
  DEMO_ACCOUNTS_SUMMARY,
  NAMED_STAFF_AND_RESIDENTS,
  PENDING_AND_REJECTED_ACCOUNTS,
  PARKING_FEE_TYPES,
  UNITS_SPEC,
  buildExtraPersons,
} from './lib/data.mjs'
import { monthDay, pastUtcIso, shiftMonth, todayVn } from './lib/dates.mjs'

const MARKER_CAMPAIGN_CODE = 'DEMO-DRAFT'

const readSecretFile = (envName) => {
  const filePath = process.env[envName]
  if (!filePath) throw new Error(`Thiếu biến môi trường ${envName}`)
  return fs.readFileSync(filePath, 'utf8').trim()
}

function printSummary(demoPassword) {
  const port = process.env.WEB_PORT || '80'
  const localUrl = port === '80' ? 'http://localhost' : `http://localhost:${port}`
  const lanHint = port === '80' ? 'http://<IP-LAN>' : `http://<IP-LAN>:${port}`

  console.log('')
  console.log('================================================================================')
  console.log(' BLUEMOON DEMO READY — DỮ LIỆU MẪU CHUẨN NGHIỆP VỤ (CHỈ DÙNG CHO DEMO)')
  console.log('================================================================================')
  console.log(` Truy cập máy này : ${localUrl}`)
  console.log(` Truy cập LAN     : ${lanHint}  (thay <IP-LAN> bằng IP máy chạy Docker)`)
  console.log(` Mật khẩu chung   : ${demoPassword}`)
  console.log('--------------------------------------------------------------------------------')
  console.log(' Tài khoản     | Vai trò                       | Gợi ý kiểm thử / demo')
  console.log('--------------------------------------------------------------------------------')
  for (const row of DEMO_ACCOUNTS_SUMMARY) {
    console.log(` ${row.username.padEnd(13)} | ${row.role.padEnd(29)} | ${row.hint}`)
  }
  console.log('--------------------------------------------------------------------------------')
  console.log(' Lưu ý: Toàn bộ tên, CCCD (099...), SĐT (0900...) và đơn giá đều là dữ liệu giả.')
  console.log('================================================================================')
  console.log('')
}

async function bootstrapAdmin(conn, api, demoPassword) {
  await api.request('POST', '/auth/register', {
    json: {
      username: 'admin',
      password: demoPassword,
      claimedFullName: ADMIN_PERSON.fullName,
      claimedUnitCode: null,
    },
  })

  await conn.beginTransaction()
  try {
    const [personRes] = await conn.execute(
      `INSERT INTO person (full_name, date_of_birth, gender, identity_number, phone_number, email, version, created_at)
       VALUES (?, ?, ?, ?, ?, ?, 0, UTC_TIMESTAMP(6))`,
      [
        ADMIN_PERSON.fullName,
        ADMIN_PERSON.dateOfBirth,
        ADMIN_PERSON.gender,
        ADMIN_PERSON.identityNumber,
        ADMIN_PERSON.phoneNumber,
        ADMIN_PERSON.email,
      ],
    )
    const adminPersonId = personRes.insertId

    const [accRows] = await conn.execute(
      `SELECT account_id FROM user_account WHERE username = ? FOR UPDATE`,
      ['admin'],
    )
    if (accRows.length !== 1) throw new Error('Không tìm thấy tài khoản admin vừa đăng ký')
    const adminAccountId = accRows[0].account_id

    await conn.execute(
      `UPDATE user_account
       SET person_id = ?, status = 'ACTIVE', credentials_version = credentials_version + 1
       WHERE account_id = ?`,
      [adminPersonId, adminAccountId],
    )

    await conn.execute(
      `INSERT INTO user_role (account_id, role_id, assigned_by_account_id, assigned_at)
       SELECT ?, role_id, ?, UTC_TIMESTAMP(6) FROM app_role WHERE role_code = 'ADMIN'`,
      [adminAccountId, adminAccountId],
    )

    await conn.execute(
      `UPDATE account_verification_request
       SET status = 'APPROVED',
           matched_person_id = ?,
           evidence_ref = ?,
           review_reason = ?,
           reviewed_at = GREATEST(UTC_TIMESTAMP(6), submitted_at),
           reviewed_by_account_id = ?
       WHERE account_id = ? AND status = 'PENDING'`,
      [adminPersonId, 'BOOTSTRAP-DEMO-ADMIN', 'Khởi tạo quản trị viên demo', adminAccountId, adminAccountId],
    )

    await conn.commit()
    console.log(`[seed] Bootstrapped admin account (#${adminAccountId}) & person (#${adminPersonId}).`)
  } catch (err) {
    await conn.rollback()
    throw err
  }
}

async function seedIdentity(conn, api, demoPassword) {
  await bootstrapAdmin(conn, api, demoPassword)
  const adminToken = await api.login('admin', demoPassword)

  // Đăng ký manager, accountant, 6 cư dân mẫu và 3 tài khoản PENDING/REJECTED
  for (const acc of NAMED_STAFF_AND_RESIDENTS) {
    await api.request('POST', '/auth/register', {
      json: {
        username: acc.username,
        password: demoPassword,
        claimedFullName: acc.fullName,
        claimedUnitCode: acc.claimedUnitCode,
      },
    })
  }
  for (const acc of PENDING_AND_REJECTED_ACCOUNTS) {
    await api.request('POST', '/auth/register', {
      json: {
        username: acc.username,
        password: demoPassword,
        claimedFullName: acc.claimedFullName,
        claimedUnitCode: acc.claimedUnitCode,
      },
    })
  }

  const personsByKey = new Map()

  // ADMIN tạo Person cho manager, duyệt xác minh và gán vai trò MANAGER để MANAGER tạo ~60 hồ sơ cư dân
  const managerSpec = NAMED_STAFF_AND_RESIDENTS.find((a) => a.key === 'manager')
  const managerPerson = await api.request('POST', '/persons', {
    token: adminToken,
    json: {
      fullName: managerSpec.fullName,
      dateOfBirth: managerSpec.dateOfBirth,
      gender: managerSpec.gender,
      identityNumber: managerSpec.identityNumber,
      phoneNumber: managerSpec.phoneNumber,
      email: managerSpec.email,
    },
  })
  personsByKey.set('manager', managerPerson)

  const pendingPage1 = await api.request('GET', '/verification-requests/pending?page=0&size=100', { token: adminToken })
  const reqByUsername = new Map(pendingPage1.items.map((r) => [r.username, r]))

  const mgrReq = reqByUsername.get('manager')
  await api.request('POST', `/verification-requests/${mgrReq.requestId}/approve`, {
    token: adminToken,
    json: {
      matchedPersonId: managerPerson.id,
      evidenceRef: 'HS-NV-BQL-001',
      reviewReason: 'Đối chiếu nhân sự Ban quản lý demo',
    },
  })
  await api.request('POST', `/admin/accounts/${mgrReq.accountId}/roles`, {
    token: adminToken,
    json: { roleCode: 'MANAGER' },
  })
  const managerToken = await api.login('manager', demoPassword)

  // MANAGER tạo các Person còn lại (tổng ~61 Person kể cả admin & manager)
  for (const spec of NAMED_STAFF_AND_RESIDENTS) {
    if (spec.key === 'manager') continue
    const p = await api.request('POST', '/persons', {
      token: managerToken,
      json: {
        fullName: spec.fullName,
        dateOfBirth: spec.dateOfBirth,
        gender: spec.gender,
        identityNumber: spec.identityNumber,
        phoneNumber: spec.phoneNumber,
        email: spec.email,
      },
    })
    personsByKey.set(spec.key, p)
  }

  const extraPersons = buildExtraPersons(52)
  for (const spec of extraPersons) {
    const p = await api.request('POST', '/persons', {
      token: managerToken,
      json: {
        fullName: spec.fullName,
        dateOfBirth: spec.dateOfBirth,
        gender: spec.gender,
        identityNumber: spec.identityNumber,
        phoneNumber: spec.phoneNumber,
        email: spec.email,
      },
    })
    personsByKey.set(spec.key, p)
  }

  // ADMIN duyệt accountant + 6 cư dân mẫu, gán role ACCOUNTANT, từ chối 1 đơn và giữ lại 2 đơn PENDING
  for (const spec of NAMED_STAFF_AND_RESIDENTS) {
    if (spec.key === 'manager') continue
    const req = reqByUsername.get(spec.username)
    const person = personsByKey.get(spec.key)
    await api.request('POST', `/verification-requests/${req.requestId}/approve`, {
      token: adminToken,
      json: {
        matchedPersonId: person.id,
        evidenceRef: `HS-XM-${spec.identityNumber}`,
        reviewReason: `Đã đối chiếu hồ sơ cư dân/nhân sự (${spec.username})`,
      },
    })
    if (spec.role !== 'USER') {
      await api.request('POST', `/admin/accounts/${req.accountId}/roles`, {
        token: adminToken,
        json: { roleCode: spec.role },
      })
    }
  }

  for (const spec of PENDING_AND_REJECTED_ACCOUNTS) {
    if (spec.action !== 'REJECT') continue
    const req = reqByUsername.get(spec.username)
    await api.request('POST', `/verification-requests/${req.requestId}/reject`, {
      token: adminToken,
      json: {
        matchedPersonId: null,
        evidenceRef: 'BB-DOI-CHIEU-DEMO',
        reviewReason: spec.reviewReason,
      },
    })
  }

  const accountantToken = await api.login('accountant', demoPassword)
  console.log(`[seed] Identity done: ${personsByKey.size + 1} persons, 9 active accounts, 2 PENDING, 1 REJECTED.`)
  return { adminToken, managerToken, accountantToken, personsByKey }
}

async function seedProperty(api, managerToken, personsByKey, dates) {
  const unitsByCode = new Map()
  for (const spec of UNITS_SPEC) {
    const created = await api.request('POST', '/units', {
      token: managerToken,
      json: {
        unitCode: spec.unitCode,
        floorNumber: spec.floorNumber,
        unitType: spec.unitType,
        billableAreaM2: spec.billableAreaM2,
      },
    })
    const unit = spec.active
      ? await api.request('POST', `/units/${created.id}/activate`, { token: managerToken })
      : created
    unitsByCode.set(spec.unitCode, unit)
  }

  const pid = (k) => personsByKey.get(k).id
  const start = dates.m12Start

  const assignSingleOwnerAndBilling = async (unitCode, ownerKey) => {
    const unit = unitsByCode.get(unitCode)
    const ownerId = pid(ownerKey)
    const own = await api.request('POST', `/units/${unit.id}/ownerships`, {
      token: managerToken,
      json: { ownerPersonId: ownerId, sharePercentage: '100.00', validFrom: start, validTo: null },
    })
    await api.request('POST', `/units/${unit.id}/billing-responsibilities`, {
      token: managerToken,
      json: {
        responsiblePersonId: ownerId,
        responsibilityType: 'OWNER',
        ownershipId: own.id,
        validFrom: start,
        validTo: null,
        evidenceRef: `HDMB-${unitCode}`,
      },
    })
  }

  // 1) A-0201: sở hữu bởi cudan.cu từ M-12-01, chuyển nhượng sang cudan.an đầu kỳ M-3 (demo L-04 & L-07)
  await assignSingleOwnerAndBilling('A-0201', 'cudan.cu')
  await api.request('POST', `/units/${unitsByCode.get('A-0201').id}/ownerships/transfer`, {
    token: managerToken,
    json: {
      transferDate: dates.m3Start,
      newOwners: [{ ownerPersonId: pid('cudan.an'), sharePercentage: '100.00' }],
      billingResponsiblePersonId: pid('cudan.an'),
      billingEvidenceRef: 'HD-CHUYEN-NHUONG-A0201',
    },
  })

  // 2) A-0202: đồng sở hữu 50/50 (cudan.binh + p11), đại diện chịu phí = cudan.binh (L-02)
  {
    const u = unitsByCode.get('A-0202')
    const own1 = await api.request('POST', `/units/${u.id}/ownerships`, {
      token: managerToken,
      json: { ownerPersonId: pid('cudan.binh'), sharePercentage: '50.00', validFrom: start, validTo: null },
    })
    await api.request('POST', `/units/${u.id}/ownerships`, {
      token: managerToken,
      json: { ownerPersonId: pid('p11'), sharePercentage: '50.00', validFrom: start, validTo: null },
    })
    await api.request('POST', `/units/${u.id}/billing-responsibilities`, {
      token: managerToken,
      json: {
        responsiblePersonId: pid('cudan.binh'),
        responsibilityType: 'OWNER',
        ownershipId: own1.id,
        validFrom: start,
        validTo: null,
        evidenceRef: 'THOA-THUAN-DSH-A0202',
      },
    })
  }

  // 3) A-0203: đồng sở hữu tỷ lệ null (cudan.chi + p13), đại diện chịu phí = cudan.chi (L-02)
  {
    const u = unitsByCode.get('A-0203')
    const own1 = await api.request('POST', `/units/${u.id}/ownerships`, {
      token: managerToken,
      json: { ownerPersonId: pid('cudan.chi'), sharePercentage: null, validFrom: start, validTo: null },
    })
    await api.request('POST', `/units/${u.id}/ownerships`, {
      token: managerToken,
      json: { ownerPersonId: pid('p13'), sharePercentage: null, validFrom: start, validTo: null },
    })
    await api.request('POST', `/units/${u.id}/billing-responsibilities`, {
      token: managerToken,
      json: {
        responsiblePersonId: pid('cudan.chi'),
        responsibilityType: 'OWNER',
        ownershipId: own1.id,
        validFrom: start,
        validTo: null,
        evidenceRef: 'THOA-THUAN-DSH-A0203',
      },
    })
  }

  // 4) A-0204: đã bán cho cudan.dung (ở bước Residency có hộ thuê H-004 -> chủ sở hữu vẫn chịu phí, L-03)
  await assignSingleOwnerAndBilling('A-0204', 'cudan.dung')

  // 5) BUILDING_TENANT (không có ownership): căn hộ A-0704 (p50) và ki-ốt K-0103 (cudan.em) (L-03)
  await api.request('POST', `/units/${unitsByCode.get('A-0704').id}/billing-responsibilities`, {
    token: managerToken,
    json: {
      responsiblePersonId: pid('p50'),
      responsibilityType: 'BUILDING_TENANT',
      ownershipId: null,
      validFrom: start,
      validTo: null,
      evidenceRef: 'HD-THUE-BQL-A0704',
    },
  })
  await api.request('POST', `/units/${unitsByCode.get('K-0103').id}/billing-responsibilities`, {
    token: managerToken,
    json: {
      responsiblePersonId: pid('cudan.em'),
      responsibilityType: 'BUILDING_TENANT',
      ownershipId: null,
      validFrom: start,
      validTo: null,
      evidenceRef: 'HD-THUE-BQL-K0103',
    },
  })

  // 6) A-0702 và A-0703: 2 căn chưa bán (ACTIVE, không có ownership/responsibility -> skipped khi lập phí)
  // 7) Các căn đã bán còn lại (21 căn)
  const standardOwnerMap = [
    ['K-0101', 'p54'],
    ['K-0102', 'p55'],
    ['A-0301', 'p16'],
    ['A-0302', 'p19'],
    ['A-0303', 'p56'],
    ['A-0304', 'p22'],
    ['A-0401', 'p57'],
    ['A-0402', 'p26'],
    ['A-0403', 'p28'],
    ['A-0404', 'p30'],
    ['A-0501', 'p32'],
    ['A-0502', 'p34'],
    ['A-0503', 'p36'],
    ['A-0504', 'p38'],
    ['A-0601', 'p40'],
    ['A-0602', 'p42'],
    ['A-0603', 'p58'],
    ['A-0604', 'p59'],
    ['A-0701', 'p60'],
    ['P-0801', 'p44'],
    ['P-0802', 'p47'],
  ]
  for (const [unitCode, ownerKey] of standardOwnerMap) {
    await assignSingleOwnerAndBilling(unitCode, ownerKey)
  }

  console.log(`[seed] Property done: ${unitsByCode.size} units (29 ACTIVE, 1 DRAFT, 2 unsold, 2 BUILDING_TENANT, 1 transfer).`)
  return { unitsByCode }
}

async function seedResidency(api, managerToken, personsByKey, unitsByCode, dates) {
  const pid = (k) => personsByKey.get(k).id
  const uid = (code) => unitsByCode.get(code).id
  const householdsByCode = new Map()

  const createHh = async (code, headKey, validFrom, members = [], unitCode = null, moveInDate = null) => {
    const hh = await api.request('POST', '/households', {
      token: managerToken,
      json: { householdCode: code, headPersonId: pid(headKey), validFrom },
    })
    const createdMembers = []
    for (const [mKey, rel, mFrom] of members) {
      const m = await api.request('POST', `/households/${hh.householdId}/memberships`, {
        token: managerToken,
        json: { personId: pid(mKey), validFrom: mFrom ?? validFrom, relationshipToHead: rel },
      })
      createdMembers.push({ key: mKey, membership: m })
    }
    let occupancy = null
    if (unitCode) {
      occupancy = await api.request('POST', `/households/${hh.householdId}/occupancies`, {
        token: managerToken,
        json: { unitId: uid(unitCode), validFrom: moveInDate ?? validFrom },
      })
    }
    householdsByCode.set(code, hh)
    return { household: hh, members: createdMembers, occupancy }
  }

  // H-001: Chủ mới A-0201 (cudan.an) dọn vào sau chuyển nhượng M-3
  await createHh('H-001', 'cudan.an', dates.m3Day05, [['p10', 'Vợ/Chồng']], 'A-0201', dates.m3Day05)
  // H-002: Đồng sở hữu 50/50 A-0202
  await createHh('H-002', 'cudan.binh', dates.m10Start, [['p11', 'Vợ/Chồng'], ['p12', 'Con']], 'A-0202')
  // H-003: Đồng sở hữu null A-0203
  await createHh('H-003', 'cudan.chi', dates.m10Start, [['p13', 'Người thân']], 'A-0203')
  // H-004: Hộ thuê sống ở căn đã bán A-0204 của cudan.dung (L-03: chủ vẫn chịu phí)
  await createHh('H-004', 'p14', dates.m10Start, [['p15', 'Vợ/Chồng']], 'A-0204')

  // H-005: Đổi chủ hộ tại M-4-15 (p16 -> p17)
  {
    const { household, members } = await createHh(
      'H-005',
      'p16',
      dates.m10Start,
      [['p17', 'Con'], ['p18', 'Vợ/Chồng']],
      'A-0301',
    )
    const p17Mem = members.find((m) => m.key === 'p17').membership
    await api.request('POST', `/households/${household.householdId}/head-transfers`, {
      token: managerToken,
      json: { newHeadMembershipId: p17Mem.membershipId, transferDate: dates.m4Day15 },
    })
  }

  // H-006: Thành viên rời hộ tại M-3-10 (p20 rời hộ)
  {
    const { household, members } = await createHh(
      'H-006',
      'p19',
      dates.m10Start,
      [['p20', 'Con'], ['p21', 'Vợ/Chồng']],
      'A-0302',
    )
    const p20Mem = members.find((m) => m.key === 'p20').membership
    await api.request('POST', `/households/${household.householdId}/memberships/${p20Mem.membershipId}/leave`, {
      token: managerToken,
      json: { validTo: dates.m3Day10 },
    })
  }

  // H-007: Hộ chuyển căn A-0303 -> A-0304 tại M-2-01
  {
    const { household } = await createHh('H-007', 'p22', dates.m10Start, [['p23', 'Vợ/Chồng']], 'A-0303')
    await api.request('POST', `/households/${household.householdId}/occupancies/transfer`, {
      token: managerToken,
      json: { unitId: uid('A-0304'), transferDate: dates.m2Start },
    })
  }

  // H-008: Hộ rời căn A-0401 ở M-2-10 rồi đóng hộ ở M-2-15
  {
    const { household, occupancy } = await createHh('H-008', 'p24', dates.m10Start, [['p25', 'Vợ/Chồng']], 'A-0401')
    await api.request('POST', `/households/${household.householdId}/occupancies/${occupancy.occupancyId}/leave`, {
      token: managerToken,
      json: { validTo: dates.m2Day10 },
    })
    await api.request('POST', `/households/${household.householdId}/close`, {
      token: managerToken,
      json: { closedOn: dates.m2Day15 },
    })
  }

  // H-009..H-020: 12 hộ ACTIVE khác (gồm căn hộ, penthouse và căn BUILDING_TENANT A-0704)
  await createHh('H-009', 'p26', dates.m10Start, [['p27', 'Vợ/Chồng']], 'A-0402')
  await createHh('H-010', 'p28', dates.m10Start, [['p29', 'Vợ/Chồng']], 'A-0403')
  await createHh('H-011', 'p30', dates.m10Start, [['p31', 'Vợ/Chồng']], 'A-0404')
  await createHh('H-012', 'p32', dates.m10Start, [['p33', 'Vợ/Chồng']], 'A-0501')
  await createHh('H-013', 'p34', dates.m10Start, [['p35', 'Con']], 'A-0502')
  await createHh('H-014', 'p36', dates.m10Start, [['p37', 'Vợ/Chồng']], 'A-0503')
  await createHh('H-015', 'p38', dates.m10Start, [['p39', 'Con']], 'A-0504')
  await createHh('H-016', 'p40', dates.m10Start, [['p41', 'Vợ/Chồng']], 'A-0601')
  await createHh('H-017', 'p42', dates.m10Start, [['p43', 'Con']], 'A-0602')
  await createHh('H-018', 'p44', dates.m10Start, [['p45', 'Vợ/Chồng'], ['p46', 'Con']], 'P-0801')
  await createHh('H-019', 'p47', dates.m10Start, [['p48', 'Vợ/Chồng'], ['p49', 'Con']], 'P-0802')
  await createHh('H-020', 'p50', dates.m10Start, [['p51', 'Vợ/Chồng'], ['p52', 'Con']], 'A-0704')

  console.log(`[seed] Residency done: ${householdsByCode.size} households (19 ACTIVE, 1 CLOSED, head transfer, leave, unit transfer).`)
  return { householdsByCode }
}

async function seedParkingCards(api, managerToken, householdsByCode, dates, demoPassword) {
  for (const [householdCode, vehicleType, licensePlate, cardNumber, validFrom] of [
    ['H-001', 'MOTORBIKE', 'DEMO-XM-001', 'DEMO-PC-001', dates.m3Day05],
    ['H-002', 'MOTORBIKE', 'DEMO-XM-002', 'DEMO-PC-002', dates.m10Start],
    ['H-002', 'MOTORBIKE', 'DEMO-XM-003', 'DEMO-PC-003', dates.m10Start],
    ['H-004', 'CAR', 'DEMO-OT-001', 'DEMO-PC-004', dates.m10Start],
    ['H-018', 'CAR', 'DEMO-OT-002', 'DEMO-PC-005', dates.m10Start],
  ]) {
    const householdId = householdsByCode.get(householdCode).householdId
    const card = await api.request('POST', `/households/${householdId}/parking-cards`, {
      token: managerToken, json: { vehicleType, licensePlate, cardNumber, validFrom },
    })
    if (householdCode === 'H-018') {
      await api.request('POST', `/parking-cards/${card.cardId}/revoke`, {
        token: managerToken, json: { validTo: monthDay(dates.m2Ym, 15), reason: 'Đổi xe' },
      })
    }
  }

  const userToken = await api.login('cudan.an', demoPassword)
  await api.request('POST', '/parking-cards/requests', {
    token: userToken, json: { vehicleType: 'MOTORBIKE', licensePlate: 'DEMO-XM-004' },
  })
  const rejected = await api.request('POST', '/parking-cards/requests', {
    token: userToken, json: { vehicleType: 'CAR', licensePlate: 'DEMO-OT-003' },
  })
  await api.request('POST', `/parking-cards/${rejected.cardId}/reject`, {
    token: managerToken, json: { reason: 'Cần bổ sung giấy tờ xe' },
  })
}

async function seedBilling(api, managerToken, accountantToken, unitsByCode, dates) {
  // 1) Tạo loại phí định kỳ và phí phát sinh
  const ftMgmt = await api.request('POST', '/fee-types', {
    token: managerToken,
    json: {
      feeCode: 'PHI_QUAN_LY',
      feeName: 'Phí quản lý vận hành',
      calculationMethod: 'AREA_RATE',
      unitOfMeasure: 'm2',
      mandatory: true,
      active: true,
    },
  })
  // Tăng đơn giá từ M-2-01 để demo lịch sử biểu phí theo khoảng [validFrom, validTo)
  for (const [unitType, oldPrice, newPrice] of [
    ['APARTMENT', '10000', '12000'],
    ['PENTHOUSE', '14000', '16000'],
    ['KIOSK', '18000', '20000'],
  ]) {
    await api.request('POST', `/fee-types/${ftMgmt.id}/rates`, {
      token: managerToken,
      json: { unitType, unitPrice: oldPrice, validFrom: dates.m12Start, validTo: dates.m2Start },
    })
    await api.request('POST', `/fee-types/${ftMgmt.id}/rates`, {
      token: managerToken,
      json: { unitType, unitPrice: newPrice, validFrom: dates.m2Start, validTo: null },
    })
  }

  const ftSanitation = await api.request('POST', '/fee-types', {
    token: managerToken,
    json: {
      feeCode: 'PHI_VE_SINH',
      feeName: 'Phí vệ sinh môi trường',
      calculationMethod: 'FIXED',
      unitOfMeasure: 'căn/tháng',
      mandatory: true,
      active: true,
    },
  })
  for (const [unitType, price] of [
    ['APARTMENT', '60000'],
    ['PENTHOUSE', '100000'],
    ['KIOSK', '120000'],
  ]) {
    await api.request('POST', `/fee-types/${ftSanitation.id}/rates`, {
      token: managerToken,
      json: { unitType, unitPrice: price, validFrom: dates.m12Start, validTo: null },
    })
  }

  const parkingFeeIds = new Map()
  for (const { unitPrice, ...policy } of PARKING_FEE_TYPES) {
    const type = await api.request('POST', '/fee-types', {
      token: managerToken,
      json: { ...policy, calculationMethod: 'QUANTITY_RATE', unitOfMeasure: 'xe', mandatory: true, active: true },
    })
    parkingFeeIds.set(policy.feeCode, type.id)
    for (const unitType of ['APARTMENT', 'PENTHOUSE']) {
      await api.request('POST', `/fee-types/${type.id}/rates`, {
        token: managerToken, json: { unitType, unitPrice, validFrom: dates.m12Start },
      })
    }
  }

  const ftRepair = await api.request('POST', '/fee-types', {
    token: managerToken,
    json: {
      feeCode: 'PHI_SUA_CHUA',
      feeName: 'Phí sửa chữa kỹ thuật phát sinh',
      calculationMethod: 'EXTERNAL_AMOUNT',
      unitOfMeasure: 'lần',
      mandatory: false,
      active: true,
    },
  })

  // 2) Lập & phát hành hóa đơn M-5..M-1, gồm các dòng gửi xe tự động
  const issuedByMonth = new Map()

  for (const ym of dates.pastMonths) {
    const dueDate = monthDay(ym, 25)
    const gen = await api.request('POST', '/invoices/generate-monthly', {
      token: accountantToken,
      json: { billingMonth: ym, dueDate, issueImmediately: false },
    })

    const issuedList = []
    for (const summary of gen.createdInvoices) {
      const issued = await api.request('POST', `/invoices/${summary.id}/issue`, { token: accountantToken })
      issuedList.push(issued)
    }
    issuedByMonth.set(ym, issuedList)
  }

  // 3) Hủy và lập bản thay thế 1 hóa đơn M-1 (A-0301) theo L-08
  const m1Invoices = issuedByMonth.get(dates.m1Ym)
  const targetReplaceIdx = m1Invoices.findIndex((inv) => inv.unitCodeSnapshot === 'A-0301')
  if (targetReplaceIdx >= 0) {
    const original = m1Invoices[targetReplaceIdx]
    const replaced = await api.request('POST', `/invoices/${original.id}/replace`, {
      token: accountantToken,
      json: {
        cancellationReason: 'Điều chỉnh ngày đến hạn',
        dueDate: monthDay(dates.m1Ym, 28),
        lines: [
          { feeTypeId: ftMgmt.id, quantity: null, externalAmount: null, description: null },
          { feeTypeId: ftSanitation.id, quantity: null, externalAmount: null, description: null },
        ],
        issueImmediately: true,
      },
    })
    m1Invoices[targetReplaceIdx] = replaced
  }

  // 4) Kỳ hiện tại M0: lập tay 1 hóa đơn DRAFT có EXTERNAL_AMOUNT (A-0202) rồi generate-monthly phần còn lại dạng DRAFT
  const m0DueDate = monthDay(dates.m0Ym, 25)
  await api.request('POST', '/invoices', {
    token: accountantToken,
    json: {
      unitId: unitsByCode.get('A-0202').id,
      billingMonth: dates.m0Ym,
      dueDate: m0DueDate,
      lines: [
        { feeTypeId: ftMgmt.id, quantity: null, externalAmount: null, description: null },
        { feeTypeId: ftSanitation.id, quantity: null, externalAmount: null, description: null },
        { feeTypeId: parkingFeeIds.get('PARKING_MOTORBIKE'), quantity: '2', externalAmount: null, description: 'Phí gửi 2 xe máy tháng hiện tại' },
        {
          feeTypeId: ftRepair.id,
          quantity: null,
          externalAmount: '450000',
          description: 'Thay van khóa nước đầu vào căn hộ A-0202',
        },
      ],
    },
  })
  const m0Gen = await api.request('POST', '/invoices/generate-monthly', {
    token: accountantToken,
    json: { billingMonth: dates.m0Ym, dueDate: m0DueDate, issueImmediately: false },
  })

  console.log(
    `[seed] Billing done: 5 fee types, M-5..M-1 issued (1 replaced), M0 DRAFT (${m0Gen.createdCount + 1} draft, ${m0Gen.skippedCount} skipped).`,
  )
  return { issuedByMonth }
}

async function seedContributionAndCollection(api, managerToken, accountantToken, householdsByCode, issuedByMonth, dates) {
  // 1) Tạo & mở 2 đợt đóng góp (đợt 1 sẽ đóng sau khi ghi thu; đợt 2 giữ OPEN; DEMO-DRAFT tạo cuối seed)
  const campClosed = await api.request('POST', '/contribution-campaigns', {
    token: managerToken,
    json: {
      campaignCode: 'QUY-VI-NGUOI-NGHEO',
      campaignName: 'Quỹ Vì người nghèo & an sinh phường',
      description: 'Đợt vận động đóng góp tự nguyện hỗ trợ hộ khó khăn (dữ liệu mẫu).',
      startsOn: dates.m4Start,
      endsOn: dates.mPlus1Start,
    },
  })
  await api.request('POST', `/contribution-campaigns/${campClosed.campaignId}/open`, { token: managerToken })

  const campOpen = await api.request('POST', '/contribution-campaigns', {
    token: managerToken,
    json: {
      campaignCode: 'QUY-CONG-DONG',
      campaignName: 'Quỹ trang trí cảnh quan & sinh hoạt cộng đồng',
      description: 'Đợt đóng góp tự nguyện đang mở tiếp nhận từ các hộ cư dân (dữ liệu mẫu).',
      startsOn: dates.m1Start,
      endsOn: dates.mPlus2Start,
    },
  })
  await api.request('POST', `/contribution-campaigns/${campOpen.campaignId}/open`, { token: managerToken })

  let paymentSeq = 0
  const postPayment = async ({ payerPersonId, payerName, paymentMethod, bankReference, receivedAt, receipts }) => {
    paymentSeq += 1
    const total = receipts.reduce((sum, r) => sum + BigInt(r.amount), 0n)
    return api.request('POST', '/payments', {
      token: accountantToken,
      headers: { 'Idempotency-Key': crypto.randomUUID() },
      json: {
        payerPersonId,
        payerName,
        totalAmount: total.toString(),
        paymentMethod,
        bankReference,
        receivedAt,
        receipts,
      },
    })
  }

  const payInvoiceFull = async (inv, ym, idx) => {
    const useTransfer = idx % 2 === 0
    const useWalkIn = idx % 7 === 0
    const payDate = monthDay(ym, 10 + (idx % 12))
    return postPayment({
      payerPersonId: useWalkIn ? null : inv.billedPersonId,
      payerName: useWalkIn ? `Người nộp hộ ${inv.unitCodeSnapshot}` : null,
      paymentMethod: useTransfer ? 'BANK_TRANSFER' : 'CASH',
      bankReference: useTransfer ? `FT-${ym.replace('-', '')}-${String(paymentSeq + 1).padStart(4, '0')}` : null,
      receivedAt: pastUtcIso(payDate, 9 + (idx % 7), 15),
      receipts: inv.lines.map((line) => ({
        purposeType: 'FEE',
        invoiceLineId: line.id,
        campaignId: null,
        householdId: null,
        amount: String(line.remainingAmount),
      })),
    })
  }

  // 2) Thu hóa đơn M-5, M-4, M-3 (gần đủ, để lại A-0604 và A-0701 nợ ở M-3)
  const m3UnpaidUnits = new Set(['A-0604', 'A-0701'])
  for (const ym of [dates.m5Ym, dates.m4Ym, dates.m3Ym]) {
    const list = issuedByMonth.get(ym)
    for (let i = 0; i < list.length; i += 1) {
      const inv = list[i]
      if (ym === dates.m3Ym && m3UnpaidUnits.has(inv.unitCodeSnapshot)) continue
      await payInvoiceFull(inv, ym, i)
    }
  }

  // 3) Thu hóa đơn M-2 (~80%)
  const m2List = issuedByMonth.get(dates.m2Ym)
  const m2PayCount = Math.floor(m2List.length * 0.8)
  for (let i = 0; i < m2PayCount; i += 1) {
    await payInvoiceFull(m2List[i], dates.m2Ym, i)
  }

  // 4) Thu hóa đơn M-1 (~50%: gồm 1 payment trộn FEE + CONTRIBUTION cho A-0201, 3 căn thu 1 phần, 1 căn VOID)
  const m1List = issuedByMonth.get(dates.m1Ym)
  const m1Half = Math.floor(m1List.length * 0.5)
  let voidTargetInv = null
  let mixedDone = false
  let partialCount = 0

  for (let i = 0; i < m1List.length; i += 1) {
    const inv = m1List[i]
    if (inv.unitCodeSnapshot === 'A-0402') {
      voidTargetInv = inv
      continue
    }
    if (!mixedDone && inv.unitCodeSnapshot === 'A-0201') {
      mixedDone = true
      await postPayment({
        payerPersonId: inv.billedPersonId,
        payerName: null,
        paymentMethod: 'BANK_TRANSFER',
        bankReference: `FT-MIX-${dates.m1Ym.replace('-', '')}-0001`,
        receivedAt: pastUtcIso(monthDay(dates.m1Ym, 16), 10, 20),
        receipts: [
          ...inv.lines.map((line) => ({
            purposeType: 'FEE',
            invoiceLineId: line.id,
            campaignId: null,
            householdId: null,
            amount: String(line.remainingAmount),
          })),
          {
            purposeType: 'CONTRIBUTION',
            invoiceLineId: null,
            campaignId: campOpen.campaignId,
            householdId: householdsByCode.get('H-001').householdId,
            amount: '500000',
          },
        ],
      })
      continue
    }
    if (i >= m1Half) continue

    if (partialCount < 3 && inv.lines.length >= 2) {
      partialCount += 1
      const firstLine = inv.lines[0]
      const partialAmount = Math.max(100000, Math.floor(firstLine.remainingAmount / 2))
      await postPayment({
        payerPersonId: inv.billedPersonId,
        payerName: null,
        paymentMethod: 'CASH',
        bankReference: null,
        receivedAt: pastUtcIso(monthDay(dates.m1Ym, 18), 14, 10),
        receipts: [
          {
            purposeType: 'FEE',
            invoiceLineId: firstLine.id,
            campaignId: null,
            householdId: null,
            amount: String(partialAmount),
          },
        ],
      })
    } else {
      await payInvoiceFull(inv, dates.m1Ym, i)
    }
  }

  // 5) Một payment bị VOID (A-0402 ở M-1)
  if (voidTargetInv) {
    const wrongPayment = await payInvoiceFull(voidTargetInv, dates.m1Ym, 99)
    await api.request('POST', `/payments/${wrongPayment.id}/void`, {
      token: accountantToken,
      json: { reason: 'Nhập nhầm phương thức/số tiền thu thực tế, hủy chứng từ để ghi nhận lại' },
    })
  }

  // 6) Đóng góp cho đợt 1 (kể cả H-008 trước ngày đóng hộ M-2-15), sau đó đóng đợt 1 -> CLOSED
  const closedDonors = [
    ['H-002', '300000', dates.m3Day10],
    ['H-003', '200000', dates.m3Day10],
    ['H-005', '500000', dates.m3Day15],
    ['H-006', '250000', dates.m3Day15],
    ['H-008', '300000', dates.m3Day15],
    ['H-009', '400000', dates.m3Day20],
    ['H-018', '1000000', dates.m3Day20],
  ]
  for (let i = 0; i < closedDonors.length; i += 1) {
    const [hhCode, amount, dateIso] = closedDonors[i]
    const hh = householdsByCode.get(hhCode)
    const useTransfer = i % 2 === 0
    await postPayment({
      payerPersonId: hh.headPersonId,
      payerName: hh.headPersonId ? null : `Đại diện hộ ${hhCode}`,
      paymentMethod: useTransfer ? 'BANK_TRANSFER' : 'CASH',
      bankReference: useTransfer ? `FT-DG1-${String(i + 1).padStart(3, '0')}` : null,
      receivedAt: pastUtcIso(dateIso, 15, 0),
      receipts: [
        {
          purposeType: 'CONTRIBUTION',
          invoiceLineId: null,
          campaignId: campClosed.campaignId,
          householdId: hh.householdId,
          amount,
        },
      ],
    })
  }
  await api.request('POST', `/contribution-campaigns/${campClosed.campaignId}/close`, { token: managerToken })

  // 7) Đóng góp bổ sung cho đợt 2 đang OPEN (ngoài khoản trộn cùng hóa đơn của H-001)
  const openDonors = [
    ['H-002', '500000'],
    ['H-003', '300000'],
    ['H-010', '200000'],
    ['H-018', '1500000'],
    ['H-019', '1000000'],
  ]
  for (let i = 0; i < openDonors.length; i += 1) {
    const [hhCode, amount] = openDonors[i]
    const hh = householdsByCode.get(hhCode)
    await postPayment({
      payerPersonId: hh.headPersonId,
      payerName: null,
      paymentMethod: 'BANK_TRANSFER',
      bankReference: `FT-DG2-${String(i + 1).padStart(3, '0')}`,
      receivedAt: pastUtcIso(monthDay(dates.m1Ym, 20 + (i % 5)), 11, 0),
      receipts: [
        {
          purposeType: 'CONTRIBUTION',
          invoiceLineId: null,
          campaignId: campOpen.campaignId,
          householdId: hh.householdId,
          amount,
        },
      ],
    })
  }

  console.log(`[seed] Collection & Contribution done: ${paymentSeq} payments recorded (incl. mixed & 1 VOID), 1 CLOSED + 1 OPEN campaign.`)
}

async function seedNotificationsAndMarker(api, managerToken, dates) {
  await api.request('POST', '/notifications', {
    token: managerToken,
    json: {
      title: 'Chào mừng vận hành Cổng cư dân BlueMoon',
      content: 'Hệ thống quản lý chung cư BlueMoon Demo đã sẵn sàng tra cứu hóa đơn, lịch sử cư trú và thông báo trực tuyến.',
      category: 'GENERAL',
      priority: 'IMPORTANT',
      targetType: 'ALL_ACTIVE_ACCOUNTS',
      unitAudience: null,
      targetValues: [],
      referenceType: null,
      referenceId: null,
      publishImmediately: true,
    },
  })

  await api.request('POST', '/notifications', {
    token: managerToken,
    json: {
      title: 'Lịch bảo trì định kỳ hệ thống điện nước tầng 2 và tầng 3',
      content: 'Ban quản lý kiểm tra tủ điện và van tổng tầng 2–3 từ 09:00 đến 11:00 thứ Bảy tuần này. Mong quý cư dân thông cảm.',
      category: 'MAINTENANCE',
      priority: 'URGENT',
      targetType: 'BY_FLOOR',
      unitAudience: 'ALL_RELATED',
      targetValues: ['2', '3'],
      referenceType: null,
      referenceId: null,
      publishImmediately: true,
    },
  })

  await api.request('POST', '/notifications', {
    token: managerToken,
    json: {
      title: 'Dự thảo thông báo họp Hội nghị nhà chung cư thường niên',
      content: 'Bản nháp nội dung chương trình họp thường niên (chưa phát hành, dùng để kiểm thử sửa/phát hành/xóa nháp).',
      category: 'GENERAL',
      priority: 'NORMAL',
      targetType: 'BY_ROLE',
      unitAudience: null,
      targetValues: ['USER'],
      referenceType: null,
      referenceId: null,
      publishImmediately: false,
    },
  })

  // Mốc hoàn tất cuối cùng: đợt đóng góp DRAFT mã DEMO-DRAFT
  await api.request('POST', '/contribution-campaigns', {
    token: managerToken,
    json: {
      campaignCode: MARKER_CAMPAIGN_CODE,
      campaignName: 'Quỹ nâng cấp khu vui chơi trẻ em (Bản nháp)',
      description: 'Đợt đóng góp nháp dùng để demo quy trình chỉnh sửa và mở đợt, đồng thời làm mốc hoàn tất seed.',
      startsOn: dates.mPlus1Start,
      endsOn: dates.mPlus3Start,
    },
  })

  console.log('[seed] Notifications (2 PUBLISHED, 1 DRAFT) & final marker DEMO-DRAFT created.')
}

function buildRelativeDates() {
  const today = todayVn()
  const m0Ym = today.ym
  const m1Ym = shiftMonth(m0Ym, -1)
  const m2Ym = shiftMonth(m0Ym, -2)
  const m3Ym = shiftMonth(m0Ym, -3)
  const m4Ym = shiftMonth(m0Ym, -4)
  const m5Ym = shiftMonth(m0Ym, -5)
  const m10Ym = shiftMonth(m0Ym, -10)
  const m12Ym = shiftMonth(m0Ym, -12)
  const mPlus1Ym = shiftMonth(m0Ym, 1)
  const mPlus2Ym = shiftMonth(m0Ym, 2)
  const mPlus3Ym = shiftMonth(m0Ym, 3)

  return {
    today,
    m0Ym,
    m1Ym,
    m2Ym,
    m3Ym,
    m4Ym,
    m5Ym,
    pastMonths: [m5Ym, m4Ym, m3Ym, m2Ym, m1Ym],
    m12Start: monthDay(m12Ym, 1),
    m10Start: monthDay(m10Ym, 1),
    m4Start: monthDay(m4Ym, 1),
    m4Day15: monthDay(m4Ym, 15),
    m3Start: monthDay(m3Ym, 1),
    m3Day05: monthDay(m3Ym, 5),
    m3Day10: monthDay(m3Ym, 10),
    m3Day15: monthDay(m3Ym, 15),
    m3Day20: monthDay(m3Ym, 20),
    m2Start: monthDay(m2Ym, 1),
    m2Day10: monthDay(m2Ym, 10),
    m2Day15: monthDay(m2Ym, 15),
    m1Start: monthDay(m1Ym, 1),
    mPlus1Start: monthDay(mPlus1Ym, 1),
    mPlus2Start: monthDay(mPlus2Ym, 1),
    mPlus3Start: monthDay(mPlus3Ym, 1),
  }
}

async function main() {
  if (String(process.env.SEED_ENABLED ?? 'true').toLowerCase() === 'false') {
    console.log('[seed] SEED_ENABLED=false — bỏ qua bước seed dữ liệu mẫu.')
    return
  }

  const dbPassword = readSecretFile('DB_PASSWORD_FILE')
  const demoPassword = readSecretFile('DEMO_PASSWORD_FILE')
  const api = new ApiClient(process.env.API_BASE_URL || 'http://backend:8080/api/v1')

  await api.waitForReady()

  const conn = await mysql.createConnection({
    host: process.env.DB_HOST || 'db',
    port: Number(process.env.DB_PORT || 3306),
    database: process.env.DB_NAME || 'bluemoon',
    user: process.env.DB_USER || 'bluemoon',
    password: dbPassword,
  })

  try {
    const [[{ cnt: accountCount }]] = await conn.execute('SELECT COUNT(*) AS cnt FROM user_account')
    const [adminRows] = await conn.execute('SELECT account_id FROM user_account WHERE username = ?', ['admin'])
    const [markerRows] = await conn.execute(
      'SELECT campaign_id FROM contribution_campaign WHERE campaign_code = ?',
      [MARKER_CAMPAIGN_CODE],
    )

    const hasAdmin = adminRows.length > 0
    const hasMarker = markerRows.length > 0

    if (hasAdmin && hasMarker) {
      console.log('[seed] Dữ liệu demo đã tồn tại và hoàn chỉnh (tìm thấy admin & DEMO-DRAFT). Bỏ qua seed.')
      printSummary(demoPassword)
      return
    }
    if (hasAdmin && !hasMarker) {
      console.error('[seed] LỖI: Phát hiện tài khoản admin nhưng thiếu mốc cuối DEMO-DRAFT (seed trước đó bị dở dang).')
      console.error('[seed] Hãy chạy `docker compose down -v` rồi `docker compose up -d` để tạo lại sạch.')
      process.exit(1)
    }
    if (!hasAdmin && accountCount > 0) {
      console.error('[seed] LỖI: Database đã có tài khoản khác không phải dữ liệu demo. Từ chối chạy seed để bảo vệ dữ liệu.')
      process.exit(1)
    }

    const dates = buildRelativeDates()
    console.log(`[seed] Bắt đầu seed dữ liệu demo (hôm nay VN: ${dates.today.iso}, kỳ M-5..M0: ${dates.m5Ym}..${dates.m0Ym})...`)

    const { managerToken, accountantToken, personsByKey } = await seedIdentity(conn, api, demoPassword)
    const { unitsByCode } = await seedProperty(api, managerToken, personsByKey, dates)
    const { householdsByCode } = await seedResidency(api, managerToken, personsByKey, unitsByCode, dates)
    await seedParkingCards(api, managerToken, householdsByCode, dates, demoPassword)
    const { issuedByMonth } = await seedBilling(api, managerToken, accountantToken, unitsByCode, dates)
    await seedContributionAndCollection(api, managerToken, accountantToken, householdsByCode, issuedByMonth, dates)
    await seedNotificationsAndMarker(api, managerToken, dates)

    printSummary(demoPassword)
  } finally {
    await conn.end()
  }
}

main().catch((err) => {
  console.error(`[seed] FAILED: ${err.message}`)
  process.exit(1)
})
