// CHỈ DÙNG CHO DEV. Mock module notification (BM-022a/b) theo docs/api/notification.md trên nhánh `notification`.
//
// Khác backend thật: mock không đọc được danh sách tài khoản, căn, hộ để tìm người nhận. Mock chỉ biết các
// tài khoản đã từng gọi mock (knownAccounts) và giao thông báo khi tài khoản đó mở hộp thư:
// - ALL_ACTIVE_ACCOUNTS, BY_ROLE, SPECIFIC_ACCOUNTS: đúng theo vai trò/mã tài khoản.
// - BY_FLOOR, BY_UNIT, BY_HOUSEHOLD: giao cho mọi tài khoản cư dân (USER) đã liên kết hồ sơ.
import {
  boolParam,
  business,
  conflict,
  created,
  enumParam,
  knownAccounts,
  noContent,
  notFound,
  ok,
  pageParams,
  paginate,
  requireRole,
  Validator,
  type KnownAccount,
  type Route,
} from './http.ts'
import { nowIso, type NotificationMessage, type Store } from './store.ts'

const CATEGORIES = ['GENERAL', 'MAINTENANCE', 'VERIFICATION', 'BILLING', 'PAYMENT', 'CONTRIBUTION'] as const
const PRIORITIES = ['NORMAL', 'IMPORTANT', 'URGENT'] as const
const TARGET_TYPES = ['ALL_ACTIVE_ACCOUNTS', 'BY_ROLE', 'BY_FLOOR', 'BY_UNIT', 'BY_HOUSEHOLD', 'SPECIFIC_ACCOUNTS'] as const
const AUDIENCES = ['RESIDENTS_ONLY', 'OWNERS_AND_BILLING', 'ALL_RELATED'] as const
const ROLES = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const STAFF = ['ADMIN', 'MANAGER', 'ACCOUNTANT']

function matches(message: NotificationMessage, account: KnownAccount): boolean {
  switch (message.targetType) {
    case 'ALL_ACTIVE_ACCOUNTS':
      return true
    case 'BY_ROLE':
      return account.roles.some((role) => message.targetValues.includes(role))
    case 'SPECIFIC_ACCOUNTS':
      return message.targetValues.includes(String(account.accountId))
    default:
      return account.roles.includes('USER') && account.personId !== null
  }
}

