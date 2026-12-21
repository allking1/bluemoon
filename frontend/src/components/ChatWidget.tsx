import { useEffect, useId, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { useTranslation } from 'react-i18next'
import {
  askChatbot,
  CHAT_MAX_HISTORY_CONTENT_LENGTH,
  CHAT_MAX_HISTORY_ITEMS,
  CHAT_MAX_MESSAGE_LENGTH,
  type ChatHistoryItem,
  type ChatRole,
} from '../api/chatbot'
import type { PlainKey } from '../i18n/keys'
import { errorMessage } from '../lib/errors'
import { formatDateTime } from '../lib/format'
import { Alert } from './Alert'
import { AlertIcon, ChatIcon, CollapseIcon, ExpandIcon, MoonIcon, RefreshIcon, SantaHatIcon } from './icons'

type ChatMessage = {
  id: number
  role: ChatRole
  content: string
  timestamp?: string
}

const SUGGESTION_KEYS: readonly PlainKey[] = [
  'chatbot.suggestionBilling',
  'chatbot.suggestionHead',
  'chatbot.suggestionCloseHousehold',
]

function toRequestHistory(messages: readonly ChatMessage[]): ChatHistoryItem[] {
  return messages.slice(-CHAT_MAX_HISTORY_ITEMS).map((item) => ({
    role: item.role,
    content: item.content.slice(0, CHAT_MAX_HISTORY_CONTENT_LENGTH),
  }))
}

/**
 * Nút chat nổi ở góc dưới phải cho tài khoản ACTIVE (BM-022).
 * Không dùng dangerouslySetInnerHTML; khóa gửi trong khi chờ phản hồi để tiết kiệm quota Gemini Free Tier.
 */
export function ChatWidget() {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [expanded, setExpanded] = useState(false)
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [draft, setDraft] = useState('')
  const [fieldError, setFieldError] = useState<string | null>(null)
  const [apiError, setApiError] = useState<unknown>(null)
  const [sending, setSending] = useState(false)

  const panelId = useId()
  const titleId = useId()
  const inputId = useId()
  const nextId = useRef(1)
  const launcherRef = useRef<HTMLButtonElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const listEndRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (open) inputRef.current?.focus()
  }, [open])

  useEffect(() => {
    if (open) listEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' })
  }, [open, messages, sending])

  async function sendQuestion(rawText: string) {
    const trimmed = rawText.trim()
    if (!trimmed) {
      setFieldError(t('validation.required'))
      return
    }
    if (trimmed.length > CHAT_MAX_MESSAGE_LENGTH) {
      setFieldError(t('chatbot.tooLong', { max: CHAT_MAX_MESSAGE_LENGTH }))
      return
    }
    if (sending) return

    const history = toRequestHistory(messages)
    const userMessage: ChatMessage = { id: nextId.current++, role: 'USER', content: trimmed }

    setFieldError(null)
    setApiError(null)
    setDraft('')
    setMessages((current) => [...current, userMessage])
    setSending(true)

    try {
      const response = await askChatbot({ message: trimmed, history })
      const assistantMessage: ChatMessage = {
        id: nextId.current++,
        role: 'ASSISTANT',
        content: response.answer,
        timestamp: response.answeredAt,
      }
      setMessages((current) => [...current, assistantMessage])
    } catch (failure) {
      // Giữ lại câu hỏi vào ô nhập nếu gửi thất bại để người dùng thử lại mà không phải gõ lại.
      setMessages((current) => current.filter((item) => item.id !== userMessage.id))
      setDraft(trimmed)
      setApiError(failure)
    } finally {
      setSending(false)
      inputRef.current?.focus()
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void sendQuestion(draft)
  }

  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      void sendQuestion(draft)
    }
  }

  function handleClear() {
    if (sending) return
    setMessages([])
    setApiError(null)
    setFieldError(null)
    inputRef.current?.focus()
  }

  function closePanel() {
    setOpen(false)
    launcherRef.current?.focus()
  }

  function handlePanelKeyDown(event: KeyboardEvent<HTMLElement>) {
    if (event.key === 'Escape') {
      event.stopPropagation()
      closePanel()
    }
  }

  return (
    <div className="bm-chat">
      {open && (
        <section
          id={panelId}
          className={`bm-chat__panel bm-card${expanded ? ' bm-chat__panel--expanded' : ''}`}
          role="region"
          aria-labelledby={titleId}
          onKeyDown={handlePanelKeyDown}
        >
          <header className="bm-chat__header">
            <div className="bm-chat__brand">
              <span className="bm-chat__logo" aria-hidden="true">
                <MoonIcon size={16} />
                <SantaHatIcon className="bm-brand__hat bm-brand__hat--sm" />
              </span>
              <h2 id={titleId} className="bm-chat__title">
                {t('chatbot.title')}
              </h2>
            </div>
            <div className="bm-chat__header-actions">
              <button
                type="button"
                className="bm-icon-btn"
                aria-label={t('chatbot.clear')}
                title={t('chatbot.clear')}
                onClick={handleClear}
                disabled={sending || messages.length === 0}
              >
                <RefreshIcon />
              </button>
              <button
                type="button"
                className="bm-icon-btn"
                aria-label={expanded ? t('chatbot.collapseLabel') : t('chatbot.expandLabel')}
                title={expanded ? t('chatbot.collapseLabel') : t('chatbot.expandLabel')}
                aria-pressed={expanded}
                onClick={() => setExpanded((current) => !current)}
              >
                {expanded ? <CollapseIcon /> : <ExpandIcon />}
              </button>
              <button type="button" className="bm-icon-btn" aria-label={t('chatbot.closeLabel')} title={t('chatbot.closeLabel')} onClick={closePanel}>
                <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" aria-hidden="true">
                  <path d="M6 6l12 12M18 6L6 18" />
                </svg>
              </button>
            </div>
          </header>

          <div className="bm-chat__messages" role="log" aria-live="polite">
            <div className="bm-chat__welcome">
              <p>{t('chatbot.welcome')}</p>
            </div>

            {messages.length === 0 && (
              <div className="bm-chat__suggestions" aria-label={t('chatbot.suggestionsLabel')}>
                {SUGGESTION_KEYS.map((key) => {
                  const text = t(key)
                  return (
                    <button
                      key={key}
                      type="button"
                      className="bm-chat__suggestion"
                      disabled={sending}
                      onClick={() => void sendQuestion(text)}
                    >
                      {text}
                    </button>
                  )
                })}
              </div>
            )}

            {messages.map((message) => (
              <article
                key={message.id}
                className={`bm-chat__bubble bm-chat__bubble--${message.role === 'USER' ? 'user' : 'assistant'}`}
              >
                <div className="bm-chat__meta">
                  <span>{message.role === 'USER' ? t('chatbot.userLabel') : t('chatbot.assistantLabel')}</span>
                  {message.timestamp && <span className="bm-tabular">{formatDateTime(message.timestamp)}</span>}
                </div>
                <p className="bm-chat__text">{message.content}</p>
              </article>
            ))}

            {sending && (
              <div className="bm-chat__bubble bm-chat__bubble--assistant" role="status">
                <p className="bm-muted">{t('chatbot.thinking')}</p>
              </div>
            )}
            <div ref={listEndRef} />
          </div>

          <form className="bm-chat__form" onSubmit={handleSubmit} noValidate>
            {apiError !== null && <Alert tone="danger">{errorMessage(apiError)}</Alert>}
            <label htmlFor={inputId} className="sr-only">
              {t('chatbot.inputLabel')}
            </label>
            <textarea
              ref={inputRef}
              id={inputId}
              className="bm-input bm-chat__input"
              rows={2}
              value={draft}
              onChange={(event) => {
                setDraft(event.target.value)
                if (fieldError) setFieldError(null)
              }}
              onKeyDown={handleKeyDown}
              placeholder={t('chatbot.inputPlaceholder')}
              aria-invalid={fieldError ? true : undefined}
              disabled={sending}
            />
            {fieldError && (
              <div className="bm-field-error" role="alert">
                <AlertIcon />
                <span>{fieldError}</span>
              </div>
            )}
            <div className="bm-chat__footer">
              <span className="bm-hint bm-chat__disclaimer">{t('chatbot.aiAccuracyNotice')}</span>
              <button type="submit" className="bm-btn bm-btn--primary bm-btn--small" disabled={sending || !draft.trim()}>
                {sending ? t('chatbot.sending') : t('chatbot.send')}
              </button>
            </div>
          </form>
        </section>
      )}

      <button
        ref={launcherRef}
        type="button"
        className="bm-btn bm-btn--primary bm-chat__launcher"
        aria-expanded={open}
        aria-controls={panelId}
        onClick={() => setOpen((current) => !current)}
      >
        <ChatIcon />
        <span>{t('chatbot.openButton')}</span>
      </button>
    </div>
  )
}
