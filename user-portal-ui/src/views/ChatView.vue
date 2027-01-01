<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import ChatMessage from '../components/ChatMessage.vue'
import SettingsDialog from '../components/SettingsDialog.vue'
import { assistantApi } from '../api/assistant'
import { useSessionStore } from '../stores/session'

const route = useRoute()
const router = useRouter()
const session = useSessionStore()

const conversations = ref([])
const messages = ref([])
const currentConversationId = ref(null)
const runtimeConfig = ref(null)

const draft = ref('')
const searchKeyword = ref('')
const error = ref('')
const busy = ref(false)
const messagesLoading = ref(false)
const conversationsLoading = ref(false)
const settingsOpen = ref(false)
const userMenuOpen = ref(false)
const sidebarOpen = ref(
  typeof window === 'undefined' ? true : window.matchMedia('(min-width: 861px)').matches,
)

const scrollRef = ref(null)
const textareaRef = ref(null)

const welcomeSuggestions = [
  'Spring Boot 的自动配置为什么能按需生效？',
  'MyBatis 的 ResultMap 更适合解决哪些映射问题？',
  'Redis 哨兵和集群在高可用与扩展性上有什么差异？',
]

const currentConversation = computed(
  () => conversations.value.find((item) => item.conversationId === currentConversationId.value) || null,
)

const currentTitle = computed(() => currentConversation.value?.title || '新对话')

const userInitial = computed(() =>
  (session.user?.displayName || session.user?.username || '?').trim().slice(0, 1).toUpperCase(),
)

const runtimeSummary = computed(() => {
  const config = runtimeConfig.value
  if (!config) {
    return '正在连接…'
  }
  const model = config.model?.modelId || '模型未加载'
  const source = { remote: '后台配置', cached: '缓存配置', local: '本地配置' }[config.source] || config.source
  return `关键词检索 · ${model}${source ? ` · ${source}` : ''}`
})

const groupedConversations = computed(() => {
  const keyword = searchKeyword.value.trim().toLowerCase()
  const filtered = conversations.value.filter((conversation) => {
    if (!keyword) {
      return true
    }
    return `${conversation.title || ''} ${conversation.lastPreview || ''}`.toLowerCase().includes(keyword)
  })

  const buckets = [
    { label: '今天', items: [] },
    { label: '近 7 天', items: [] },
    { label: '更早', items: [] },
  ]
  for (const conversation of filtered) {
    const dateText = conversation.updatedAt || conversation.lastMessageAt
    buckets[resolveGroupIndex(dateText)].items.push(conversation)
  }
  return buckets.filter((bucket) => bucket.items.length)
})

onMounted(async () => {
  document.addEventListener('pointerdown', onDocumentPointerDown)
  await Promise.all([loadRuntimeConfig(), initializeConversations()])
  await nextTick()
  scrollToBottom()
})

onBeforeUnmount(() => {
  document.removeEventListener('pointerdown', onDocumentPointerDown)
})

async function loadRuntimeConfig() {
  try {
    runtimeConfig.value = await assistantApi.runtimeConfig()
  } catch (exception) {
    if (!(await handleAuthError(exception))) {
      error.value = exception.message || '运行时配置加载失败'
    }
  }
}

async function initializeConversations() {
  conversationsLoading.value = true
  try {
    conversations.value = await assistantApi.listConversations()
    const desiredId = typeof route.query.c === 'string' ? route.query.c : null
    const target =
      conversations.value.find((conversation) => conversation.conversationId === desiredId) ||
      conversations.value[0]
    if (target) {
      await selectConversation(target.conversationId)
    }
  } catch (exception) {
    if (!(await handleAuthError(exception))) {
      error.value = exception.message || '会话列表加载失败'
    }
  } finally {
    conversationsLoading.value = false
  }
}

async function refreshConversationList() {
  conversations.value = await assistantApi.listConversations()
}

async function selectConversation(conversationId) {
  if (!conversationId || busy.value) {
    return
  }
  if (currentConversationId.value === conversationId && messages.value.length) {
    return
  }
  currentConversationId.value = conversationId
  error.value = ''
  messagesLoading.value = true
  try {
    const response = await assistantApi.getMessages(conversationId)
    messages.value = Array.isArray(response.messages) ? response.messages : []
    if (route.query.c !== conversationId) {
      await router.replace({ query: { ...route.query, c: conversationId } })
    }
  } catch (exception) {
    if (!(await handleAuthError(exception))) {
      error.value = exception.message || '消息加载失败'
    }
  } finally {
    messagesLoading.value = false
    await nextTick()
    scrollToBottom()
  }
  if (window.matchMedia('(max-width: 860px)').matches) {
    sidebarOpen.value = false
  }
}

async function startNewChat() {
  if (busy.value) {
    return
  }
  currentConversationId.value = null
  messages.value = []
  error.value = ''
  draft.value = ''
  if (route.query.c) {
    await router.replace({ query: { ...route.query, c: undefined } })
  }
  if (window.matchMedia('(max-width: 860px)').matches) {
    sidebarOpen.value = false
  }
  await nextTick()
  textareaRef.value?.focus()
}

