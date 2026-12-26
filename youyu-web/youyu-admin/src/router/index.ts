import { createRouter, createWebHistory, type RouteLocationNormalized } from 'vue-router'
import { useUserStore } from '@/stores/user'
import type { MenuItem } from '@/types'

// 静态路由（不需要权限）
export const constantRoutes = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('@/views/login/index.vue'),
    meta: { title: '登录', hidden: true }
  },
  {
    // 强制改密页放在静态路由：此时网关只放行改密相关接口，
    // 拉菜单 / 权限码必然 403，放进动态路由会让用户永远进不来
    path: '/change-password',
    name: 'ChangePassword',
    component: () => import('@/views/change-password/index.vue'),
    meta: { title: '修改密码', hidden: true }
  },
  {
    path: '/',
    component: () => import('@/layout/index.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('@/views/dashboard/index.vue'),
        meta: { title: '首页', icon: 'HomeFilled' }
      },
      {
        // 个人中心放在静态路由：它是"所有人的入口"（顶栏头像下拉），
        // 不该依赖菜单配置，否则新环境没初始化菜单就打不开
        path: 'profile',
        name: 'Profile',
        component: () => import('@/views/profile/index.vue'),
        meta: { title: '个人中心', hidden: true }
      },
      {
        // 消息中心同理：入口在顶栏铃铛，是所有登录用户的入口。
        // 做成动态菜单就得给每家商户的每个角色都授一次，新开通商户忘带就看不到；
        // 数据本身按身份过滤，没有越权面，所以不需要权限码。
        path: 'messages',
        name: 'MessageCenter',
        component: () => import('@/views/message/index.vue'),
        meta: { title: '消息中心', hidden: true }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'NotFound',
    component: () => import('@/views/error/404.vue'),
    meta: { title: '404', hidden: true }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes: constantRoutes
})

// 是否已经添加过动态路由
let hasAddedRoutes = false
// 已添加路由的移除函数，切换账号时清空
let removeRouteFns: Array<() => void> = []

/**
 * 根据菜单数据生成路由
 */
function generateRoutes(menus: MenuItem[]): any[] {
  const routes: any[] = []

  // 组件映射表 - 手动导入所有可能的组件
  const componentMap: Record<string, any> = {
    'Layout': () => import('@/layout/index.vue'),
    'dashboard/index': () => import('@/views/dashboard/index.vue'),
    'system/user/index': () => import('@/views/system/user/index.vue'),
    'system/role/index': () => import('@/views/system/role/index.vue'),
    'system/menu/index': () => import('@/views/system/menu/index.vue'),
    'system/download/index': () => import('@/views/system/download/index.vue'),
    'product/list/index': () => import('@/views/product/list/index.vue'),
    'product/category/index': () => import('@/views/product/category/index.vue'),
    'order/list/index': () => import('@/views/order/list/index.vue'),
    'seckill/activity/index': () => import('@/views/seckill/activity/index.vue'),
    'enterprise/dept/index': () => import('@/views/enterprise/dept/index.vue'),
    'enterprise/employee/index': () => import('@/views/enterprise/employee/index.vue'),
    'enterprise/post/index': () => import('@/views/enterprise/post/index.vue'),
    'platform/merchant/index': () => import('@/views/platform/merchant/index.vue'),
    'platform/merchantProduct/index': () => import('@/views/platform/merchantProduct/index.vue'),
    'platform/merchantOrder/index': () => import('@/views/platform/merchantOrder/index.vue'),
    'platform/merchantSeckill/index': () => import('@/views/platform/merchantSeckill/index.vue'),
    'platform/meta/index': () => import('@/views/platform/meta/index.vue'),
    'platform/aiProvider/index': () => import('@/views/platform/aiProvider/index.vue'),
    'platform/knowledge/index': () => import('@/views/platform/knowledge/index.vue'),
    'platform/aiObservability/index': () => import('@/views/platform/aiObservability/index.vue'),
    'system/loginLog/index': () => import('@/views/system/loginLog/index.vue'),
    'system/online/index': () => import('@/views/system/online/index.vue'),
    'system/operLog/index': () => import('@/views/system/operLog/index.vue'),
    'system/mqCompensation/index': () => import('@/views/system/mqCompensation/index.vue'),
    'system/mqDeadLetter/index': () => import('@/views/system/mqDeadLetter/index.vue'),
    'system/message/index': () => import('@/views/system/message/index.vue'),
    'system/meta/index': () => import('@/views/system/meta/index.vue')
  }

  menus.forEach(menu => {
    // 只处理可见且启用的目录(1)与菜单(2)，按钮(3)不进路由
    if (menu.type !== 1 && menu.type !== 2) return
    if (menu.visible !== 1 || menu.status !== 1) return

    const route: any = {
      path: menu.path ?? '',
      name: menu.name.replace(/[\s-]/g, ''), // 移除空格和横线，作为路由名称
      meta: {
        title: menu.name,
        icon: menu.icon,
        permissionCode: menu.permissionCode
      }
    }

    // 处理组件路径
    if (menu.component === 'Layout') {
      route.component = componentMap['Layout']
      if (menu.redirect) {
        route.redirect = menu.redirect
      }
    } else {
      const componentLoader = componentMap[menu.component ?? '']
      if (componentLoader) {
        route.component = componentLoader
      } else {
        console.warn(`Component not found in map: ${menu.component}`)
        route.component = () => import('@/views/dashboard/index.vue')
      }
    }

    // 处理子菜单（只添加非按钮类型的子路由）
    if (menu.children && menu.children.length > 0) {
      const childRoutes = generateRoutes(menu.children)
      if (childRoutes.length > 0) {
        route.children = childRoutes
        // 目录本身没有页面，没配 redirect 就默认进第一个子菜单，避免直接访问 /system 时空白
        if (menu.component === 'Layout' && !route.redirect) {
          route.redirect = childRoutes[0].path
        }
      }
    }

    routes.push(route)
  })

  return routes
}

