import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { createCampaign, updateCampaign, type Campaign } from '../../api/contribution'
import { FormDialog } from '../../components/Dialog'
import { DateField, TextAreaField, TextField } from '../../components/form'
import { campaignLookup } from '../../lib/lookups'
import { after, first, hasErrors, maxLength, required, requiredDate } from '../../lib/validation'

/** Tạo hoặc sửa đợt nháp. Đợt đã mở hoặc đã đóng không sửa được (CAMPAIGN_STATUS_NOT_DRAFT). */
export function CampaignFormDialog({ campaign, onClose, onSaved }: { campaign?: Campaign; onClose: () => void; onSaved: (campaign: Campaign) => void }) {
  const { t } = useTranslation()
  const [code, setCode] = useState(campaign?.campaignCode ?? '')
  const [name, setName] = useState(campaign?.campaignName ?? '')
  const [description, setDescription] = useState(campaign?.description ?? '')
  const [startsOn, setStartsOn] = useState(campaign?.startsOn ?? '')
  const [endsOn, setEndsOn] = useState(campaign?.endsOn ?? '')
  const [errors, setErrors] = useState<Record<string, string | null>>({})

  return (
    <FormDialog
      title={campaign ? t('campaigns.editTitle', { code: campaign.campaignCode }) : t('campaigns.createTitle')}
      submitLabel={campaign ? t('common.save') : t('campaigns.create')}
      onClose={onClose}
      validate={() => {
        const result = {
          code: first(required(code), maxLength(code, 40)),
          name: first(required(name), maxLength(name, 200)),
          description: maxLength(description, 500),
          startsOn: requiredDate(startsOn),
          endsOn: endsOn ? after(endsOn, startsOn) : null,
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        const input = {
          campaignCode: code.trim(),
          campaignName: name.trim(),
          description: description.trim() || null,
          startsOn,
          endsOn: endsOn || null,
        }
        const saved = campaign ? await updateCampaign(campaign.campaignId, { ...input, version: campaign.version }) : await createCampaign(input)
        campaignLookup.invalidate(saved.campaignId)
        onSaved(saved)
      }}
    >
      {!campaign && <p className="bm-muted">{t('campaigns.createIntro')}</p>}
      <div className="bm-grid-2">
        <TextField label={t('campaigns.code')} value={code} onChange={setCode} error={errors.code} hint={t('campaigns.codeHint')} autoComplete="off" />
        <TextField label={t('campaigns.name')} value={name} onChange={setName} error={errors.name} />
      </div>
      <TextAreaField label={t('campaigns.descriptionLabel')} value={description} onChange={setDescription} error={errors.description} optional maxLength={500} />
      <div className="bm-grid-2">
        <DateField label={t('campaigns.startsOn')} value={startsOn} onChange={setStartsOn} error={errors.startsOn} hint={t('campaigns.startsOnHint')} />
        <DateField label={t('period.endExclusive')} value={endsOn} onChange={setEndsOn} error={errors.endsOn} hint={t('campaigns.endsOnHint')} optional />
      </div>
    </FormDialog>
  )
}
