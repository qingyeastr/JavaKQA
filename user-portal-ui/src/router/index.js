import { createRouter, createWebHistory } from 'vue-router'
import { useSessionStore } from '../stores/session'

const router = createRouter({
  history: createWebHistory('/ui/'),
  routes: [
    { path: '/', redirect: '/qa' },
    {
      path: '/login',
      name: 'login',
      component: () => import('../views/LoginView.vue'),
      meta: { public: true },
    },
    {
      path: '/qa',
      name: 'qa',
      component: () => import('../views/ChatView.vue'),
    },
    { path: '/:pathMatch(.*)*', redirect: '/qa' },
  ],
})

router.beforeEach(async (to) => {
  const session = useSessionStore()
  if (!session.loaded) {
    await session.load()
  }
  if (to.meta.public) {
    return session.isAuthenticated ? { path: '/qa' } : true
  }
  return session.isAuthenticated ? true : { path: '/login' }
})

export default router
