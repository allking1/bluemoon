import { useState, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import type { RoleCode } from '../../api/auth'
import {
  createNotification,
  NOTIFICATION_CATEGORIES,
  NOTIFICATION_PRIORITIES,
  NOTIFICATION_TARGET_TYPES,
  UNIT_AUDIENCES,
  updateNotification,
  type ManagedNotification,
  type NotificationCategory,
  type NotificationPriority,
  type NotificationTargetType,
  type UnitAudience,
} from '../../api/notification'
import type { Unit } from '../../api/property'
import { FormDialog } from '../../components/Dialog'
import { CheckboxField, SelectField, TextAreaField, TextField } from '../../components/form'
import { UnitPicker } from '../../components/pickers'
import { UnitRef } from '../../components/refs'
import { Alert } from '../../components/Alert'
import { useCanReadPropertyAndResidency, useRoles } from '../../auth/useRoles'
import { notifyNotificationsChanged } from '../../lib/events'
import { AccountTargetLabel, AccountTargets, FloorTargets, HouseholdTargetLabel, HouseholdTargets } from './targets'
import { first, hasErrors, maxLength, required } from '../../lib/validation'

const ROLES: readonly RoleCode[] = ['ADMIN', 'MANAGER', 'ACCOUNTANT', 'USER']
const splitList = (text: string) => text.split(/[,\s]+/).map((value) => value.trim()).filter(Boolean)

/**
 * Soạn thông báo thủ công (BM-022b): nháp hoặc phát hành ngay. Đối tượng nhận theo vai trò, tầng, căn, hộ,
 * mã tài khoản hoặc mọi tài khoản đang hoạt động; server chọn người nhận lúc phát hành.
 */
export function NotificationFormDialog({
  notification,
  onClose,
  onSaved,
}: {
  notification?: ManagedNotification
  onClose: () => void
  onSaved: (notification: ManagedNotification) => void
}) {
  const { t } = useTranslation()
  const initialType = notification?.targetType ?? 'ALL_ACTIVE_ACCOUNTS'
  const initialValues = notification?.targetValues ?? []
  const [title, setTitle] = useState(notification?.title ?? '')
  const [content, setContent] = useState(notification?.content ?? '')
  const [category, setCategory] = useState<NotificationCategory | ''>(notification?.category ?? 'GENERAL')
  const [priority, setPriority] = useState<NotificationPriority | ''>(notification?.priority ?? 'NORMAL')
  const [targetType, setTargetType] = useState<NotificationTargetType | ''>(initialType)
  const [audience, setAudience] = useState<UnitAudience | ''>(notification?.unitAudience ?? 'ALL_RELATED')
  const [roles, setRoles] = useState<RoleCode[]>(initialType === 'BY_ROLE' ? (initialValues as RoleCode[]) : [])
  const [floors, setFloors] = useState(initialType === 'BY_FLOOR' ? initialValues.join(', ') : '')
  const [floorList, setFloorList] = useState<number[]>(initialType === 'BY_FLOOR' ? initialValues.map(Number) : [])
  const [accountIds, setAccountIds] = useState<number[]>(initialType === 'SPECIFIC_ACCOUNTS' ? initialValues.map(Number) : [])
  const [unitIds, setUnitIds] = useState<number[]>(initialType === 'BY_UNIT' ? initialValues.map(Number) : [])
  const [householdIds, setHouseholdIds] = useState<number[]>(initialType === 'BY_HOUSEHOLD' ? initialValues.map(Number) : [])
  const [publishNow, setPublishNow] = useState(false)
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  // Mỗi kiểu gửi cần quyền tra cứu tương ứng: căn/hộ cần GET /units, /households (MANAGER, ACCOUNTANT);
  // tài khoản cụ thể cần GET /admin/accounts (ADMIN). Không có quyền thì ẩn kiểu đó. Bản nháp có sẵn kiểu đó
  // (do người khác soạn) vẫn giữ lựa chọn để không đổi ngầm đối tượng nhận, nhưng khóa danh sách.
  const canPickUnits = useCanReadPropertyAndResidency()
  const canPickAccounts = useRoles().includes('ADMIN')
  const canPick = (value: NotificationTargetType | '') =>
    value === 'BY_UNIT' || value === 'BY_HOUSEHOLD' ? canPickUnits : value === 'SPECIFIC_ACCOUNTS' ? canPickAccounts : true
  const targetOptions = NOTIFICATION_TARGET_TYPES.filter((value) => canPick(value) || value === initialType)
  const lockedTarget = !canPick(targetType)

  function targetValues(): string[] {
    switch (targetType) {
      case 'BY_ROLE':
        return roles
      case 'BY_FLOOR':
        return canPickUnits ? floorList.map(String) : splitList(floors)
      case 'BY_UNIT':
        return unitIds.map(String)
      case 'BY_HOUSEHOLD':
        return householdIds.map(String)
      case 'SPECIFIC_ACCOUNTS':
        return accountIds.map(String)
      default:
        return []
    }
  }

  function targetError(): string | null {
    const values = targetValues()
    if (targetType === 'ALL_ACTIVE_ACCOUNTS' || targetType === '') return null
    if (values.length === 0) return t('notifications.targetRequired')
    if (targetType === 'BY_FLOOR' && !values.every((value) => /^-?\d+$/.test(value) && Number(value) >= -5 && Number(value) <= 200)) {
      return t('notifications.floorsInvalid')
    }
    return null
  }

  const usesAudience = targetType === 'BY_FLOOR' || targetType === 'BY_UNIT'

  return (
    <FormDialog
      title={notification ? t('notifications.editTitle') : t('notifications.createTitle')}
      submitLabel={notification ? t('common.save') : publishNow ? t('notifications.publishNow') : t('notifications.saveDraft')}
      onClose={onClose}
      validate={() => {
        const result = {
          title: first(required(title), maxLength(title, 200)),
          content: first(required(content), maxLength(content, 10000)),
          category: category ? null : t('validation.required'),
          priority: priority ? null : t('validation.required'),
          targetType: targetType ? null : t('validation.required'),
          target: targetError(),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        if (!category || !priority || !targetType) return
        const input = {
          title: title.trim(),
          content: content.trim(),
          category,
          priority,
          targetType,
          unitAudience: usesAudience && audience ? audience : null,
          targetValues: targetValues(),
          referenceType: notification?.referenceType ?? null,
          referenceId: notification?.referenceId ?? null,
        }
        const saved = notification
          ? await updateNotification(notification.messageId, { ...input, version: notification.version })
          : await createNotification({ ...input, publishImmediately: publishNow })
        if (saved.status === 'PUBLISHED') notifyNotificationsChanged()
        onSaved(saved)
      }}
    >
      <TextField label={t('notifications.title')} value={title} onChange={setTitle} error={errors.title} maxLength={200} />
      <TextAreaField label={t('notifications.content')} value={content} onChange={setContent} error={errors.content} rows={6} />
      <div className="bm-grid-2">
        <SelectField<NotificationCategory>
          label={t('notifications.category')}
          value={category}
          onChange={setCategory}
          options={NOTIFICATION_CATEGORIES.map((value) => ({ value, label: t(`enum.NotificationCategory.${value}`) }))}
          error={errors.category}
        />
        <SelectField<NotificationPriority>
          label={t('notifications.priority')}
          value={priority}
          onChange={setPriority}
          options={NOTIFICATION_PRIORITIES.map((value) => ({ value, label: t(`enum.NotificationPriority.${value}`) }))}
          error={errors.priority}
        />
      </div>
      <SelectField<NotificationTargetType>
        label={t('notifications.targetType')}
        value={targetType}
        onChange={setTargetType}
        options={targetOptions.map((value) => ({ value, label: t(`enum.NotificationTargetType.${value}`) }))}
        error={errors.targetType}
        hint={[
          t('notifications.targetHint'),
          canPickUnits ? null : t('notifications.unitTargetsStaffOnly'),
          canPickAccounts ? null : t('notifications.accountTargetsAdminOnly'),
        ]
          .filter(Boolean)
          .join(' ')}
      />
      {lockedTarget && <Alert tone="warning">{t('notifications.targetLocked')}</Alert>}
      {targetType === 'BY_ROLE' && (
        <fieldset className="bm-stack" style={{ border: 0, padding: 0, margin: 0 }}>
          <legend className="bm-label">{t('notifications.roles')}</legend>
          {ROLES.map((role) => (
            <CheckboxField
              key={role}
              label={t(`enum.RoleCode.${role}`)}
              checked={roles.includes(role)}
              onChange={(checked) => setRoles(checked ? [...roles, role] : roles.filter((item) => item !== role))}
            />
          ))}
          {errors.target && <p className="bm-field-error">{errors.target}</p>}
        </fieldset>
      )}
      {targetType === 'BY_FLOOR' &&
        (canPickUnits ? (
          <FloorTargets value={floorList} onChange={setFloorList} error={errors.target} />
        ) : (
          <TextField label={t('notifications.floors')} value={floors} onChange={setFloors} error={errors.target} hint={t('notifications.floorsHint')} />
        ))}
      {targetType === 'SPECIFIC_ACCOUNTS' && (
        <IdList
          ids={accountIds}
          render={(id) => (canPickAccounts ? <AccountTargetLabel id={id} /> : t('notifications.accountNumber', { id }))}
          onRemove={(id) => setAccountIds(accountIds.filter((item) => item !== id))}
          picker={canPickAccounts && <AccountTargets value={accountIds} onChange={setAccountIds} error={errors.target} />}
        />
      )}
      {targetType === 'BY_UNIT' && (
        <IdList
          ids={unitIds}
          render={(id) => (canPickUnits ? <UnitRef id={id} /> : t('units.unitNumber', { id }))}
          onRemove={(id) => setUnitIds(unitIds.filter((item) => item !== id))}
          picker={
            canPickUnits && <UnitPicker
              label={t('notifications.addUnit')}
              value={null}
              error={errors.target}
              onChange={(unit: Unit | null) => unit && !unitIds.includes(unit.id) && setUnitIds([...unitIds, unit.id])}
            />
          }
        />
      )}
      {targetType === 'BY_HOUSEHOLD' && (
        <IdList
          ids={householdIds}
          render={(id) => (canPickUnits ? <HouseholdTargetLabel id={id} /> : t('households.householdNumber', { id }))}
          onRemove={(id) => setHouseholdIds(householdIds.filter((item) => item !== id))}
          picker={canPickUnits && <HouseholdTargets value={householdIds} onChange={setHouseholdIds} error={errors.target} />}
        />
      )}
      {usesAudience && (
        <SelectField<UnitAudience>
          label={t('notifications.audience')}
          value={audience}
          onChange={setAudience}
          options={UNIT_AUDIENCES.map((value) => ({ value, label: t(`enum.UnitAudience.${value}`) }))}
        />
      )}
      {!notification && (
        <CheckboxField label={t('notifications.publishImmediately')} checked={publishNow} onChange={setPublishNow} hint={t('notifications.publishImmediatelyHint')} />
      )}
    </FormDialog>
  )
}

function IdList({ ids, render, onRemove, picker }: { ids: number[]; render: (id: number) => ReactNode; onRemove: (id: number) => void; picker: ReactNode }) {
  const { t } = useTranslation()
  return (
    <div className="bm-stack">
      {ids.length > 0 && (
        <ul className="bm-row" style={{ listStyle: 'none', margin: 0, padding: 0 }} aria-label={t('notifications.selectedTargets')}>
          {ids.map((id) => (
            <li key={id} className="bm-chip" style={{ gap: 6 }}>
              {render(id)}
              <button type="button" className="bm-btn bm-btn--link" style={{ minHeight: 0, padding: 0 }} onClick={() => onRemove(id)} aria-label={t('notifications.removeTarget')}>
                ×
              </button>
            </li>
          ))}
        </ul>
      )}
      {picker}
    </div>
  )
}
