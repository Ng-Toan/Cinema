import axios from 'axios'

export type ChatRole = 'user' | 'assistant'

export type ChatLink = {
  label: string
  to: string
}

export type ChatMessage = {
  id: string
  role: ChatRole
  text: string
  links?: ChatLink[]
}

export type ChatReply = {
  reply: string
  links: ChatLink[]
  suggestions: string[]
}

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  withCredentials: true,
  timeout: 20000,
})

const SAFE_INTERNAL_PATH = /^(\/#films|\/movies\/[1-9][0-9]{0,18}|\/showtimes(\?date=[0-9]{4}-[0-9]{2}-[0-9]{2})?|\/news|\/info\/(about|guide|policies|contact))$/

export function isSafeInternalLink(to: string): boolean {
  return typeof to === 'string' && SAFE_INTERNAL_PATH.test(to)
}

export async function fetchChatCapability(): Promise<boolean> {
  try {
    const response = await http.get<{ enabled?: boolean }>('/api/chat/capability', { timeout: 6000 })
    return response.data?.enabled === true
  } catch {
    return false
  }
}

export async function sendChatMessage(
  message: string,
  history: Array<{ role: ChatRole; text: string }>,
): Promise<ChatReply> {
  try {
    const csrfResponse = await http.get<{ token?: string; headerName?: string }>('/api/auth/csrf', { timeout: 6000 })
    const token = csrfResponse.data?.token
    const headerName = csrfResponse.data?.headerName || 'X-XSRF-TOKEN'
    if (!token) {
      throw new Error('Không khởi tạo được phiên bảo mật cho cuộc trò chuyện. Vui lòng thử lại.')
    }
    const response = await http.post<ChatReply>(
      '/api/chat',
      { message, history },
      { headers: { [headerName]: token } },
    )
    const data = response.data
    const safeLinks = Array.isArray(data?.links)
      ? data.links.filter(item => item && typeof item.label === 'string' && isSafeInternalLink(item.to))
      : []
    const suggestions = Array.isArray(data?.suggestions)
      ? data.suggestions.filter((item): item is string => typeof item === 'string' && item.trim().length > 0).slice(0, 4)
      : []
    return {
      reply: typeof data?.reply === 'string' ? data.reply : '',
      links: safeLinks,
      suggestions,
    }
  } catch (error) {
    if (axios.isAxiosError(error)) {
      const serverMessage = (error.response?.data as { message?: string } | undefined)?.message
      if (typeof serverMessage === 'string' && serverMessage.trim().length > 0) {
        throw new Error(serverMessage, { cause: error })
      }
      if (error.response?.status === 429) {
        throw new Error('Bạn gửi hơi nhiều câu hỏi liên tiếp. Vui lòng đợi một lát rồi thử lại.', { cause: error })
      }
      if (error.response?.status === 403) {
        throw new Error('Phiên bảo mật vừa hết hạn. Bạn vui lòng bấm gửi lại.', { cause: error })
      }
      throw new Error('Trợ lý Cinema tạm thời chưa kết nối được. Bạn vui lòng thử lại sau ít giây.', { cause: error })
    }
    throw error instanceof Error ? error : new Error('Chưa thể gửi câu hỏi lúc này.', { cause: error })
  }
}
