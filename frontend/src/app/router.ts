import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '../stores/auth'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/',
      name: 'landing',
      component: () => import('../pages/LandingPage.vue'),
      meta: { layout: 'blank' },
    },
    {
      path: '/login',
      name: 'login',
      component: () => import('../pages/LoginPage.vue'),
      meta: { layout: 'auth', guestOnly: true },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('../pages/RegisterPage.vue'),
      meta: { layout: 'auth', guestOnly: true },
    },
    {
      path: '/forgot-password',
      name: 'forgot-password',
      component: () => import('../pages/AccountRecoveryPage.vue'),
      props: { mode: 'request' },
      meta: { layout: 'auth' },
    },
    {
      path: '/reset-password',
      name: 'reset-password',
      component: () => import('../pages/AccountRecoveryPage.vue'),
      props: { mode: 'reset' },
      meta: { layout: 'auth' },
    },
    {
      path: '/verify-recovery-email',
      name: 'verify-recovery-email',
      component: () => import('../pages/AccountRecoveryPage.vue'),
      props: { mode: 'verify' },
      meta: { layout: 'auth' },
    },
    {
      path: '/room',
      name: 'room',
      component: () => import('../pages/RoomPage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/album',
      name: 'album',
      component: () => import('../pages/PhotoAlbumPage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/studio/:id?',
      name: 'studio',
      component: () => import('../pages/StudioPage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/explore',
      name: 'explore',
      component: () => import('../pages/ExplorePage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/post/:id',
      name: 'post',
      component: () => import('../pages/PostPage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/pet',
      name: 'pet',
      component: () => import('../pages/PetPage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/me',
      name: 'me',
      component: () => import('../pages/ProfilePage.vue'),
      meta: { layout: 'app', requiresAuth: true },
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('../pages/AdminPage.vue'),
      meta: { layout: 'app', requiresAuth: true, requiresAdmin: true },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('../pages/NotFoundPage.vue'),
      meta: { layout: 'blank' },
    },
  ],
  scrollBehavior(_to, _from, savedPosition) {
    return savedPosition ?? { top: 0 }
  },
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.ensureLoaded()

  if (to.name === 'landing' && auth.isAuthed) {
    return { name: 'room' }
  }
  if (to.meta.requiresAuth && !auth.isAuthed) {
    return { name: 'login', query: { returnTo: to.fullPath } }
  }
  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { name: 'not-found' }
  }
  if (to.meta.guestOnly && auth.isAuthed) {
    return { name: 'room' }
  }
  return true
})

export default router
