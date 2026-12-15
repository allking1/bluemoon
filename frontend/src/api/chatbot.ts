// Contract: docs/api/chatbot.md (BM-022).
import { apiRequest } from './client'

export type ChatRole = 'USER' | 'ASSISTANT'

export type ChatHistoryItem = {
  role: ChatRole
  content: string
}

export type ChatAskRequest = {
  message: string
  history: ChatHistoryItem[]
}

export type ChatAskResponse = {
  answer: string
  model: string
  answeredAt: string
}

export const CHAT_MAX_MESSAGE_LENGTH = 1000
export const CHAT_MAX_HISTORY_ITEMS = 6
export const CHAT_MAX_HISTORY_CONTENT_LENGTH = 1500

export const askChatbot = (body: ChatAskRequest) =>
  apiRequest<ChatAskResponse>('/chatbot/ask', { method: 'POST', json: body })
