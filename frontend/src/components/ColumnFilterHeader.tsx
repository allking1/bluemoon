import { useEffect, useLayoutEffect, useRef, useState, type KeyboardEvent } from 'react'
import { createPortal } from 'react-dom'
import { useTranslation } from 'react-i18next'
import type { SortDir, SortState } from '../lib/tableSort'
import { CloseTinyIcon, FilterActiveIcon, FilterIdleIcon, SortAscIcon, SortDescIcon } from './icons'

export type SortMode = 'text' | 'name' | 'date' | 'number' | 'priority' | 'status'

export type FilterOption = { value: string; label: string }

export type ColumnFilterConfig =
  | { kind: 'options'; options: readonly FilterOption[]; selected: readonly string[]; onChange: (next: string[]) => void }
  | { kind: 'text'; value: string; onChange: (next: string) => void; inputMode?: 'text' | 'numeric' }
  | { kind: 'number'; value: string; onChange: (next: string) => void }
  | { kind: 'month'; value: string; onChange: (next: string) => void }
  | { kind: 'dateRange'; from: string; to: string; onChange: (from: string, to: string) => void }

export type ColumnHeaderProps = {
  label: string
  columnKey: string
  align?: 'left' | 'right'
  sortMode?: SortMode
  sort?: SortState
  onSort?: (next: SortState) => void
  filter?: ColumnFilterConfig
  onReset?: () => void
}

const POPOVER_WIDTH = 248
const VIEWPORT_MARGIN = 8

function isFilterActive(filter?: ColumnFilterConfig): boolean {
  if (!filter) return false
  switch (filter.kind) {
    case 'options':
      return filter.selected.length > 0
    case 'text':
    case 'number':
    case 'month':
      return filter.value.trim().length > 0
    case 'dateRange':
      return filter.from.trim().length > 0 || filter.to.trim().length > 0
  }
}

/**
 * Tiêu đề cột bảng có icon filter nhỏ (2 trạng thái idle/active) mở popover sắp xếp & lọc qua Portal.
 */
