import { requestJson } from './http'

export const assistantApi = {
  runtimeConfig() {
    return requestJson('/api/assistant/runtime-config')
  },
  listConversations() {
    return requestJson('/api/assistant/conversations')
  },
  getMessages(conversationId) {
    return requestJson(`/api/assistant/conversations/${encodeURIComponent(conversationId)}/messages`)
  },
  chat(conversationId, message) {
    const body = { message }
    if (conversationId) {
      body.conversationId = conversationId
    }
    return requestJson('/api/assistant/chat', { method: 'POST', body })
  },
  deleteConversation(conversationId) {
    return requestJson(`/api/assistant/conversations/${encodeURIComponent(conversationId)}`, {
      method: 'DELETE',
    })
  },
}