/**
 * 重置路由
 */
export function resetRouter() {
  removeRouteFns.forEach((remove) => remove())
  removeRouteFns = []
  hasAddedRoutes = false
}

// 路由守卫
router.beforeEach(async (to: RouteLocationNormalized) => {
  const userStore = useUserStore()
  const hasToken = userStore.token

  if (hasToken) {
    if (to.path === '/login') {
      // 已登录，跳转到首页
      return '/'
    } else if (to.path === '/change-password') {
      // 「必须先改密」的账号拿不到菜单与权限码（网关只放行改密相关接口），
      // 所以这里直接放行，不能走下面的 fetchMenus / fetchPermissions
      return true
    } else {
      // 检查是否已经添加过动态路由
      if (!hasAddedRoutes) {
        try {
          // 菜单与权限码必须都就绪后再 addRoute，否则刷新页面时 v-permission 会按空集合误删按钮
          const [menus] = await Promise.all([
            userStore.fetchMenus(),
            userStore.fetchPermissions()
          ])

          // 生成动态路由（即使菜单为空也继续）
          const dynamicRoutes = menus && menus.length > 0 ? generateRoutes(menus) : []

          // 顶层注册：'/' 已经承载了 Layout，若挂到 '/' 下会嵌套两层 Layout
          dynamicRoutes.forEach(route => {
            removeRouteFns.push(router.addRoute(route))
          })

          hasAddedRoutes = true

          // 如果没有菜单，提示用户
          if (!menus || menus.length === 0) {
            console.warn('No menus found, only default routes available')
          }

          // 路由补齐后按 path 重新匹配一次。
          // 不能直接返回 { ...to }：刷新时动态路由还没注册，首次命中的是兜底路由，
          // to.name 为 'NotFound'，而 vue-router 解析时 name 优先于 path，
          // 会把导航又解析回 404（现象就是 F5 刷新后停在「页面不存在」）。
          return { path: to.path, query: to.query, hash: to.hash, replace: true }
        } catch (error) {
          console.error('Failed to add routes:', error)
          // 出错则清除 token 并跳转到登录页
          userStore.resetUserState()
          return `/login?redirect=${to.fullPath}`
        }
      }
      // 已经添加过路由，继续导航
      return true
    }
  } else {
    // 没有 token
    if (to.path === '/login') {
      return true
    } else {
      // 重定向到登录页
      return `/login?redirect=${to.fullPath}`
    }
  }
})

export default router
