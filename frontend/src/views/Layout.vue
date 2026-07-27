<template>
  <el-container style="min-height: 100vh">
    <!-- 侧边栏 -->
    <el-aside :width="isCollapse ? '64px' : '220px'" class="aside">
      <div class="logo">
        <h1 v-if="!isCollapse">智能人事</h1>
        <h1 v-else>HR</h1>
      </div>

      <el-scrollbar class="menu-scroll">
        <el-menu
          :default-active="currentRoute"
          :collapse="isCollapse"
          router
          background-color="#304156"
          text-color="#bfcbd9"
          active-text-color="#409eff"
          unique-opened
        >
          <template v-for="group in menuGroups" :key="group.title">
            <el-sub-menu v-if="group.children.length > 1" :index="group.title">
              <template #title>
                <el-icon><component :is="group.icon" /></el-icon>
                <span>{{ group.title }}</span>
              </template>
              <el-menu-item
                v-for="item in group.children"
                :key="item.path"
                :index="item.path"
              >
                <el-icon><component :is="item.icon" /></el-icon>
                <template #title>{{ item.title }}</template>
              </el-menu-item>
            </el-sub-menu>
            <el-menu-item
              v-else
              :index="group.children[0].path"
            >
              <el-icon><component :is="group.children[0].icon" /></el-icon>
              <template #title>{{ group.children[0].title }}</template>
            </el-menu-item>
          </template>
        </el-menu>
      </el-scrollbar>
    </el-aside>

    <!-- 主内容区 -->
    <el-container>
      <!-- 顶部导航 -->
      <el-header class="header">
        <div class="header-left">
          <el-icon class="collapse-btn" @click="isCollapse = !isCollapse">
            <Fold v-if="!isCollapse" />
            <Expand v-else />
          </el-icon>
          <el-breadcrumb separator="/" class="breadcrumb">
            <el-breadcrumb-item :to="{ path: '/' }">首页</el-breadcrumb-item>
            <el-breadcrumb-item>{{ currentTitle }}</el-breadcrumb-item>
          </el-breadcrumb>
        </div>

        <div class="header-right">
          <el-dropdown @command="handleCommand">
            <span class="user-info">
              <el-icon><User /></el-icon>
              {{ userStore.userInfo?.username || '用户' }}
              <el-icon class="el-icon--right"><ArrowDown /></el-icon>
            </span>
            <template #dropdown>
              <el-dropdown-menu>
                <el-dropdown-item command="logout">退出登录</el-dropdown-item>
              </el-dropdown-menu>
            </template>
          </el-dropdown>
        </div>
      </el-header>

      <!-- 内容区 - H9: gate behind ready ref until checkAuth completes -->
      <el-main class="main">
        <router-view v-if="ready" />
        <div v-else v-loading="true" style="min-height: 300px"></div>
      </el-main>
    </el-container>
  </el-container>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../store/user'
import {
  DataBoard, Document, Briefcase, Search, List, UserFilled, Setting, Promotion,
  Fold, Expand, User, ArrowDown, Connection, OfficeBuilding, Calendar,
  TrendCharts, Tickets, Files, Share, Bell, Lock
} from '@element-plus/icons-vue'

interface MenuItem {
  path: string
  title: string
  icon: string
}

interface MenuGroup {
  title: string
  icon: string
  children: MenuItem[]
}

const router = useRouter()
const route = useRoute()
const userStore = useUserStore()
const isCollapse = ref(false)
const ready = ref(false)

const currentRoute = computed(() => route.path)

const currentTitle = computed(() => {
  const all = menuGroups.flatMap(g => g.children)
  const found = all.find(item => item.path === route.path)
  return found?.title || '工作台'
})

// 6 大类信息架构（对应文档 7.1）
const menuGroups: MenuGroup[] = [
  {
    title: '工作台',
    icon: 'DataBoard',
    children: [
      { path: '/dashboard', title: '仪表盘', icon: 'DataBoard' }
    ]
  },
  {
    title: '组织管理',
    icon: 'OfficeBuilding',
    children: [
      { path: '/organization', title: '组织架构', icon: 'OfficeBuilding' },
      { path: '/jobs', title: '岗位管理', icon: 'Briefcase' }
    ]
  },
  {
    title: '人力规划',
    icon: 'Files',
    children: [
      { path: '/manpower', title: '编制计划', icon: 'Files' },
      { path: '/recruitment-requests', title: '招聘需求', icon: 'Tickets' },
      { path: '/recruitment', title: '招聘计划', icon: 'Briefcase' }
    ]
  },
  {
    title: '招聘中心',
    icon: 'UserFilled',
    children: [
      { path: '/candidates', title: '候选人', icon: 'UserFilled' },
      { path: '/resumes', title: '简历管理', icon: 'Document' },
      { path: '/screening', title: '智能筛选', icon: 'Search' },
      { path: '/results', title: '筛选结果', icon: 'List' },
      { path: '/interviews', title: '面试', icon: 'Calendar' },
      { path: '/offers', title: 'Offer入职', icon: 'Promotion' }
    ]
  },
  {
    title: '数据分析',
    icon: 'TrendCharts',
    children: [
      { path: '/analytics', title: '招聘驾驶舱', icon: 'TrendCharts' },
      { path: '/integrations', title: '集成中心', icon: 'Connection' }
    ]
  },
  {
    title: '系统设置',
    icon: 'Setting',
    children: [
      { path: '/field-center', title: '字段中心', icon: 'Share' },
      { path: '/llm-config', title: 'AI模型配置', icon: 'Setting' },
      { path: '/mail-import', title: '邮件导入', icon: 'Promotion' },
      { path: '/secrets', title: '密钥管理', icon: 'Lock' },
      { path: '/audit-logs', title: '审计日志', icon: 'Document' }
    ]
  }
]

function handleCommand(command: string) {
  if (command === 'logout') {
    userStore.logout()
    ElMessage.success('已退出登录')
    router.push('/login')
  }
}

onMounted(async () => {
  await userStore.checkAuth()
  ready.value = true
})
</script>

<style scoped>
.aside {
  background-color: #304156;
  transition: width 0.3s;
  overflow: hidden;
  display: flex;
  flex-direction: column;
}

.logo {
  height: 60px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  font-size: 18px;
  font-weight: bold;
  border-bottom: 1px solid #3d4a5a;
  flex-shrink: 0;
}

.logo h1 {
  margin: 0;
  white-space: nowrap;
}

.menu-scroll {
  flex: 1;
  overflow-x: hidden;
}

.header {
  background: #fff;
  border-bottom: 1px solid #e6e6e6;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  box-shadow: 0 1px 4px rgba(0, 0, 0, 0.08);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 16px;
}

.collapse-btn {
  font-size: 20px;
  cursor: pointer;
  color: #606266;
}

.collapse-btn:hover {
  color: #409eff;
}

.breadcrumb {
  font-size: 14px;
}

.header-right {
  display: flex;
  align-items: center;
}

.user-info {
  display: flex;
  align-items: center;
  cursor: pointer;
  color: #606266;
  gap: 4px;
}

.user-info:hover {
  color: #409eff;
}

.main {
  background: #f0f2f5;
  padding: 20px;
}

.el-menu {
  border-right: none;
}

:deep(.el-sub-menu .el-sub-menu__title:hover) {
  background-color: #263445 !important;
}

:deep(.el-menu-item:hover) {
  background-color: #263445 !important;
}
</style>
