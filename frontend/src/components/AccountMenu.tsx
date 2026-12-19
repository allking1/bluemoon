import { useEffect, useId, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation } from 'react-router'
import { initials } from '../lib/initials'
import { LanguageSwitcher } from './LanguageSwitcher'
import { ThemeToggle } from './ThemeToggle'

type Props = { displayName: string; onLogout: () => void }

/**
 * Avatar trên header mở bảng tài khoản: Hồ sơ của tôi, giao diện, ngôn ngữ, đăng xuất.
 * Không hiện tên hay vai trò ở đây; các thông tin đó xem trong Hồ sơ của tôi.
 * Dùng mẫu nút bật/tắt (disclosure) thay cho role="menu", vì bảng có ô chọn ngôn ngữ.
 */
export function AccountMenu({ displayName, onLogout }: Props) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [openedAt, setOpenedAt] = useState<string | null>(null)
  const panelId = useId()
  const rootRef = useRef<HTMLDivElement>(null)
  const buttonRef = useRef<HTMLButtonElement>(null)
  const { pathname } = useLocation()
  // Chuyển trang thì bảng tự đóng: chỉ coi là mở khi vẫn ở trang lúc mở.
  const isOpen = open && openedAt === pathname

  useEffect(() => {
    if (!isOpen) return
    rootRef.current?.querySelector<HTMLElement>('[data-autofocus]')?.focus()
    function onPointerDown(event: PointerEvent) {
      if (!rootRef.current?.contains(event.target as Node)) setOpen(false)
    }
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false)
        buttonRef.current?.focus()
      }
    }
    document.addEventListener('pointerdown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [isOpen])

  function toggle() {
    setOpenedAt(pathname)
    setOpen(!isOpen)
  }

  return (
    <div className="bm-account" ref={rootRef}>
      <button
        ref={buttonRef}
        type="button"
        className="bm-avatar bm-account__trigger"
        aria-expanded={isOpen}
        aria-controls={panelId}
        aria-label={t('account.open', { name: displayName })}
        title={displayName}
        onClick={toggle}
      >
        {initials(displayName)}
      </button>
      {isOpen && (
        <div id={panelId} className="bm-account__panel">
          <Link to="/profile" className="bm-account__item" data-autofocus onClick={() => setOpen(false)}>
            {t('nav.profile')}
          </Link>
          <div className="bm-account__row">
            <span aria-hidden="true">{t('account.theme')}</span>
            <ThemeToggle />
          </div>
          <div className="bm-account__row">
            <span aria-hidden="true">{t('common.language')}</span>
            <LanguageSwitcher />
          </div>
          <hr className="bm-account__divider" />
          <button type="button" className="bm-account__item" onClick={onLogout}>
            {t('common.logout')}
          </button>
        </div>
      )}
    </div>
  )
}
