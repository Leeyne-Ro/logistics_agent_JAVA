import { watch } from 'vue'
import { createRouter, createWebHistory } from 'vue-router'
import { currentUser, restoreSession, type Role } from '@/api/session'
import { locale, t } from '@/i18n'

declare module 'vue-router' {
  interface RouteMeta {
    requiresAuth?: boolean
    roles?: readonly Role[]
  }
}

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  scrollBehavior(_to, _from, savedPosition) {
    return savedPosition ?? { left: 0, top: 0 }
  },
  routes: [
    {
      path: '/',
      name: 'Workspace',
      component: () => import('@/views/Workspace/WorkspaceHome.vue'),
      meta: { title: '工作台', requiresAuth: true },
    },
    {
      path: '/profile',
      name: 'Profile',
      component: () => import('@/views/Profile/ProfilePage.vue'),
      meta: { title: '个人信息', requiresAuth: true },
    },
    {
      path: '/profile/password',
      name: 'ChangePassword',
      component: () => import('@/views/Profile/ChangePasswordPage.vue'),
      meta: { title: '修改密码', requiresAuth: true },
    },
    {
      path: '/warehouses',
      name: 'Warehouses',
      component: () => import('@/views/Warehouses/WarehouseList.vue'),
      meta: { title: '仓库管理', requiresAuth: true, roles: ['system_admin'] },
    },
    {
      path: '/users',
      name: 'Users',
      component: () => import('@/views/Users/UserList.vue'),
      meta: { title: '用户管理', requiresAuth: true, roles: ['system_admin', 'warehouse_admin'] },
    },
    {
      path: '/stores',
      name: 'Stores',
      component: () => import('@/views/Stores/StoreList.vue'),
      meta: { title: '门店管理', requiresAuth: true, roles: ['system_admin', 'warehouse_admin'] },
    },
    {
      path: '/vehicles',
      name: 'Vehicles',
      component: () => import('@/views/Vehicles/VehicleList.vue'),
      meta: { title: '车辆管理', requiresAuth: true, roles: ['system_admin', 'warehouse_admin'] },
    },
    {
      path: '/tasks',
      name: 'Tasks',
      component: () => import('@/views/Tasks/TaskList.vue'),
      meta: {
        title: '配送任务',
        requiresAuth: true,
        roles: ['system_admin', 'warehouse_admin', 'dispatcher'],
      },
    },
    {
      path: '/signin',
      name: 'Signin',
      component: () => import('@/views/Auth/Signin.vue'),
      meta: { title: '登录' },
    },
    {
      path: '/tasks/planning',
      name: 'Planning',
      component: () => import('@/views/Planning/PlanningPage.vue'),
      meta: {
        title: '路线规划',
        requiresAuth: true,
        roles: ['system_admin', 'warehouse_admin', 'dispatcher'],
      },
    },
    {
      path: '/batches',
      name: 'Batches',
      component: () => import('@/views/Planning/BatchManagement.vue'),
      meta: {
        title: '批次管理',
        requiresAuth: true,
        roles: ['system_admin', 'warehouse_admin', 'dispatcher'],
      },
    },
    {
      path: '/batches/:batchId(\\d+)',
      name: 'BatchDetail',
      component: () => import('@/views/Planning/BatchDetailPage.vue'),
      meta: {
        title: '配送批次详情',
        requiresAuth: true,
        roles: ['system_admin', 'warehouse_admin', 'dispatcher'],
      },
    },
    {
      path: '/batches/planning/:jobId(\\d+)',
      name: 'PlanningResult',
      component: () => import('@/views/Planning/PlanningResultPage.vue'),
      meta: {
        title: '规划结果',
        requiresAuth: true,
        roles: ['system_admin', 'warehouse_admin', 'dispatcher'],
      },
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'NotFound',
      component: () => import('@/views/Errors/FourZeroFour.vue'),
      meta: { title: '页面未找到' },
    },
  ],
})

export function canOpen(roles?: readonly Role[]) {
  return !roles || (currentUser.value !== null && roles.includes(currentUser.value.role))
}

router.beforeEach(async (to, from) => {
  if (to.name === 'Signin') {
    if (!from.name && !to.redirectedFrom) await restoreSession()
    if (!currentUser.value) return

    const redirect = to.query.redirect
    if (typeof redirect === 'string' && redirect.startsWith('/') && !redirect.startsWith('//')) {
      const destination = router.resolve(redirect)
      if (destination.meta.requiresAuth && canOpen(destination.meta.roles)) {
        return { path: destination.path, query: destination.query, hash: destination.hash }
      }
    }
    return { name: 'Workspace' }
  }

  if (!to.meta.requiresAuth) return
  if (!(await restoreSession())) {
    return { name: 'Signin', query: { redirect: to.fullPath } }
  }
  if (!canOpen(to.meta.roles)) return { name: 'Workspace' }
})

watch(currentUser, (account) => {
  const route = router.currentRoute.value
  if (!account && route.meta.requiresAuth) {
    void router.replace({ name: 'Signin', query: { redirect: route.fullPath } })
  }
})

function updateTitle() {
  const name = t('配送管理系统')
  const title = router.currentRoute.value.meta.title
  document.title = typeof title === 'string' ? `${t(title)} | ${name}` : name
}

router.afterEach(updateTitle)
watch(locale, updateTitle)

export default router
