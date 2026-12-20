import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { submitPaymentRequest, type PaymentRequest } from '../../api/collection'
import { Alert } from '../../components/Alert'
import { StatusBadge } from '../../components/Badge'
import { Dialog } from '../../components/Dialog'
import { TextField } from '../../components/form'
import { QrCodeImage } from '../../components/QrCodeImage'
import { errorMessage } from '../../lib/errors'
import { formatDateTime } from '../../lib/format'
import { formatVnd } from '../../lib/money'

export function PaymentRequestQrDialog({
  request,
  mode,
  allowTransfer = true,
  onClose,
  onChanged,
}: {
  request: PaymentRequest
  mode: 'resident' | 'staff'
  allowTransfer?: boolean
  onClose: () => void
  onChanged?: (req: PaymentRequest) => void
}) {
  const { t } = useTranslation()
  const [active, setActive] = useState<PaymentRequest>(request)
  const [bankRef, setBankRef] = useState(request.residentBankRef ?? '')
  const [note, setNote] = useState(request.residentNote ?? '')
  const [error, setError] = useState<string | null>(null)
  const [successMsg, setSuccessMsg] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [copiedField, setCopiedField] = useState<'content' | 'amount' | null>(null)
  const [pastDeadline, setPastDeadline] = useState(() => Date.parse(request.expiresAt) <= Date.now())

  useEffect(() => {
    if (active.status !== 'PENDING' || pastDeadline) return
    const deadline = Date.parse(active.expiresAt)
    const timer = window.setInterval(() => {
      if (deadline <= Date.now()) setPastDeadline(true)
    }, 1000)
    return () => window.clearInterval(timer)
  }, [active.status, active.expiresAt, pastDeadline])

  async function handleCopy(text: string, field: 'content' | 'amount') {
    try {
      await navigator.clipboard.writeText(text)
      setCopiedField(field)
      window.setTimeout(() => setCopiedField((prev) => (prev === field ? null : prev)), 1800)
    } catch {
      // Clipboard API may be unavailable on plain HTTP LAN
    }
  }

  async function handleSubmitTransfer() {
    setBusy(true)
    setError(null)
    setSuccessMsg(null)
    try {
      const updated = await submitPaymentRequest(active.id, {
        bankReference: bankRef.trim() || null,
        note: note.trim() || null,
      })
      setActive(updated)
      setSuccessMsg(t('paymentRequests.submittedSuccess'))
      onChanged?.(updated)
    } catch (err) {
      setError(errorMessage(err))
    } finally {
      setBusy(false)
    }
  }

  const residentContribution = mode === 'resident' && active.items.some((item) => item.purposeType === 'CONTRIBUTION')
  const expired = active.status === 'PENDING' && pastDeadline
  const status = expired ? 'EXPIRED' : active.status
  const canResidentSubmit = mode === 'resident' && (status === 'PENDING' || status === 'SUBMITTED')
  const showTransfer = !residentContribution || (allowTransfer && status === 'PENDING')

  return (
    <Dialog title={t('paymentRequests.dialogTitleQr', { code: active.referenceCode })} wide onClose={onClose}>
      <div className="bm-dialog__body">
        {error && <Alert tone="danger">{error}</Alert>}
        {successMsg && <Alert tone="info">{successMsg}</Alert>}
        <Alert tone="warning">{t('paymentRequests.demoNotice')}</Alert>
        {residentContribution && status === 'PENDING' &&
          <p className="bm-hint">{t(showTransfer ? 'paymentRequests.contributionTransferWindow' : 'paymentRequests.reportOnly')}</p>}

        <div className="bm-qr-layout">
          <div className="bm-qr-box">
            {showTransfer && <QrCodeImage
              payload={active.qrPayload}
              alt={t('paymentRequests.qrAlt', { code: active.referenceCode })}
              size={220}
            />}
            <StatusBadge
              status={status}
              label={t(`enum.PaymentRequestStatus.${status}`)}
            />
            <span className="bm-hint">
              {t('paymentRequests.expiresAt')}: {formatDateTime(active.expiresAt)}
            </span>
          </div>

          <div className="bm-stack" style={{ gap: 14 }}>
            <dl className="bm-dl">
              <div>
                <dt>{t('paymentRequests.payer')}</dt>
                <dd>{active.payerNameSnapshot}</dd>
              </div>
              {showTransfer && (
                <>
                  <div>
                    <dt>{t('paymentRequests.bankName')}</dt>
                    <dd>{active.bankInfo.bankName}</dd>
                  </div>
                  <div>
                    <dt>{t('paymentRequests.accountNo')}</dt>
                    <dd className="bm-tabular"><strong>{active.bankInfo.accountNo}</strong></dd>
                  </div>
                  <div>
                    <dt>{t('paymentRequests.accountName')}</dt>
                    <dd>{active.bankInfo.accountName}</dd>
                  </div>
                </>
              )}
              <div>
                <dt>{t('paymentRequests.totalSelected')}</dt>
                <dd className="bm-tabular">
                  <strong>{formatVnd(active.totalAmount)}</strong>{' '}
                  {showTransfer && <button
                    type="button"
                    className="bm-btn bm-btn--link"
                    onClick={() => handleCopy(String(active.totalAmount), 'amount')}
                  >
                    {copiedField === 'amount' ? t('paymentRequests.copied') : t('paymentRequests.copyAmount')}
                  </button>}
                </dd>
              </div>
              <div>
                <dt>{t('paymentRequests.transferContent')}</dt>
                <dd className="bm-tabular">
                  <strong>{active.transferContent}</strong>{' '}
                  {showTransfer && <button
                    type="button"
                    className="bm-btn bm-btn--link"
                    onClick={() => handleCopy(active.transferContent, 'content')}
                  >
                    {copiedField === 'content' ? t('paymentRequests.copied') : t('paymentRequests.copyContent')}
                  </button>}
                </dd>
              </div>
              <div>
                <dt>{t('paymentRequests.referenceCode')}</dt>
                <dd className="bm-tabular">{active.referenceCode}</dd>
              </div>
            </dl>

            {active.accountantMessage && (
              <Alert tone="info">
                <strong>{t('paymentRequests.accountantMessage')}:</strong> {active.accountantMessage}
              </Alert>
            )}

            <div className="bm-stack" style={{ gap: 6 }}>
              <strong>{t('paymentRequests.itemsTitle')}</strong>
              <ul className="bm-stack" style={{ gap: 4, margin: 0, paddingLeft: 18 }}>
                {active.items.map((item) => (
                  <li key={item.id}>
                    <span className="bm-muted">[{t(`enum.ReceiptPurposeType.${item.purposeType}`)}]</span>{' '}
                    {item.descriptionSnapshot} — <strong className="bm-tabular">{formatVnd(item.amount)}</strong>
                  </li>
                ))}
              </ul>
            </div>

            {canResidentSubmit && (
              <div className="bm-stack" style={{ gap: 10 }}>
                <strong>{t('paymentRequests.submitSectionTitle')}</strong>
                <TextField
                  label={t('paymentRequests.bankRefLabel')}
                  placeholder={t('paymentRequests.bankRefPlaceholder')}
                  value={bankRef}
                  onChange={setBankRef}
                />
                <TextField
                  label={t('paymentRequests.note')}
                  placeholder={t('paymentRequests.notePlaceholder')}
                  value={note}
                  onChange={setNote}
                />
              </div>
            )}

            {active.status === 'REJECTED' && active.reviewReason && (
              <Alert tone="danger">
                {t('paymentRequests.reviewReason')}: {active.reviewReason}
              </Alert>
            )}
          </div>
        </div>

        <div className="bm-dialog__actions">
          {canResidentSubmit && (
            <button type="button" className="bm-btn bm-btn--primary" disabled={busy} onClick={handleSubmitTransfer}>
              {busy ? t('paymentRequests.submitting') : t(status === 'SUBMITTED' ? 'paymentRequests.updateTransferReport' : 'paymentRequests.submitBtn')}
            </button>
          )}
          <button type="button" className="bm-btn bm-btn--secondary" onClick={onClose}>
            {t('common.close')}
          </button>
        </div>
      </div>
    </Dialog>
  )
}
