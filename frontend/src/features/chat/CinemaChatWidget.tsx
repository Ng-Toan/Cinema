import { type FormEvent, type KeyboardEvent, type ReactNode, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { ArrowUpRight, MessageCircle, RotateCcw, SendHorizontal, X } from 'lucide-react'
import {
  type ChatLink,
  type ChatMessage,
  fetchChatCapability,
  isSafeInternalLink,
  sendChatMessage,
} from './chatApi'
import './cinema-chat.css'

const STORAGE_KEY = 'cinema.assistant.history.v1'
const MAX_STORED_MESSAGES = 16
const MAX_SENT_HISTORY = 8
const MAX_MESSAGE_LENGTH = 500
const CHAT_UI_ALLOWED = (import.meta.env.VITE_CINEMA_CHAT_ENABLED ?? 'true') !== 'false'

let messageSequence = 0

function createMessageId(prefix: 'u' | 'a'): string {
  messageSequence += 1
  return `${prefix}-${Date.now().toString(36)}-${messageSequence}`
}

const INITIAL_SUGGESTIONS = [
  'Phim đang chiếu hôm nay có gì?',
  'Phim sắp chiếu nổi bật',
  'Giá vé và thực đơn bắp nước',
  'Chính sách hủy vé như thế nào?',
]

function loadStoredMessages(): ChatMessage[] {
  try {
    const raw = window.sessionStorage.getItem(STORAGE_KEY)
    if (!raw) return []
    const parsed: unknown = JSON.parse(raw)
    if (!Array.isArray(parsed)) return []
    return parsed
      .filter((item): item is ChatMessage => {
        if (!item || typeof item !== 'object') return false
        const candidate = item as Partial<ChatMessage>
        return (
          typeof candidate.id === 'string'
          && (candidate.role === 'user' || candidate.role === 'assistant')
          && typeof candidate.text === 'string'
          && candidate.text.trim().length > 0
        )
      })
      .map(item => ({
        id: item.id,
        role: item.role,
        text: item.text,
        links: Array.isArray(item.links)
          ? item.links.filter((link): link is ChatLink => !!link && typeof link.label === 'string' && isSafeInternalLink(link.to))
          : undefined,
      }))
      .slice(-MAX_STORED_MESSAGES)
  } catch {
    return []
  }
}

function saveStoredMessages(messages: ChatMessage[]) {
  try {
    if (messages.length === 0) {
      window.sessionStorage.removeItem(STORAGE_KEY)
    } else {
      window.sessionStorage.setItem(STORAGE_KEY, JSON.stringify(messages.slice(-MAX_STORED_MESSAGES)))
    }
  } catch {
    // Storage may be disabled in strict browser privacy modes; keep state in memory.
  }
}

function renderInlineSafe(line: string): ReactNode[] {
  const parts = line.split(/(\*\*[^*\n]{1,120}\*\*)/g)
  return parts.map((segment, index) => {
    if (segment.startsWith('**') && segment.endsWith('**') && segment.length > 4) {
      return <strong key={index}>{segment.slice(2, -2)}</strong>
    }
    return segment
  })
}

function SafeMessageText({ text }: { text: string }) {
  const lines = text.split(/\r?\n/)
  return (
    <div className="cinema-chat-text">
      {lines.map((line, index) => {
        const trimmed = line.trim()
        if (!trimmed) return <div className="cinema-chat-spacer" key={index} aria-hidden="true" />
        if (trimmed.startsWith('- ') || trimmed.startsWith('* ') || trimmed.startsWith('• ')) {
          return (
            <p className="cinema-chat-bullet" key={index}>
              <span aria-hidden="true">•</span>
              <span>{renderInlineSafe(trimmed.slice(2).trim())}</span>
            </p>
          )
        }
        return <p key={index}>{renderInlineSafe(trimmed)}</p>
      })}
    </div>
  )
}

export function CinemaChatWidget() {
  const [enabled, setEnabled] = useState(false)
  const [open, setOpen] = useState(false)
  const [messages, setMessages] = useState<ChatMessage[]>(() => loadStoredMessages())
  const [suggestions, setSuggestions] = useState<string[]>(INITIAL_SUGGESTIONS)
  const [input, setInput] = useState('')
  const [pending, setPending] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const launcherRef = useRef<HTMLButtonElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const listRef = useRef<HTMLDivElement>(null)

  useEffect(() => {
    if (!CHAT_UI_ALLOWED) return
    let active = true
    void fetchChatCapability().then(isAvailable => {
      if (active) setEnabled(isAvailable)
    })
    return () => { active = false }
  }, [])

  useEffect(() => {
    saveStoredMessages(messages)
  }, [messages])

  useEffect(() => {
    if (!open) return
    const frame = window.requestAnimationFrame(() => {
      if (listRef.current) {
        listRef.current.scrollTop = listRef.current.scrollHeight
      }
    })
    return () => window.cancelAnimationFrame(frame)
  }, [open, messages, pending])

  useEffect(() => {
    if (!open) return
    inputRef.current?.focus()
    function onKeyDown(event: globalThis.KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false)
        launcherRef.current?.focus()
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [open])

  if (!enabled) return null

  async function submitQuestion(rawQuestion: string) {
    const question = rawQuestion.trim()
    if (!question || pending) return
    if (question.length > MAX_MESSAGE_LENGTH) {
      setError(`Câu hỏi tối đa ${MAX_MESSAGE_LENGTH} ký tự.`)
      return
    }

    const historyPayload = messages.slice(-MAX_SENT_HISTORY).map(item => ({
      role: item.role,
      text: item.text,
    }))
    const userMessage: ChatMessage = {
      id: createMessageId('u'),
      role: 'user',
      text: question,
    }

    setError(null)
    setInput('')
    setMessages(prev => [...prev, userMessage].slice(-MAX_STORED_MESSAGES))
    setPending(true)

    try {
      const reply = await sendChatMessage(question, historyPayload)
      const botMessage: ChatMessage = {
        id: createMessageId('a'),
        role: 'assistant',
        text: reply.reply,
        links: reply.links.length > 0 ? reply.links : undefined,
      }
      setMessages(prev => [...prev, botMessage].slice(-MAX_STORED_MESSAGES))
      if (reply.suggestions.length > 0) {
        setSuggestions(reply.suggestions)
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Chưa thể nhận phản hồi lúc này.')
    } finally {
      setPending(false)
    }
  }

  function handleFormSubmit(event: FormEvent) {
    event.preventDefault()
    void submitQuestion(input)
  }

  function handleKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      void submitQuestion(input)
    }
  }

  function handleReset() {
    if (pending) return
    setMessages([])
    setSuggestions(INITIAL_SUGGESTIONS)
    setError(null)
    setInput('')
    inputRef.current?.focus()
  }

  function handleLinkClick() {
    if (window.innerWidth <= 640) {
      setOpen(false)
    }
  }

  return (
    <div className="cinema-chat-root">
      {open && (
        <section className="cinema-chat-panel" role="dialog" aria-label="Trợ lý Cinema">
          <div className="cinema-chat-header">
            <div className="cinema-chat-brand">
              <img src="/brand/cinema-favicon.png" alt="" width={34} height={34} aria-hidden="true" />
              <div>
                <h2>Trợ lý Cinema</h2>
                <p>Phim, lịch chiếu, giá vé &amp; bắp nước</p>
              </div>
            </div>
            <div className="cinema-chat-header-actions">
              <button
                type="button"
                className="cinema-chat-icon-btn"
                onClick={handleReset}
                disabled={pending || messages.length === 0}
                aria-label="Cuộc trò chuyện mới"
                title="Cuộc trò chuyện mới"
              >
                <RotateCcw size={16} aria-hidden="true" />
              </button>
              <button
                type="button"
                className="cinema-chat-icon-btn"
                onClick={() => {
                  setOpen(false)
                  launcherRef.current?.focus()
                }}
                aria-label="Đóng trợ lý Cinema"
                title="Đóng"
              >
                <X size={18} aria-hidden="true" />
              </button>
            </div>
          </div>

          <div ref={listRef} className="cinema-chat-messages" aria-live="polite">
            <div className="cinema-chat-bubble cinema-chat-bubble--assistant">
              <SafeMessageText text="Xin chào! Mình là trợ lý của rạp Cinema. Bạn cần xem phim đang chiếu, phim sắp chiếu, lịch chiếu, giá vé hay thực đơn bắp nước hôm nay?" />
            </div>

            {messages.length === 0 && (
              <div className="cinema-chat-suggestions" aria-label="Câu hỏi gợi ý">
                {suggestions.map(item => (
                  <button
                    key={item}
                    type="button"
                    className="cinema-chat-chip"
                    onClick={() => void submitQuestion(item)}
                    disabled={pending}
                  >
                    {item}
                  </button>
                ))}
              </div>
            )}

            {messages.map(item => (
              <div
                key={item.id}
                className={`cinema-chat-bubble cinema-chat-bubble--${item.role}`}
              >
                <SafeMessageText text={item.text} />
                {item.links && item.links.length > 0 && (
                  <div className="cinema-chat-links">
                    {item.links.map(link => (
                      <Link
                        key={link.to}
                        to={link.to}
                        className="cinema-chat-link"
                        onClick={handleLinkClick}
                      >
                        <span>{link.label}</span>
                        <ArrowUpRight size={13} aria-hidden="true" />
                      </Link>
                    ))}
                  </div>
                )}
              </div>
            ))}

            {pending && (
              <div className="cinema-chat-bubble cinema-chat-bubble--assistant cinema-chat-typing" role="status">
                Đang tra cứu thông tin rạp…
              </div>
            )}
          </div>

          {error && (
            <p className="cinema-chat-error" role="alert">
              {error}
            </p>
          )}

          <form className="cinema-chat-composer" onSubmit={handleFormSubmit}>
            <label className="cinema-chat-sr-only" htmlFor="cinema-chat-input">
              Nhập câu hỏi cho trợ lý Cinema
            </label>
            <textarea
              ref={inputRef}
              id="cinema-chat-input"
              rows={1}
              maxLength={MAX_MESSAGE_LENGTH}
              value={input}
              onChange={event => {
                setInput(event.target.value)
                if (error) setError(null)
              }}
              onKeyDown={handleKeyDown}
              placeholder="Hỏi về phim, lịch chiếu, giá vé..."
              disabled={pending}
            />
            <button
              type="submit"
              className="cinema-chat-send"
              disabled={pending || !input.trim()}
              aria-label="Gửi câu hỏi"
            >
              <SendHorizontal size={17} aria-hidden="true" />
            </button>
          </form>
          {input.length >= 420 && (
            <div className="cinema-chat-counter" aria-live="off">
              {input.length}/{MAX_MESSAGE_LENGTH}
            </div>
          )}
        </section>
      )}

      <button
        ref={launcherRef}
        type="button"
        className={`cinema-chat-launcher${open ? ' is-open' : ''}`}
        aria-expanded={open}
        aria-label={open ? 'Thu gọn trợ lý Cinema' : 'Mở trợ lý Cinema'}
        onClick={() => setOpen(value => !value)}
      >
        {open ? <X size={20} aria-hidden="true" /> : <MessageCircle size={20} aria-hidden="true" />}
        <span>{open ? 'Đóng' : 'Hỏi Cinema'}</span>
      </button>
    </div>
  )
}
