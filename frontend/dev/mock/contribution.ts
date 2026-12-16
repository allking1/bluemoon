// CHỈ DÙNG CHO DEV. Mock module contribution (BM-015) theo docs/api/contribution.md trên nhánh `contribution`.
import {
  business,
  conflict,
  containsIgnoreCase,
  created,
  dateParam,
  enumParam,
  notFound,
  ok,
  pageParams,
  paginate,
  requireRole,
  Validator,
  type Ctx,
  type Route,
} from './http.ts'
import { businessDate, nowIso, type Campaign, type Store } from './store.ts'

const STATUSES: readonly Campaign['status'][] = ['DRAFT', 'OPEN', 'CLOSED']

type BackendHousehold = { householdId: number; validFrom: string | null; closedOn: string | null }

export function contributionRoutes(store: Store): Route[] {
  const state = store.state
  const find = (id: number) => {
    const campaign = state.campaigns.find((item) => item.campaignId === id)
    if (!campaign) throw notFound('Campaign')
    return campaign
  }

  function readInput(ctx: Ctx, withVersion: boolean) {
    const v = new Validator(ctx.body)
    const campaignCode = v.string('campaignCode', { required: true, max: 40 })
    const campaignName = v.string('campaignName', { required: true, max: 200 })
    const description = v.string('description', { max: 500 })
    const startsOn = v.date('startsOn', true)
    const endsOn = v.date('endsOn')
    const version = withVersion ? v.integer('version', { required: true, min: 0 }) : null
    v.done()
    if (startsOn && endsOn && endsOn <= startsOn) throw business('INVALID_CAMPAIGN_DATES', 'endsOn must be after startsOn')
    return { campaignCode: campaignCode ?? '', campaignName: campaignName ?? '', description: description || null, startsOn: startsOn ?? '', endsOn, version }
  }

  const codeTaken = (code: string, exceptId: number | null) =>
    state.campaigns.some((item) => item.campaignCode.toLowerCase() === code.toLowerCase() && item.campaignId !== exceptId)

  return [
    {
      method: 'POST',
      pattern: /^\/api\/v1\/contribution-campaigns$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER')
        const input = readInput(ctx, false)
        if (codeTaken(input.campaignCode, null)) throw conflict('CAMPAIGN_CODE_EXISTS', 'campaignCode already exists', 'DUPLICATE_RESOURCE')
        const campaign: Campaign = {
          campaignId: store.nextId('campaign'),
          campaignCode: input.campaignCode,
          campaignName: input.campaignName,
          description: input.description,
          startsOn: input.startsOn,
          endsOn: input.endsOn,
          status: 'DRAFT',
          createdByAccountId: actor.accountId,
          createdAt: nowIso(),
          openedByAccountId: null,
          openedAt: null,
          closedByAccountId: null,
          closedAt: null,
          version: 0,
        }
        state.campaigns.push(campaign)
        store.save()
        return created(campaign, `/api/v1/contribution-campaigns/${campaign.campaignId}`)
      },
    },
    {
      method: 'PUT',
      pattern: /^\/api\/v1\/contribution-campaigns\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER')
        const campaign = find(Number(ctx.params[0]))
        const input = readInput(ctx, true)
        if (campaign.status !== 'DRAFT') throw conflict('CAMPAIGN_STATUS_NOT_DRAFT', 'Only DRAFT campaigns can be edited', 'INVALID_STATE')
        if (input.version !== campaign.version) throw conflict('CAMPAIGN_VERSION_CONFLICT', 'Campaign was modified', 'CONCURRENCY_CONFLICT')
        if (codeTaken(input.campaignCode, campaign.campaignId)) throw conflict('CAMPAIGN_CODE_EXISTS', 'campaignCode already exists', 'DUPLICATE_RESOURCE')
        Object.assign(campaign, {
          campaignCode: input.campaignCode,
          campaignName: input.campaignName,
          description: input.description,
          startsOn: input.startsOn,
          endsOn: input.endsOn,
          version: campaign.version + 1,
        })
        store.save()
        return ok(campaign)
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/contribution-campaigns$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT')
        const { page, size } = pageParams(ctx.query)
        const status = enumParam(ctx.query, 'status', STATUSES)
        const effectiveOn = dateParam(ctx.query, 'effectiveOn')
        const items = state.campaigns.filter(
          (item) =>
            containsIgnoreCase(item.campaignCode, ctx.query.get('campaignCode')) &&
            containsIgnoreCase(item.campaignName, ctx.query.get('campaignName')) &&
            (status === null || item.status === status) &&
            (effectiveOn === null || (item.startsOn <= effectiveOn && (item.endsOn === null || item.endsOn > effectiveOn))),
        )
        return ok(paginate(items, page, size))
      },
    },
    {
      method: 'GET',
      pattern: /^\/api\/v1\/contribution-campaigns\/(\d+)$/,
      handler: async (ctx) => {
        await requireRole(ctx, 'MANAGER', 'ACCOUNTANT')
        return ok(find(Number(ctx.params[0])))
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/contribution-campaigns\/(\d+)\/open$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER')
        const campaign = find(Number(ctx.params[0]))
        if (campaign.status !== 'DRAFT') throw conflict('CAMPAIGN_STATUS_NOT_DRAFT', 'Only DRAFT campaigns can be opened', 'INVALID_STATE')
        if (campaign.endsOn !== null && campaign.endsOn <= businessDate()) throw conflict('CAMPAIGN_ALREADY_ENDED', 'Campaign period has ended', 'INVALID_STATE')
        Object.assign(campaign, { status: 'OPEN', openedByAccountId: actor.accountId, openedAt: nowIso(), version: campaign.version + 1 })
        store.save()
        return ok(campaign)
      },
    },
    {
      method: 'POST',
      pattern: /^\/api\/v1\/contribution-campaigns\/(\d+)\/close$/,
      handler: async (ctx) => {
        const actor = await requireRole(ctx, 'MANAGER')
        const campaign = find(Number(ctx.params[0]))
        if (campaign.status !== 'OPEN') throw conflict('CAMPAIGN_STATUS_NOT_OPEN', 'Only OPEN campaigns can be closed', 'INVALID_STATE')
        Object.assign(campaign, { status: 'CLOSED', closedByAccountId: actor.accountId, closedAt: nowIso(), version: campaign.version + 1 })
        store.save()
        return ok(campaign)
      },
    },
  ]
}

