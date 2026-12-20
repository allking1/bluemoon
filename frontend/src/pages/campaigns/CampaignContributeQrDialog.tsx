import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { createCampaignPaymentRequest, type PaymentRequest } from '../../api/collection'
import type { Campaign } from '../../api/contribution'
import { getMyHousehold } from '../../api/residency'
import { Alert } from '../../components/Alert'
import { Dialog } from '../../components/Dialog'
import { TextField } from '../../components/form'
import { LoadingRows } from '../../components/QueryStates'
import { errorMessage } from '../../lib/errors'
import { parseWholeVnd } from '../../lib/money'
import { useQuery } from '../../lib/useQuery'
import { PaymentRequestQrDialog } from '../payments/PaymentRequestQrDialog'

export function CampaignContributeQrDialog({
  campaign,
  onClose,
  onCreated,
  onChanged,
}: {
  campaign: Campaign
  onClose: () => void
  onCreated?: () => void
  onChanged?: () => void
}) {
  const { t } = useTranslation()
  const household = useQuery(() => getMyHousehold(), [])
  const [amount, setAmount] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [created, setCreated] = useState<PaymentRequest | null>(null)

  if (created) {
    return <PaymentRequestQrDialog request={created} mode="resident" onClose={onClose} onChanged={onChanged} />
  }

  async function handleSubmit() {
    setError(null)
    const parsed = parseWholeVnd(amount)
    if (parsed === null) {
      setError(t('validation.wholeVnd'))
      return
    }
    setBusy(true)
    try {
      const req = await createCampaignPaymentRequest(campaign.campaignId, parsed)
      setCreated(req)
      onCreated?.()
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  return (
    <Dialog
      title={t('paymentRequests.contributeDialogTitle', { name: campaign.campaignName })}
      onClose={onClose}
    >
      <div className="bm-dialog__body">
        {error && <Alert tone="danger">{error}</Alert>}
        {household.data === undefined ? (
          <LoadingRows />
        ) : !household.data.inHousehold || !household.data.household ? (
          <>
            <Alert tone="info">{t('paymentRequests.contributeNoHousehold')}</Alert>
            <div className="bm-dialog__actions">
              <button type="button" className="bm-btn bm-btn--secondary" onClick={onClose}>
                {t('common.close')}
              </button>
            </div>
          </>
        ) : (
          <>
            <p className="bm-hint">
              {t('paymentRequests.contributeHouseholdInfo', { code: household.data.household.householdCode })}
            </p>
            <TextField
              label={t('paymentRequests.amountVnd')}
              inputMode="numeric"
              placeholder="100000"
              value={amount}
              onChange={setAmount}
            />
            <div className="bm-dialog__actions">
              <button type="button" className="bm-btn bm-btn--secondary" onClick={onClose}>
                {t('common.cancel')}
              </button>
              <button
                type="button"
                className="bm-btn bm-btn--primary"
                disabled={busy}
                onClick={handleSubmit}
              >
                {busy ? t('paymentRequests.creating') : t('paymentRequests.contributeNow')}
              </button>
            </div>
          </>
        )}
      </div>
    </Dialog>
  )
}