export function ColumnHeader({
  label,
  columnKey,
  align = 'left',
  sortMode,
  sort = null,
  onSort,
  filter,
  onReset,
}: ColumnHeaderProps) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const popoverRef = useRef<HTMLDivElement>(null)
  const [position, setPosition] = useState<{ top: number; left: number }>({ top: 0, left: 0 })

  const activeDir: SortDir | null = sort && sort.key === columnKey ? sort.dir : null
  const filtered = isFilterActive(filter)
  const active = activeDir !== null || filtered
  const hasAnyControl = Boolean(sortMode && onSort) || Boolean(filter)

  useLayoutEffect(() => {
    if (!open || !triggerRef.current) return
    const rect = triggerRef.current.getBoundingClientRect()
    const width = Math.min(POPOVER_WIDTH, window.innerWidth - VIEWPORT_MARGIN * 2)
    let left = align === 'right' ? rect.right - width : rect.left
    left = Math.max(VIEWPORT_MARGIN, Math.min(left, window.innerWidth - width - VIEWPORT_MARGIN))
    const estimatedHeight = popoverRef.current?.offsetHeight ?? 260
    const spaceBelow = window.innerHeight - rect.bottom
    const top = spaceBelow < estimatedHeight && rect.top > estimatedHeight + 12
      ? Math.max(VIEWPORT_MARGIN, rect.top - estimatedHeight - 6)
      : rect.bottom + 6
    setPosition({ top, left })
  }, [open, align])

  useEffect(() => {
    if (!open) return
    function onPointerDown(event: MouseEvent) {
      const target = event.target as Node
      if (triggerRef.current?.contains(target) || popoverRef.current?.contains(target)) return
      setOpen(false)
    }
    function onKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false)
        triggerRef.current?.focus()
      }
    }
    function onResize() {
      setOpen(false)
    }
    document.addEventListener('mousedown', onPointerDown)
    document.addEventListener('keydown', onKeyDown)
    window.addEventListener('resize', onResize)
    return () => {
      document.removeEventListener('mousedown', onPointerDown)
      document.removeEventListener('keydown', onKeyDown)
      window.removeEventListener('resize', onResize)
    }
  }, [open])

  if (!hasAnyControl) {
    return (
      <th scope="col" className={align === 'right' ? 'bm-num' : undefined}>
        {label}
      </th>
    )
  }

  const toggleSort = (dir: SortDir) => {
    if (!onSort) return
    onSort(activeDir === dir ? null : { key: columnKey, dir })
  }

  const handleReset = () => {
    if (onReset) {
      onReset()
      return
    }
    if (activeDir && onSort) onSort(null)
    if (!filter) return
    switch (filter.kind) {
      case 'options':
        filter.onChange([])
        break
      case 'text':
      case 'number':
      case 'month':
        filter.onChange('')
        break
      case 'dateRange':
        filter.onChange('', '')
        break
    }
  }

  const labels: { asc: string; desc: string } | null = sortMode
    ? (() => {
        switch (sortMode) {
          case 'name':
            return { asc: t('table.sortNameAsc'), desc: t('table.sortNameDesc') }
          case 'date':
            return { asc: t('table.sortOldest'), desc: t('table.sortNewest') }
          case 'number':
            return { asc: t('table.sortSmallToLarge'), desc: t('table.sortLargeToSmall') }
          case 'priority':
            return { asc: t('table.sortNormalFirst'), desc: t('table.sortUrgentFirst') }
          case 'status':
            return { asc: t('table.sortStatusAsc'), desc: t('table.sortStatusDesc') }
          case 'text':
          default:
            return { asc: t('table.sortAsc'), desc: t('table.sortDesc') }
        }
      })()
    : null
  const sortOrder: readonly SortDir[] = sortMode === 'date' || sortMode === 'priority' ? ['desc', 'asc'] : ['asc', 'desc']

  return (
    <th scope="col" className={align === 'right' ? 'bm-num' : undefined}>
      <span className={`bm-th-filter${align === 'right' ? ' bm-th-filter--right' : ''}`}>
        <span>{label}</span>
        <button
          ref={triggerRef}
          type="button"
          className={`bm-th-filter__btn${active ? ' bm-th-filter__btn--active' : ''}`}
          aria-label={t('table.filterColumn', { column: label })}
          aria-expanded={open}
          aria-haspopup="dialog"
          onClick={() => setOpen((prev) => !prev)}
        >
          {active ? <FilterActiveIcon size={13} /> : <FilterIdleIcon size={13} />}
          {activeDir === 'asc' && <SortAscIcon size={11} />}
          {activeDir === 'desc' && <SortDescIcon size={11} />}
        </button>
      </span>

      {open &&
        createPortal(
          <div
            ref={popoverRef}
            className="bm-filter-popover"
            role="dialog"
            aria-label={t('table.filterColumn', { column: label })}
            style={{ top: position.top, left: position.left }}
          >
            {sortMode && onSort && labels && (
              <div className="bm-filter-popover__sort">
                {sortOrder.map((dir) => {
                  const selected = activeDir === dir
                  return (
                    <button
                      key={dir}
                      type="button"
                      className={`bm-filter-popover__sort-btn${selected ? ' bm-filter-popover__sort-btn--active' : ''}`}
                      aria-pressed={selected}
                      onClick={() => toggleSort(dir)}
                    >
                      {dir === 'asc' ? <SortAscIcon size={13} /> : <SortDescIcon size={13} />}
                      <span>{dir === 'asc' ? labels.asc : labels.desc}</span>
                    </button>
                  )
                })}
              </div>
            )}

            {sortMode && onSort && filter && <hr className="bm-filter-popover__divider" />}

            {filter && <FilterBody filter={filter} onClose={() => setOpen(false)} />}

            {active && (
              <div className="bm-filter-popover__footer">
                <button type="button" className="bm-filter-popover__reset" onClick={handleReset}>
                  {t('table.clearColumn')}
                </button>
              </div>
            )}
          </div>,
          document.body,
        )}
    </th>
  )
}

