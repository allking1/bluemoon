import { useRef, type KeyboardEvent, type ReactNode } from 'react'

export type TabItem<K extends string> = { id: K; label: string }

/** Thanh tab theo mẫu WAI-ARIA: phím trái/phải để chuyển tab. Nội dung do nơi gọi render. */
export function Tabs<K extends string>({
  tabs,
  active,
  onChange,
  label,
  idPrefix,
}: {
  tabs: readonly TabItem<K>[]
  active: K
  onChange: (id: K) => void
  label: string
  idPrefix: string
}) {
  const refs = useRef<(HTMLButtonElement | null)[]>([])

  function handleKey(event: KeyboardEvent<HTMLButtonElement>, index: number) {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return
    event.preventDefault()
    const next = (index + (event.key === 'ArrowRight' ? 1 : -1) + tabs.length) % tabs.length
    onChange(tabs[next].id)
    refs.current[next]?.focus()
  }

  return (
    <div className="bm-tabs" role="tablist" aria-label={label}>
      {tabs.map((tab, index) => (
        <button
          key={tab.id}
          ref={(element) => {
            refs.current[index] = element
          }}
          type="button"
          role="tab"
          id={`${idPrefix}-tab-${tab.id}`}
          aria-controls={`${idPrefix}-panel-${tab.id}`}
          aria-selected={tab.id === active}
          tabIndex={tab.id === active ? 0 : -1}
          className="bm-tab"
          onClick={() => onChange(tab.id)}
          onKeyDown={(event) => handleKey(event, index)}
        >
          {tab.label}
        </button>
      ))}
    </div>
  )
}

export function TabPanel<K extends string>({ id, idPrefix, children }: { id: K; idPrefix: string; children: ReactNode }) {
  return (
    <div role="tabpanel" id={`${idPrefix}-panel-${id}`} aria-labelledby={`${idPrefix}-tab-${id}`}>
      {children}
    </div>
  )
}