async function deleteCurrentConversation() {
  const conversationId = currentConversationId.value
  if (!conversationId || busy.value) {
    return
  }
  if (!window.confirm('删除当前会话？会话和其中的消息将从列表中移除。')) {
    return
  }
  try {
    await assistantApi.deleteConversation(conversationId)
    currentConversationId.value = null
    messages.value = []
    await refreshConversationList()
    if (conversations.value.length) {
      await selectConversation(conversations.value[0].conversationId)
    } else if (route.query.c) {
      await router.replace({ query: { ...route.query, c: undefined } })
    }
  } catch (exception) {
    if (!(await handleAuthError(exception))) {
      error.value = exception.message || '删除会话失败'
    }
  }
}

async function submit() {
  const question = draft.value.trim()
  if (!question || busy.value) {
    return
  }
  busy.value = true
  error.value = ''
  draft.value = ''
  resetComposerHeight()

  const optimisticId = `local-${Date.now()}`
  messages.value = [
    ...messages.value,
    {
      messageId: optimisticId,
      role: 'user',
      content: question,
      status: 'SUCCESS',
      createdAt: new Date().toISOString(),
    },
  ]
  await nextTick()
  scrollToBottom()

  try {
    const response = await assistantApi.chat(currentConversationId.value, question)
    currentConversationId.value = response.conversationId
    if (response.status === 'FAILED') {
      error.value = response.error?.message || '回答生成失败，请稍后重试。'
    }
    const [listResponse, messagesResponse] = await Promise.all([
      assistantApi.listConversations(),
      assistantApi.getMessages(response.conversationId),
    ])
    conversations.value = listResponse
    messages.value = Array.isArray(messagesResponse.messages) ? messagesResponse.messages : []
    await router.replace({ query: { ...route.query, c: response.conversationId } })
  } catch (exception) {
    if (await handleAuthError(exception)) {
      return
    }
    messages.value = messages.value.filter((message) => message.messageId !== optimisticId)
    draft.value = question
    error.value = exception.message || '发送失败，请稍后重试。'
  } finally {
    busy.value = false
    await nextTick()
    scrollToBottom()
    resizeComposer()
  }
}

function useSuggestion(text) {
  draft.value = text
  nextTick(() => {
    resizeComposer()
    textareaRef.value?.focus()
  })
}

function onComposerKeydown(event) {
  if (event.key === 'Enter' && !event.shiftKey && !event.isComposing) {
    event.preventDefault()
    submit()
  }
}

function resizeComposer() {
  const textarea = textareaRef.value
  if (!textarea) {
    return
  }
  textarea.style.height = 'auto'
  textarea.style.height = `${Math.min(textarea.scrollHeight, 160)}px`
}

function resetComposerHeight() {
  if (textareaRef.value) {
    textareaRef.value.style.height = 'auto'
  }
}

function scrollToBottom() {
  if (scrollRef.value) {
    scrollRef.value.scrollTop = scrollRef.value.scrollHeight
  }
}

function resolveGroupIndex(dateText) {
  if (!dateText) {
    return 2
  }
  const date = new Date(dateText)
  if (Number.isNaN(date.getTime())) {
    return 2
  }
  const now = new Date()
  const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate())
  const startOfDate = new Date(date.getFullYear(), date.getMonth(), date.getDate())
  const diffDays = Math.round((startOfToday.getTime() - startOfDate.getTime()) / 86400000)
  if (diffDays <= 0) {
    return 0
  }
  return diffDays <= 6 ? 1 : 2
}

function openSettings() {
  userMenuOpen.value = false
  settingsOpen.value = true
}

async function logout() {
  userMenuOpen.value = false
  settingsOpen.value = false
  try {
    await session.logout()
  } finally {
    await router.replace('/login')
  }
}

function onDocumentPointerDown(event) {
  if (userMenuOpen.value && !event.target.closest?.('.user-area')) {
    userMenuOpen.value = false
  }
}

async function handleAuthError(exception) {
  if (exception?.status === 401 || exception?.code === 'SESSION_EXPIRED') {
    await session.logout().catch(() => {})
    await router.replace('/login')
    return true
  }
  return false
}
</script>