function FilterBody({ filter, onClose }: { filter: ColumnFilterConfig; onClose: () => void }) {
  const { t } = useTranslation()

  if (filter.kind === 'options') {
    if (filter.options.length === 0) {
      return <p className="bm-filter-popover__empty">{t('table.noOptions')}</p>
    }
    const toggle = (value: string) => {
      const exists = filter.selected.includes(value)
      filter.onChange(exists ? filter.selected.filter((item) => item !== value) : [...filter.selected, value])
    }
    return (
      <div className="bm-filter-popover__options">
        {filter.options.map((opt) => (
          <label key={opt.value} className="bm-filter-popover__option">
            <input type="checkbox" checked={filter.selected.includes(opt.value)} onChange={() => toggle(opt.value)} />
            <span>{opt.label}</span>
          </label>
        ))}
      </div>
    )
  }

  if (filter.kind === 'text' || filter.kind === 'number') {
    return (
      <DebouncedInputFilter
        value={filter.value}
        onChange={filter.onChange}
        inputMode={filter.kind === 'number' ? 'numeric' : filter.inputMode}
        onEnter={onClose}
      />
    )
  }

  if (filter.kind === 'month') {
    return <MonthGridPicker value={filter.value} onChange={filter.onChange} />
  }

  return (
    <div className="bm-filter-popover__range">
      <label className="bm-filter-popover__range-row">
        <span>{t('table.from')}</span>
        <input
          type="date"
          className="bm-filter-popover__input"
          value={filter.from}
          onChange={(e) => filter.onChange(e.target.value, filter.to)}
        />
      </label>
      <label className="bm-filter-popover__range-row">
        <span>{t('table.to')}</span>
        <input
          type="date"
          className="bm-filter-popover__input"
          value={filter.to}
          onChange={(e) => filter.onChange(filter.from, e.target.value)}
        />
      </label>
    </div>
  )
}

const MONTHS = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'] as const

function MonthGridPicker({ value, onChange }: { value: string; onChange: (next: string) => void }) {
  const [selectedYear, selectedMonth] = value ? value.split('-') : ['', '']
  const parsedYear = Number(selectedYear)
  const [year, setYear] = useState(() => (Number.isInteger(parsedYear) && parsedYear > 1900 ? parsedYear : new Date().getFullYear()))
  const [prevSelectedYear, setPrevSelectedYear] = useState(selectedYear)

  if (selectedYear !== prevSelectedYear) {
    setPrevSelectedYear(selectedYear)
    if (Number.isInteger(parsedYear) && parsedYear > 1900) {
      setYear(parsedYear)
    }
  }

  return (
    <div className="bm-month-picker">
      <div className="bm-month-picker__header">
        <button type="button" className="bm-month-picker__nav" onClick={() => setYear((y) => y - 1)} aria-label="‹">
          ‹
        </button>
        <span className="bm-month-picker__year bm-tabular">
          {selectedMonth && selectedYear ? `${selectedMonth}/${selectedYear}` : year}
        </span>
        <button type="button" className="bm-month-picker__nav" onClick={() => setYear((y) => y + 1)} aria-label="›">
          ›
        </button>
      </div>
      <div className="bm-month-picker__grid">
        {MONTHS.map((mm) => {
          const candidate = `${year}-${mm}`
          const active = value === candidate
          return (
            <button
              key={mm}
              type="button"
              className={`bm-month-picker__cell bm-tabular${active ? ' bm-month-picker__cell--active' : ''}`}
              aria-pressed={active}
              onClick={() => onChange(active ? '' : candidate)}
            >
              {mm}/{String(year).slice(-2)}
            </button>
          )
        })}
      </div>
    </div>
  )
}

function DebouncedInputFilter({
  value,
  onChange,
  inputMode,
  onEnter,
}: {
  value: string
  onChange: (next: string) => void
  inputMode?: 'text' | 'numeric'
  onEnter: () => void
}) {
  const { t } = useTranslation()
  const [draft, setDraft] = useState(value)
  const [prevValue, setPrevValue] = useState(value)
  const onChangeRef = useRef(onChange)

  // Đồng bộ khi prop value đổi từ bên ngoài (vd bấm Đặt lại hoặc xóa chip ở ActiveFilterBar).
  if (value !== prevValue) {
    setPrevValue(value)
    setDraft(value)
  }

  useEffect(() => {
    onChangeRef.current = onChange
  })

  useEffect(() => {
    if (draft === value) return
    const timer = window.setTimeout(() => onChangeRef.current(draft), 250)
    return () => window.clearTimeout(timer)
  }, [draft, value])

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    if (event.key === 'Enter') {
      event.preventDefault()
      onChangeRef.current(draft)
      onEnter()
    }
  }

  return (
    <div className="bm-filter-popover__search">
      <input
        type="text"
        className="bm-filter-popover__input"
        value={draft}
        inputMode={inputMode}
        placeholder={t('table.searchPlaceholder')}
        onChange={(e) => setDraft(e.target.value)}
        onKeyDown={onKeyDown}
        autoFocus
      />
      {draft && (
        <button
          type="button"
          className="bm-filter-popover__clear-input"
          aria-label={t('table.clearColumn')}
          onClick={() => {
            setDraft('')
            onChangeRef.current('')
          }}
        >
          <CloseTinyIcon size={12} />
        </button>
      )}
    </div>
  )
}
