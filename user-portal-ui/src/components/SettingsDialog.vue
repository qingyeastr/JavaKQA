<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import AppIcon from './AppIcon.vue'
import { useSessionStore } from '../stores/session'

const props = defineProps({
  runtimeConfig: { type: Object, default: null },
})

const emit = defineEmits(['close', 'logout'])

const session = useSessionStore()
const activeTab = ref('account')

const tabs = [
  { id: 'account', label: '账号' },
  { id: 'usage', label: '我的使用情况' },
  { id: 'feedback', label: '我的反馈' },
  { id: 'knowledge', label: '知识库浏览' },
  { id: 'about', label: '关于' },
]

const configSourceLabel = {
  remote: '后台配置（remote）',
  cached: '上次快照（cached）',
  local: '本地回退（local）',
}

function onKeydown(event) {
  if (event.key === 'Escape') {
    emit('close')
  }
}

onMounted(() => window.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => window.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <div class="modal-overlay" role="presentation" @mousedown.self="emit('close')">
      <section class="settings-dialog" role="dialog" aria-modal="true" aria-label="设置">
        <header class="settings-header">
          <div>
            <p class="eyebrow">JAVAKQA</p>
            <h2>设置</h2>
          </div>
          <button class="icon-button" type="button" aria-label="关闭设置" @click="emit('close')">
            <AppIcon name="close" :size="18" />
          </button>
        </header>

        <div class="settings-body">
          <nav class="settings-nav" aria-label="设置分区">
            <button
              v-for="tab in tabs"
              :key="tab.id"
              type="button"
              class="settings-tab"
              :class="{ 'is-active': activeTab === tab.id }"
              :aria-current="activeTab === tab.id ? 'page' : undefined"
              @click="activeTab = tab.id"
            >
              {{ tab.label }}
            </button>
          </nav>

          <div class="settings-pane">
            <template v-if="activeTab === 'account'">
              <p class="eyebrow">当前账号</p>
              <h3>{{ session.user?.displayName || session.user?.username }}</h3>
              <p class="settings-muted">@{{ session.user?.username }}</p>
              <div class="settings-notice">
                当前是演示登录（任意用户名 + 123456）。真实 portal_user 账号、密码与个人资料功能后置。
              </div>
              <button type="button" class="ghost-danger" @click="emit('logout')">
                <AppIcon name="logout" :size="17" />
                退出登录
              </button>
            </template>

            <template v-else-if="activeTab === 'usage'">
              <div class="settings-empty">
                <span class="tag-soft">未接入</span>
                <h3>我的使用情况</h3>
                <p>提问数、引用回答占比、常用技术等数据接口尚未接入。这里不会显示示例数字。</p>
              </div>
            </template>

            <template v-else-if="activeTab === 'feedback'">
              <div class="settings-empty">
                <span class="tag-soft">未接入</span>
                <h3>我的反馈</h3>
                <p>提交过的点赞、点踩和文字反馈及其处理状态尚未接入。</p>
              </div>
            </template>

            <template v-else-if="activeTab === 'knowledge'">
              <div class="settings-empty">
                <span class="tag-soft">未接入</span>
                <h3>知识库浏览</h3>
                <p>普通用户的只读知识库浏览还没有接入。上传、解析、重建索引和删除等管理操作仍在管理端（8080）。</p>
              </div>
            </template>

            <template v-else>
              <p class="eyebrow">运行信息</p>
              <dl class="settings-facts">
                <div>
                  <dt>模型</dt>
                  <dd>{{ props.runtimeConfig?.model?.modelId || '未加载' }}</dd>
                </div>
                <div>
                  <dt>检索</dt>
                  <dd>
                    关键词检索
                    <template v-if="props.runtimeConfig?.retrieval?.keywordTopK">
                      · top-k {{ props.runtimeConfig.retrieval.keywordTopK }}
                    </template>
                  </dd>
                </div>
                <div>
                  <dt>配置来源</dt>
                  <dd>{{ configSourceLabel[props.runtimeConfig?.source] || '未加载' }}</dd>
                </div>
                <div>
                  <dt>回答模式</dt>
                  <dd>grounded / hybrid / general / refused</dd>
                </div>
              </dl>
              <p class="settings-muted">
                当前为单轮关键词问答阶段；语义 / 混合检索、多轮上下文与正式语料尚未接入。
              </p>
            </template>
          </div>
        </div>
      </section>
    </div>
  </Teleport>
</template>