export function notificationRoutes(store: Store): Route[] {
  const state = store.state
  const find = (id: number) => {
    const message = state.messages.find((item) => item.messageId === id)
    if (!message) throw notFound('Notification')
    return message
  }

  /** Giao các thông báo đã phát hành mà tài khoản này thuộc đối tượng nhận nhưng chưa có bản ghi người nhận. */
  function deliver(account: KnownAccount) {
    let changed = false
    for (const message of state.messages) {
      if (message.status !== 'PUBLISHED' || !matches(message, account)) continue
      if (state.recipients.some((item) => item.messageId === message.messageId && item.accountId === account.accountId)) continue
      state.recipients.push({
        recipientId: store.nextId('recipient'),
        messageId: message.messageId,
        accountId: account.accountId,
        deliveredAt: message.publishedAt ?? nowIso(),
        readAt: null,
      })
      changed = true
    }
    if (changed) store.save()
  }

  const toManage = (message: NotificationMessage) => {
    const recipients = state.recipients.filter((item) => item.messageId === message.messageId)
    return { ...message, recipientCount: recipients.length, readCount: recipients.filter((item) => item.readAt !== null).length }
  }

  function readInput(body: unknown, withVersion: boolean) {
    const v = new Validator(body)
    const version = withVersion ? v.integer('version', { required: true, min: 0 }) : null
    const title = v.string('title', { required: true, max: 200 })
    const content = v.string('content', { required: true, max: 10000 })
    const category = v.enumValue('category', CATEGORIES, true)
    const priority = v.enumValue('priority', PRIORITIES, true)
    const targetType = v.enumValue('targetType', TARGET_TYPES, true)
    const unitAudience = v.enumValue('unitAudience', AUDIENCES)
    const rawValues = v.body.targetValues
    const targetValues = Array.isArray(rawValues) ? rawValues.map((value) => String(value).trim()) : []
    if (targetValues.length > 500) v.fail('targetValues', 'size must be at most 500')
    const referenceType = v.string('referenceType', { max: 40 })
    const referenceId = v.integer('referenceId', { min: 1 })
    const publishImmediately = v.bool('publishImmediately') ?? false
    v.done()

    const invalid = (detail: string) => business('INVALID_TARGET_SPEC', detail)
    const positiveIds = () => targetValues.length > 0 && targetValues.every((value) => /^[1-9]\d*$/.test(value))
    switch (targetType) {
      case 'ALL_ACTIVE_ACCOUNTS':
        if (targetValues.length > 0 || unitAudience) throw invalid('ALL_ACTIVE_ACCOUNTS takes no targetValues or unitAudience')
        break
      case 'BY_ROLE':
        if (targetValues.length === 0 || !targetValues.every((value) => ROLES.includes(value)) || unitAudience) throw invalid('BY_ROLE requires role codes')
        break
      case 'BY_FLOOR':
        if (targetValues.length === 0 || !targetValues.every((value) => /^-?\d+$/.test(value) && Number(value) >= -5 && Number(value) <= 200)) {
          throw invalid('BY_FLOOR requires floors in [-5..200]')
        }
        break
      case 'BY_UNIT':
        if (!positiveIds()) throw invalid('BY_UNIT requires positive unit ids')
        break
      case 'BY_HOUSEHOLD':
      case 'SPECIFIC_ACCOUNTS':
        if (!positiveIds() || unitAudience) throw invalid(`${targetType} requires positive ids`)
        break
    }
    const audience = targetType === 'BY_FLOOR' || targetType === 'BY_UNIT' ? (unitAudience ?? 'ALL_RELATED') : null
    return {
      version,
      title: title ?? '',
      content: content ?? '',
      category: category ?? 'GENERAL',
      priority: priority ?? 'NORMAL',
      targetType: targetType ?? 'ALL_ACTIVE_ACCOUNTS',
      unitAudience: audience,
      targetValues: [...new Set(targetValues)],
      referenceType: referenceType || null,
      referenceId,
      publishImmediately,
    }
  }

  function publish(message: NotificationMessage, accountId: number) {
    message.status = 'PUBLISHED'
    message.publishedByAccountId = accountId
    message.publishedAt = nowIso()
    message.version += 1
    for (const account of knownAccounts.values()) deliver(account)
  }

  const myRecipient = (recipientId: number, accountId: number) => {
    const recipient = state.recipients.find((item) => item.recipientId === recipientId && item.accountId === accountId)
    if (!recipient) throw notFound('Notification')
    return recipient
  }

  const toMine = (recipientId: number) => {
    const recipient = state.recipients.find((item) => item.recipientId === recipientId)
    const message = recipient && state.messages.find((item) => item.messageId === recipient.messageId)
    if (!recipient || !message) throw notFound('Notification')
    return {
      recipientId: recipient.recipientId,
      messageId: message.messageId,
      sourceType: message.sourceType,
      category: message.category,
      priority: message.priority,
      title: message.title,
      content: message.content,
      referenceType: message.referenceType,
      referenceId: message.referenceId,
      read: recipient.readAt !== null,
      readAt: recipient.readAt,
      deliveredAt: recipient.deliveredAt,
    }
  }

  async function inboxActor(ctx: Parameters<Route['handler']>[0]) {
    const actor = await requireRole(ctx)
    const account = knownAccounts.get(actor.accountId)
    if (account) deliver(account)
    return actor
  }

  return [
    // ---------- BM-022a: hộp thư cá nhân ----------
    {
      method: 'GET',
      pattern: /^\/api\/v1\/notifications\/my$/,
      handler: async (ctx) => {
        const actor = await inboxActor(ctx)
        const { page, size } = pageParams(ctx.query)
        const unreadOnly = boolParam(ctx.query, 'unreadOnly')
        const category = enumParam(ctx.query, 'category', CATEGORIES)
        const items = state.recipients
          .filter((item) => item.accountId === actor.accountId && (unreadOnly === null || (item.readAt === null) === unreadOnly))
          .map((item) => toMine(item.recipientId))
          .filter((item) => category === null || item.category === category)
          .sort((a, b) => b.deliveredAt.localeCompare(a.deliveredAt) || b.recipientId - a.recipientId)
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/notifications\/my\/unread-count$/,
      handler: async (ctx) => {
        const actor = await inboxActor(ctx)
        return ok({ unreadCount: state.recipients.filter((item) => item.accountId === actor.accountId && item.readAt === null).length })
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/notifications\/my\/(\d+)\/read$/,
      handler: async (ctx) => {
        const actor = await inboxActor(ctx)
        const recipient = myRecipient(Number(ctx.params[0]), actor.accountId)
        if (recipient.readAt === null) {
          recipient.readAt = nowIso()
          store.save()
        }
        return ok(toMine(recipient.recipientId))
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/notifications\/my\/read-all$/,
      handler: async (ctx) => {
        const actor = await inboxActor(ctx)
        const unread = state.recipients.filter((item) => item.accountId === actor.accountId && item.readAt === null)
        const at = nowIso()
        for (const item of unread) item.readAt = at
        store.save()
        return ok({ markedCount: unread.length })
      },
    },

    // ---------- BM-022b: quản lý và phát hành ----------
    {
      method: 'POST',
      pattern: /^\/api\/v1\/notifications$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, ...STAFF)
        const input = readInput(ctx.body, false)
        const message: NotificationMessage = {
          messageId: store.nextId('message'),
          sourceType: 'MANUAL',
          category: input.category,
          priority: input.priority,
          title: input.title,
          content: input.content,
          targetType: input.targetType,
          unitAudience: input.unitAudience,
          targetValues: input.targetValues,
          referenceType: input.referenceType,
          referenceId: input.referenceId,
          status: 'DRAFT',
          createdByAccountId: actor.accountId,
          publishedByAccountId: null,
          publishedAt: null,
          createdAt: nowIso(),
          version: 0,
        }
        state.messages.push(message)
        if (input.publishImmediately) publish(message, actor.accountId)
        store.save()
        return created(toManage(message))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/notifications$/,
      handler: async (ctx) => {
        await requireRole(ctx, ...STAFF)
        const { page, size } = pageParams(ctx.query)
        const status = enumParam(ctx.query, 'status', ['DRAFT', 'PUBLISHED'] as const)
        const category = enumParam(ctx.query, 'category', CATEGORIES)
        const sourceType = enumParam(ctx.query, 'sourceType', ['MANUAL', 'SYSTEM'] as const)
        const targetType = enumParam(ctx.query, 'targetType', TARGET_TYPES)
        const items = state.messages
          .filter(
            (item) =>
              (status === null || item.status === status) &&
              (category === null || item.category === category) &&
              (sourceType === null || item.sourceType === sourceType) &&
              (targetType === null || item.targetType === targetType),
          )
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt) || b.messageId - a.messageId)
          .map(toManage)
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/notifications\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, ...STAFF)
        return ok(toManage(find(Number(ctx.params[0]))))
      },
    },
    {
      method: 'PUT',
      pattern: /^\/api\/v1\/notifications\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, ...STAFF)
        const message = find(Number(ctx.params[0]))
        const input = readInput(ctx.body, true)
        if (message.status !== 'DRAFT') throw conflict('NOTIFICATION_ALREADY_PUBLISHED', 'Notification is already published')
        if (input.version !== message.version) throw conflict('NOTIFICATION_VERSION_CONFLICT', 'Notification was modified')
        Object.assign(message, {
          title: input.title,
          content: input.content,
          category: input.category,
          priority: input.priority,
          targetType: input.targetType,
          unitAudience: input.unitAudience,
          targetValues: input.targetValues,
          referenceType: input.referenceType,
          referenceId: input.referenceId,
          version: message.version + 1,
        })
        store.save()
        return ok(toManage(message))
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/notifications\/(\d+)\/publish$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, ...STAFF)
        const message = find(Number(ctx.params[0]))
        if (message.status !== 'DRAFT') throw conflict('NOTIFICATION_ALREADY_PUBLISHED', 'Notification is already published')
        publish(message, actor.accountId)
        store.save()
        return ok(toManage(message))
      },
    },
    {
      method: 'DELETE',
      pattern: /^\/api\/v1\/notifications\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, ...STAFF)
        const message = find(Number(ctx.params[0]))
        if (message.status !== 'DRAFT') throw conflict('NOTIFICATION_ALREADY_PUBLISHED', 'Notification is already published')
        state.messages.splice(state.messages.indexOf(message), 1)
        store.save()
        return noContent()
      },
    },
  ]
}
