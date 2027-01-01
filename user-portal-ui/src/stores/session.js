import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { portalApi } from '../api/portal'

export const useSessionStore = defineStore('session', () => {
  const loaded = ref(false)
  const user = ref(null)

  const isAuthenticated = computed(() => Boolean(user.value))

  async function load() {
    try {
      const response = await portalApi.session()
      user.value = response.authenticated
        ? { username: response.username, displayName: response.displayName }
        : null
    } catch {
      user.value = null
    } finally {
      loaded.value = true
    }
    return user.value
  }

  async function login(username, password) {
    const response = await portalApi.login(username, password)
    user.value = { username: response.username, displayName: response.displayName }
    loaded.value = true
    return user.value
  }

  async function logout() {
    try {
      await portalApi.logout()
    } finally {
      user.value = null
      loaded.value = true
    }
  }

  return { loaded, user, isAuthenticated, load, login, logout }
})
