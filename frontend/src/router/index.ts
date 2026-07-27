import { createRouter, createWebHistory } from 'vue-router'
import type { RouteRecordRaw } from 'vue-router'
import { useUserStore } from '../store/user'

const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'Login',
    component: () => import('../views/Login.vue'),
    meta: { requiresAuth: false }
  },
  {
    path: '/',
    component: () => import('../views/Layout.vue'),
    redirect: '/dashboard',
    meta: { requiresAuth: true },
    children: [
      // 工作台
      {
        path: 'dashboard',
        name: 'Dashboard',
        component: () => import('../views/Dashboard.vue'),
        meta: { title: '仪表盘', icon: 'DataBoard' }
      },
      // 组织管理
      {
        path: 'organization',
        name: 'Organization',
        component: () => import('../views/Organization.vue'),
        meta: { title: '组织架构', icon: 'OfficeBuilding' }
      },
      {
        path: 'jobs',
        name: 'Jobs',
        component: () => import('../views/Jobs.vue'),
        meta: { title: '岗位管理', icon: 'Briefcase' }
      },
      // 人力规划
      {
        path: 'manpower',
        name: 'Manpower',
        component: () => import('../views/Manpower.vue'),
        meta: { title: '编制计划', icon: 'Files' }
      },
      {
        path: 'recruitment-requests',
        name: 'RecruitmentRequests',
        component: () => import('../views/RecruitmentRequests.vue'),
        meta: { title: '招聘需求', icon: 'Tickets' }
      },
      {
        path: 'recruitment',
        name: 'Recruitment',
        component: () => import('../views/Recruitment.vue'),
        meta: { title: '招聘计划', icon: 'Briefcase' }
      },
      // 招聘中心
      {
        path: 'candidates',
        name: 'Candidates',
        component: () => import('../views/Candidates.vue'),
        meta: { title: '候选人', icon: 'UserFilled' }
      },
      {
        path: 'resumes',
        name: 'Resumes',
        component: () => import('../views/Resumes.vue'),
        meta: { title: '简历管理', icon: 'Document' }
      },
      {
        path: 'screening',
        name: 'Screening',
        component: () => import('../views/Screening.vue'),
        meta: { title: '智能筛选', icon: 'Search' }
      },
      {
        path: 'results',
        name: 'Results',
        component: () => import('../views/Results.vue'),
        meta: { title: '筛选结果', icon: 'List' }
      },
      {
        path: 'interviews',
        name: 'Interviews',
        component: () => import('../views/Interviews.vue'),
        meta: { title: '面试', icon: 'Calendar' }
      },
      {
        path: 'offers',
        name: 'Offers',
        component: () => import('../views/Offers.vue'),
        meta: { title: 'Offer入职', icon: 'Promotion' }
      },
      // 数据分析
      {
        path: 'analytics',
        name: 'Analytics',
        component: () => import('../views/Analytics.vue'),
        meta: { title: '招聘驾驶舱', icon: 'TrendCharts' }
      },
      {
        path: 'integrations',
        name: 'Integrations',
        component: () => import('../views/IntegrationOverview.vue'),
        meta: { title: '集成中心', icon: 'Connection' }
      },
      // 系统设置
      {
        path: 'field-center',
        name: 'FieldCenter',
        component: () => import('../views/FieldCenter.vue'),
        meta: { title: '字段中心', icon: 'Share' }
      },
      {
        path: 'llm-config',
        name: 'LlmConfig',
        component: () => import('../views/LlmConfig.vue'),
        meta: { title: 'AI模型配置', icon: 'Setting' }
      },
      {
        path: 'mail-import',
        name: 'MailImport',
        component: () => import('../views/EmailImport.vue'),
        meta: { title: '邮件导入', icon: 'Promotion' }
      },
      {
        path: 'secrets',
        name: 'SecretVault',
        component: () => import('../views/SecretVault.vue'),
        meta: { title: '密钥管理', icon: 'Lock' }
      },
      {
        path: 'audit-logs',
        name: 'AuditLogs',
        component: () => import('../views/AuditLogs.vue'),
        meta: { title: '审计日志', icon: 'Document' }
      }
    ]
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes
})

// 路由守卫 - H9: async guard to await checkAuth before navigation
router.beforeEach(async (to, from, next) => {
  const userStore = useUserStore()
  const token = localStorage.getItem('token')

  // If no token and route requires auth, go to login
  if (to.meta.requiresAuth !== false && !token) {
    next('/login')
    return
  }

  // If going to login but already has token, verify auth then redirect
  if (to.path === '/login' && token) {
    await userStore.checkAuth()
    if (userStore.isLoggedIn) {
      next('/')
    } else {
      next()
    }
    return
  }

  // For protected routes with a token, ensure auth state is verified
  if (to.meta.requiresAuth !== false && token && !userStore.isLoggedIn) {
    await userStore.checkAuth()
    if (!userStore.isLoggedIn) {
      next('/login')
      return
    }
  }

  next()
})

export default router