<template>
  <div class="chat-shell">
    <aside class="chat-sidebar" :class="{ 'is-open': sidebarOpen }">
      <div class="sidebar-brand">
        <span class="brand-mark"><AppIcon name="spark" :size="18" /></span>
        <span>JavaKQA</span>
      </div>

      <button type="button" class="new-chat-button" @click="startNewChat">
        <AppIcon name="plus" :size="18" />
        新对话
      </button>

      <label class="sidebar-search">
        <AppIcon name="search" :size="16" />
        <input v-model="searchKeyword" type="search" placeholder="搜索历史对话" aria-label="搜索历史对话" />
      </label>

      <div class="conversation-list" aria-label="历史对话">
        <p v-if="conversationsLoading" class="sidebar-empty">正在加载会话…</p>
        <p v-else-if="!groupedConversations.length" class="sidebar-empty">
          {{ searchKeyword ? '没有匹配的会话' : '还没有历史对话' }}
        </p>
        <template v-for="group in groupedConversations" :key="group.label">
          <p class="conversation-group-label">{{ group.label }}</p>
          <button
            v-for="conversation in group.items"
            :key="conversation.conversationId"
            type="button"
            class="conversation-item"
            :class="{ 'is-active': conversation.conversationId === currentConversationId }"
            :title="conversation.title"
            @click="selectConversation(conversation.conversationId)"
          >
            <span class="conversation-title">{{ conversation.title || '新对话' }}</span>
            <span class="conversation-preview">{{ conversation.lastPreview || '等待你的第一条问题' }}</span>
          </button>
        </template>
      </div>

      <div class="sidebar-footer">
        <div class="user-area">
          <button type="button" class="user-button" aria-haspopup="menu" @click="userMenuOpen = !userMenuOpen">
            <span class="user-avatar">{{ userInitial }}</span>
            <span class="user-info">
              <strong>{{ session.user?.displayName || session.user?.username }}</strong>
              <small>演示账号</small>
            </span>
            <AppIcon name="chevron-down" :size="16" />
          </button>
          <div v-if="userMenuOpen" class="user-menu" role="menu">
            <button type="button" role="menuitem" @click="openSettings">
              <AppIcon name="settings" :size="17" />
              设置
            </button>
            <button type="button" role="menuitem" class="is-danger" @click="logout">
              <AppIcon name="logout" :size="17" />
              退出登录
            </button>
          </div>
        </div>
      </div>
    </aside>

    <div v-if="sidebarOpen" class="sidebar-scrim" @click="sidebarOpen = false"></div>

    <main class="chat-main">
      <header class="chat-header">
        <button
          type="button"
          class="icon-button mobile-only"
          aria-label="打开历史对话"
          @click="sidebarOpen = true"
        >
          <AppIcon name="menu" :size="20" />
        </button>
        <div class="chat-heading">
          <h1>{{ currentTitle }}</h1>
          <p>{{ runtimeSummary }}</p>
        </div>
        <button
          v-if="currentConversationId"
          type="button"
          class="icon-button"
          title="删除当前会话"
          aria-label="删除当前会话"
          :disabled="busy"
          @click="deleteCurrentConversation"
        >
          <AppIcon name="trash" :size="18" />
        </button>
      </header>

      <section ref="scrollRef" class="chat-scroll">
        <div v-if="messagesLoading" class="chat-loading">正在加载消息…</div>

        <div v-else-if="!messages.length" class="welcome">
          <div class="welcome-mark"><AppIcon name="spark" :size="28" /></div>
          <h2>有什么可以帮你？</h2>
          <p>基于 Java 后端官方文档，带引用地回答你的问题。</p>
          <div class="suggestion-grid">
            <button
              v-for="suggestion in welcomeSuggestions"
              :key="suggestion"
              type="button"
              class="suggestion-card"
              @click="useSuggestion(suggestion)"
            >
              {{ suggestion }}
            </button>
          </div>
        </div>

        <div v-else class="message-list">
          <ChatMessage
            v-for="message in messages"
            :key="message.messageId"
            :message="message"
            @suggest="useSuggestion"
          />
          <div v-if="busy" class="thinking-row">
            <span class="thinking-dot"></span><span class="thinking-dot"></span><span class="thinking-dot"></span>
            <span>正在生成回答…</span>
          </div>
        </div>
      </section>

      <footer class="composer-area">
        <div class="composer-inner">
          <div v-if="error" class="composer-error" role="alert">
            <span>{{ error }}</span>
            <button type="button" aria-label="关闭错误提示" @click="error = ''">
              <AppIcon name="close" :size="15" />
            </button>
          </div>
          <form class="composer-form" @submit.prevent="submit">
            <textarea
              ref="textareaRef"
              v-model="draft"
              rows="1"
              placeholder="给 JavaKQA 发送消息…"
              aria-label="你的问题"
              :disabled="busy"
              @input="resizeComposer"
              @keydown="onComposerKeydown"
            ></textarea>
            <button
              type="submit"
              class="send-button"
              :disabled="!draft.trim() || busy"
              aria-label="发送"
              title="发送"
            >
              <AppIcon name="send" :size="18" />
            </button>
          </form>
          <p class="composer-hint">Enter 发送 · Shift + Enter 换行 · 回答可能不准确，请以引用原文为准</p>
        </div>
      </footer>
    </main>

    <SettingsDialog
      v-if="settingsOpen"
      :runtime-config="runtimeConfig"
      @close="settingsOpen = false"
      @logout="logout"
    />
  </div>
</template>
