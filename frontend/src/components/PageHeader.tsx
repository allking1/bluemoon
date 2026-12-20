import type { ReactNode } from 'react'

export function PageHeader({
  title,
  breadcrumb,
  actions,
}: {
  title: ReactNode
  breadcrumb?: ReactNode
  actions?: ReactNode
}) {
  return (
    <div>
      {breadcrumb && <nav className="bm-breadcrumb">{breadcrumb}</nav>}
      <div className="bm-page-header">
        <div className="bm-page-header__text">
          <h1 className="bm-page-title">{title}</h1>
        </div>
        {actions && <div className="bm-row">{actions}</div>}
      </div>
    </div>
  )
}
