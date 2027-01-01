<script setup>
import { computed } from 'vue'
import AppIcon from './AppIcon.vue'
import { renderMarkdown } from '../utils/markdown'

const props = defineProps({
  message: { type: Object, required: true },
})

defineEmits(['suggest'])

const isUser = computed(() => props.message.role === 'user')
const citations = computed(() => (Array.isArray(props.message.citations) ? props.message.citations : []))
const suggestions = computed(() =>
  Array.isArray(props.message.followUpSuggestions) ? props.message.followUpSuggestions : [],
)
const isFailed = computed(() => props.message.status === 'FAILED')
const hasLatency = computed(() => typeof props.message.latencyMs === 'number')
const renderedContent = computed(() => renderMarkdown(props.message.content))
const showNoCitationNote = computed(
  () =>
    !citations.value.length &&
    !isFailed.value &&
    Boolean(props.message.answerMode) &&
    props.message.answerMode !== 'refused' &&
    !String(props.message.content || '').includes('未引用知识库'),
)

const modeLabel = computed(() => {
  switch (props.message.answerMode) {
    case 'grounded':
      return '文档回答'
    case 'hybrid':
      return '混合回答'
    case 'general':
      return '通用回答'
    case 'refused':
      return '领域外拒答'
    default:
      return ''
  }
})

function hasSafeUrl(value) {
  return typeof value === 'string' && /^https?:\/\//i.test(value)
}
</script>

<template>
  <article v-if="isUser" class="message message-user">
    <div class="message-user-bubble">{{ message.content }}</div>
  </article>

  <article v-else class="message message-assistant" :class="{ 'is-failed': isFailed }">
    <div class="message-avatar"><AppIcon name="spark" :size="16" /></div>
    <div class="message-main">
      <div class="message-meta">
        <span class="message-author">JavaKQA</span>
        <span v-if="modeLabel" class="mode-tag" :class="`mode-${message.answerMode}`">{{ modeLabel }}</span>
        <span v-if="isFailed" class="status-tag">失败</span>
        <span v-if="message.modelId" class="meta-item">{{ message.modelId }}</span>
        <span v-if="hasLatency" class="meta-item">{{ message.latencyMs }} ms</span>
      </div>

      <div class="message-content markdown-body" v-html="renderedContent"></div>

      <div v-if="citations.length" class="citation-grid">
        <div
          v-for="(citation, index) in citations"
          :key="`${citation.index ?? index + 1}-${citation.chunkId ?? index}`"
          class="citation-card"
        >
          <div class="citation-head">
            <span class="citation-number">{{ citation.index ?? index + 1 }}</span>
            <div class="citation-titles">
              <strong>{{ citation.documentTitle }}</strong>
              <span v-if="citation.sectionTitle">{{ citation.sectionTitle }}</span>
            </div>
          </div>
          <p v-if="citation.snippet" class="citation-snippet">{{ citation.snippet }}</p>
          <a
            v-if="hasSafeUrl(citation.sourceUrl)"
            class="citation-link"
            :href="citation.sourceUrl"
            target="_blank"
            rel="noopener noreferrer"
          >
            查看原文 <span aria-hidden="true">↗</span>
          </a>
        </div>
      </div>

      <p v-if="showNoCitationNote" class="no-citation-note">
        本回答未引用知识库文档，仅供参考。
      </p>

      <div v-if="suggestions.length" class="suggestion-chips">
        <button
          v-for="suggestion in suggestions"
          :key="suggestion"
          type="button"
          class="suggestion-chip"
          @click="$emit('suggest', suggestion)"
        >
          {{ suggestion }}
        </button>
      </div>
    </div>
  </article>
</template>