/** Dùng bởi mock collection: ContributionTargetValidator.validateForCollection (BM-016). */
export function contributionValidator(store: Store) {
  return async (ctx: Ctx, campaignId: number, householdId: number, receivedOn: string) => {
    const campaign = store.state.campaigns.find((item) => item.campaignId === campaignId)
    if (!campaign) throw notFound('Campaign')
    if (campaign.status !== 'OPEN') throw conflict('CAMPAIGN_STATUS_NOT_OPEN', 'Campaign is not OPEN', 'INVALID_STATE')
    if (receivedOn < campaign.startsOn || (campaign.endsOn !== null && receivedOn >= campaign.endsOn)) {
      throw conflict('CAMPAIGN_NOT_ELIGIBLE_ON_DATE', 'receivedOn is outside the campaign period', 'INVALID_STATE')
    }
    // Gần đúng HouseholdLookup: dùng ngày bắt đầu của chủ hộ hiện tại thay cho MIN(validFrom) các chủ hộ.
    const household = await ctx.backend<BackendHousehold>(`/households/${householdId}`)
    const eligible =
      household.validFrom !== null && receivedOn >= household.validFrom && (household.closedOn === null || receivedOn < household.closedOn)
    if (!eligible) throw conflict('HOUSEHOLD_NOT_ELIGIBLE_ON_DATE', 'Household is not eligible on receivedOn', 'INVALID_STATE')
  }
}
