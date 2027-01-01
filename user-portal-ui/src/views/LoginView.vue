<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import AppIcon from '../components/AppIcon.vue'
import { useSessionStore } from '../stores/session'

const router = useRouter()
const session = useSessionStore()

const username = ref('')
const password = ref('')
const error = ref('')
const submitting = ref(false)

async function submit() {
  if (submitting.value) {
    return
  }
  error.value = ''
  if (!username.value.trim() || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  submitting.value = true
  try {
    await session.login(username.value.trim(), password.value)
    await router.replace('/qa')
  } catch (exception) {
    error.value = exception.status === 401 ? '用户名或密码不正确' : exception.message || '登录失败，请稍后重试'
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <div class="login-screen">
    <div class="login-orb login-orb-one"></div>
    <div class="login-orb login-orb-two"></div>
    <main class="login-card">
      <div class="login-mark"><AppIcon name="spark" :size="24" /></div>
      <p class="login-eyebrow">JavaKQA</p>
      <h1>把官方文档，问成答案。</h1>
      <p class="login-sub">Java 后端技术文档问答助手</p>

      <form class="login-form" @submit.prevent="submit">
        <label class="field-label" for="login-username">用户名</label>
        <input
          id="login-username"
          v-model.trim="username"
          class="field-input"
          name="username"
          type="text"
          autocomplete="username"
          placeholder="输入你的用户名"
          autofocus
        />

        <label class="field-label" for="login-password">密码</label>
        <input
          id="login-password"
          v-model="password"
          class="field-input"
          name="password"
          type="password"
          autocomplete="current-password"
          placeholder="输入密码"
        />

        <p v-if="error" class="form-error" role="alert">{{ error }}</p>
        <button class="primary-button login-submit" type="submit" :disabled="submitting">
          {{ submitting ? '正在登录…' : '登录' }}
        </button>
      </form>

      <p class="login-hint">演示阶段：任意用户名 + 密码 <code>123456</code> 即可登录</p>
      <p class="login-footnote">当前为演示登录；真实账号体系将在后续阶段接入。</p>
    </main>
  </div>
</template>
