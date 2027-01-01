import { requestJson } from './http'

export const portalApi = {
  session() {
    return requestJson('/api/portal/session')
  },
  login(username, password) {
    return requestJson('/api/portal/login', {
      method: 'POST',
      body: { username, password },
    })
  },
  logout() {
    return requestJson('/api/portal/logout', { method: 'POST' })
  },
}
