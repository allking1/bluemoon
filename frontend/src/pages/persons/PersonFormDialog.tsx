import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { createPerson, updatePerson, type Gender, type Person, type PersonInput } from '../../api/identity'
import { FormDialog } from '../../components/Dialog'
import { DateField, SelectField, TextField } from '../../components/form'
import { personLookup } from '../../lib/lookups'
import { blankToNull, email, first, hasErrors, maxLength, notFuture, required } from '../../lib/validation'

const GENDERS: readonly Gender[] = ['MALE', 'FEMALE', 'OTHER', 'UNSPECIFIED']

/**
 * Tạo hoặc sửa hồ sơ Person (identity mục 4). Sửa gửi kèm `version` để chống ghi đè.
 * Lưu ý backend: số điện thoại tối đa 32 ký tự khi tạo nhưng 15 khi sửa; client theo đúng từng giới hạn.
 */
export function PersonFormDialog({
  person,
  initialFullName,
  onClose,
  onSaved,
}: {
  person?: Person
  /** Họ tên điền sẵn khi tạo mới, vd lấy từ đơn xác minh. */
  initialFullName?: string
  onClose: () => void
  onSaved: (person: Person) => void
}) {
  const { t } = useTranslation()
  const [fullName, setFullName] = useState(person?.fullName ?? initialFullName ?? '')
  const [dateOfBirth, setDateOfBirth] = useState(person?.dateOfBirth ?? '')
  const [gender, setGender] = useState<Gender | ''>(person?.gender ?? '')
  const [identityNumber, setIdentityNumber] = useState(person?.identityNumber ?? '')
  const [phoneNumber, setPhoneNumber] = useState(person?.phoneNumber ?? '')
  const [emailValue, setEmailValue] = useState(person?.email ?? '')
  const [errors, setErrors] = useState<Record<string, string | null>>({})
  const phoneMax = person ? 15 : 32

  const input = (): PersonInput => ({
    fullName: fullName.trim(),
    dateOfBirth: dateOfBirth || null,
    gender: gender || null,
    identityNumber: blankToNull(identityNumber),
    phoneNumber: blankToNull(phoneNumber),
    email: blankToNull(emailValue),
  })

  return (
    <FormDialog
      title={person ? t('persons.editTitle') : t('persons.createTitle')}
      submitLabel={person ? t('common.save') : t('persons.create')}
      onClose={onClose}
      validate={() => {
        const result = {
          fullName: first(required(fullName), maxLength(fullName, 200)),
          dateOfBirth: notFuture(dateOfBirth),
          identityNumber: maxLength(identityNumber, 32),
          phoneNumber: maxLength(phoneNumber, phoneMax),
          email: first(email(emailValue), maxLength(emailValue, 254)),
        }
        setErrors(result)
        return !hasErrors(result)
      }}
      onSubmit={async () => {
        const saved = person ? await updatePerson(person.id, { ...input(), version: person.version }) : await createPerson(input())
        personLookup.invalidate(saved.id)
        onSaved(saved)
      }}
    >
      <TextField label={t('person.fullName')} value={fullName} onChange={setFullName} error={errors.fullName} autoComplete="off" />
      <div className="bm-grid-2">
        <DateField label={t('person.dateOfBirth')} value={dateOfBirth} onChange={setDateOfBirth} error={errors.dateOfBirth} optional />
        <SelectField<Gender>
          label={t('person.gender')}
          value={gender}
          onChange={setGender}
          options={GENDERS.map((value) => ({ value, label: t(`enum.Gender.${value}`) }))}
          placeholder={t('form.notSpecified')}
          optional
        />
      </div>
      <TextField
        label={t('person.identityNumber')}
        value={identityNumber}
        onChange={setIdentityNumber}
        error={errors.identityNumber}
        hint={t('persons.identityHint')}
        inputMode="numeric"
        optional
      />
      <div className="bm-grid-2">
        <TextField
          label={t('person.phoneNumber')}
          type="tel"
          value={phoneNumber}
          onChange={setPhoneNumber}
          error={errors.phoneNumber}
          optional
        />
        <TextField label={t('person.email')} type="email" value={emailValue} onChange={setEmailValue} error={errors.email} optional />
      </div>
    </FormDialog>
  )
}
