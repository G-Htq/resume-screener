<template>
  <div class="analytics-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>招聘驾驶舱</span>
          <div>
            <el-button-group style="margin-right: 10px">
              <el-button :loading="generating === 'daily'" @click="generateSnapshot('daily')">生成日报</el-button>
              <el-button :loading="generating === 'weekly'" @click="generateSnapshot('weekly')">生成周报</el-button>
              <el-button :loading="generating === 'monthly'" @click="generateSnapshot('monthly')">生成月报</el-button>
            </el-button-group>
            <el-button type="primary" :loading="loading" @click="loadAll">刷新</el-button>
          </div>
        </div>
      </template>

      <div v-loading="loading">
        <!-- 顶部统计卡片 -->
        <el-row :gutter="20">
          <el-col :xs="12" :sm="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ efficiency.total_applied || 0 }}</div>
              <div class="stat-label">总投递数</div>
            </el-card>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ efficiency.total_interviewed || efficiency.interviewed || 0 }}</div>
              <div class="stat-label">面试数</div>
            </el-card>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ efficiency.total_offer_sent || efficiency.offer_sent || 0 }}</div>
              <div class="stat-label">Offer数</div>
            </el-card>
          </el-col>
          <el-col :xs="12" :sm="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ efficiency.total_hired || efficiency.hired || 0 }}</div>
              <div class="stat-label">入职数</div>
            </el-card>
          </el-col>
        </el-row>

        <!-- 漏斗图区域 -->
        <el-card style="margin-top: 20px">
          <template #header><span>招聘漏斗</span></template>
          <el-table :data="funnel" border size="small">
            <el-table-column prop="stage" label="阶段" min-width="120">
              <template #default="{ row }">{{ row.stage || row.stageName || row.label || '-' }}</template>
            </el-table-column>
            <el-table-column prop="count" label="数量" width="120">
              <template #default="{ row }">{{ row.count ?? row.value ?? 0 }}</template>
            </el-table-column>
            <el-table-column label="占比" width="200">
              <template #default="{ row }">
                <el-progress :percentage="getPercent(row.count ?? row.value ?? 0)" />
              </template>
            </el-table-column>
          </el-table>
          <el-empty v-if="funnel.length === 0" description="暂无漏斗数据" />
        </el-card>

        <!-- 效率指标 -->
        <el-card style="margin-top: 20px">
          <template #header><span>效率指标</span></template>
          <el-descriptions :column="3" border>
            <el-descriptions-item label="简历→筛选通过率">{{ formatPercent(efficiency.resume_to_screen_rate) }}</el-descriptions-item>
            <el-descriptions-item label="面试→Offer率">{{ formatPercent(efficiency.interview_to_offer_rate) }}</el-descriptions-item>
            <el-descriptions-item label="Offer→入职率">{{ formatPercent(efficiency.offer_to_hire_rate) }}</el-descriptions-item>
            <el-descriptions-item label="整体招聘完成率">{{ formatPercent(efficiency.overall_hire_rate) }}</el-descriptions-item>
            <el-descriptions-item label="淘汰率">{{ formatPercent(efficiency.rejection_rate) }}</el-descriptions-item>
          </el-descriptions>
        </el-card>

        <!-- 编制汇总 -->
        <el-card style="margin-top: 20px">
          <template #header><span>编制汇总</span></template>
          <el-descriptions :column="3" border>
            <el-descriptions-item label="编制计划数">{{ manpower.plan_count || 0 }}</el-descriptions-item>
            <el-descriptions-item label="总编制人数">{{ manpower.total_headcount || 0 }}</el-descriptions-item>
            <el-descriptions-item label="当前在岗">{{ manpower.total_current || 0 }}</el-descriptions-item>
            <el-descriptions-item label="总缺口">{{ manpower.total_gap || 0 }}</el-descriptions-item>
            <el-descriptions-item label="完成率">{{ formatPercent(manpower.fulfillment_rate) }}</el-descriptions-item>
          </el-descriptions>
        </el-card>

        <!-- 需求统计 -->
        <el-card style="margin-top: 20px">
          <template #header><span>需求统计</span></template>
          <el-row :gutter="10">
            <el-col :xs="12" :sm="6" :md="3" v-for="(v, k) in requestsStats" :key="k">
              <div class="metric-cell">
                <div class="metric-value">{{ v }}</div>
                <div class="metric-label">{{ requestStatusLabel(String(k)) }}</div>
              </div>
            </el-col>
            <el-empty v-if="Object.keys(requestsStats).length === 0" description="暂无数据" />
          </el-row>
        </el-card>

        <!-- Offer统计 -->
        <el-card style="margin-top: 20px">
          <template #header><span>Offer统计</span></template>
          <el-row :gutter="10">
            <el-col :xs="12" :sm="6" :md="3" v-for="(v, k) in offersStats" :key="k">
              <div class="metric-cell">
                <div class="metric-value">{{ v }}</div>
                <div class="metric-label">{{ offerStatusLabel(String(k)) }}</div>
              </div>
            </el-col>
            <el-col :xs="12" :sm="6" :md="3">
              <div class="metric-cell">
                <div class="metric-value">{{ formatPercent(offersStats.offer_accept_rate) }}</div>
                <div class="metric-label">Offer接受率</div>
              </div>
            </el-col>
            <el-empty v-if="Object.keys(offersStats).length === 0" description="暂无数据" />
          </el-row>
        </el-card>

        <!-- 同步健康 -->
        <el-card style="margin-top: 20px">
          <template #header><span>同步健康</span></template>
          <el-table :data="syncHealth" border size="small">
            <el-table-column prop="connectorType" label="连接器" width="140">
              <template #default="{ row }">{{ row.connectorType || row.connector || '-' }}</template>
            </el-table-column>
            <el-table-column prop="totalRuns" label="总运行次数" width="120">
              <template #default="{ row }">{{ row.totalRuns ?? row.total_runs ?? 0 }}</template>
            </el-table-column>
            <el-table-column prop="successRate" label="成功率" width="120">
              <template #default="{ row }">{{ formatPercent(row.successRate ?? row.success_rate) }}</template>
            </el-table-column>
            <el-table-column prop="lastStatus" label="上次状态" width="120">
              <template #default="{ row }">
                <el-tag :type="getSyncStatusType(row.lastStatus ?? row.last_status)">
                  {{ (row.lastStatus ?? row.last_status) || '-' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="lastErrorMessage" label="最近错误" min-width="200" show-overflow-tooltip>
              <template #default="{ row }">{{ (row.lastErrorMessage ?? row.last_error_message) || '-' }}</template>
            </el-table-column>
            <el-table-column prop="lastRunAt" label="上次运行时间" width="180">
              <template #default="{ row }">{{ formatTime(row.lastRunAt ?? row.last_run_at) }}</template>
            </el-table-column>
          </el-table>
          <el-empty v-if="syncHealth.length === 0" description="暂无同步数据" />
        </el-card>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { analyticsApi } from '../api'

const loading = ref(false)
const generating = ref<'' | 'daily' | 'weekly' | 'monthly'>('')

const efficiency = ref<any>({})
const funnel = ref<any[]>([])
const manpower = ref<any>({})
const requestsStats = ref<any>({})
const offersStats = ref<any>({})
const syncHealth = ref<any[]>([])

const funnelTotal = ref(0)

async function loadAll() {
  loading.value = true
  try {
    const data: any = await analyticsApi.dashboard().catch(() => null)
    if (data) {
      efficiency.value = data.efficiency || {}
      funnel.value = Array.isArray(data.funnel) ? data.funnel : ((data.funnel as any)?.items || [])
      manpower.value = data.manpower || {}
      requestsStats.value = data.requests || {}
      offersStats.value = data.offers || {}
      syncHealth.value = Array.isArray(data.sync_health) ? data.sync_health : ((data.sync_health as any)?.items || [])
      funnelTotal.value = Math.max(...funnel.value.map((f: any) => f.count ?? f.value ?? 0), 0)
      loading.value = false
      return
    }
    // 后备：分别加载
    await Promise.all([
      analyticsApi.efficiency().then(r => { efficiency.value = r || {} }).catch(() => {}),
      analyticsApi.funnel().then(r => {
        funnel.value = Array.isArray(r) ? r : ((r as any)?.items || [])
        funnelTotal.value = Math.max(...funnel.value.map((f: any) => f.count ?? f.value ?? 0), 0)
      }).catch(() => {}),
      analyticsApi.manpower().then(r => { manpower.value = r || {} }).catch(() => {}),
      analyticsApi.requests().then(r => { requestsStats.value = r || {} }).catch(() => {}),
      analyticsApi.offers().then(r => { offersStats.value = r || {} }).catch(() => {}),
      analyticsApi.syncHealth().then(r => {
        syncHealth.value = Array.isArray(r) ? r : ((r as any)?.items || [])
      }).catch(() => {})
    ])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function generateSnapshot(type: 'daily' | 'weekly' | 'monthly') {
  const today = new Date().toISOString().slice(0, 10)
  generating.value = type
  try {
    if (type === 'daily') {
      await analyticsApi.generateDaily(today)
    } else if (type === 'weekly') {
      await analyticsApi.generateWeekly(today)
    } else {
      await analyticsApi.generateMonthly(today)
    }
    ElMessage.success('快照已生成')
    loadAll()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '生成失败')
  } finally {
    generating.value = ''
  }
}

function formatPercent(value: any) {
  if (value === null || value === undefined || value === '') return '-'
  const num = Number(value)
  if (Number.isNaN(num)) return '-'
  // 若已是 0-1 小数，则乘 100
  const percent = num <= 1 ? num * 100 : num
  return `${percent.toFixed(2)}%`
}

function getPercent(count: number) {
  if (!funnelTotal.value || !count) return 0
  return Math.round((count / funnelTotal.value) * 100)
}

function getSyncStatusType(status: string) {
  if (!status) return 'info'
  if (status.toUpperCase() === 'SUCCESS') return 'success'
  if (status.toUpperCase() === 'FAILED' || status.toUpperCase() === 'ERROR') return 'danger'
  return 'warning'
}

function requestStatusLabel(key: string) {
  const map: Record<string, string> = {
    DRAFT: '草稿',
    SUBMITTED: '已提交',
    APPROVING: '审批中',
    APPROVED: '已批准',
    REJECTED: '已驳回',
    CONVERTED: '已转计划',
    CLOSED: '已关闭',
    CANCELLED: '已取消',
    total: '总数'
  }
  return map[key] || key
}

function offerStatusLabel(key: string) {
  const map: Record<string, string> = {
    DRAFT: '草稿',
    PENDING: '待发送',
    SENT: '已发送',
    ACCEPTED: '已接受',
    DECLINED: '已拒绝',
    EXPIRED: '已过期',
    total: '总数'
  }
  return map[key] || key
}

function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

onMounted(() => {
  loadAll()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.stat-card {
  text-align: center;
  padding: 20px 10px;
}
.stat-value {
  font-size: 28px;
  font-weight: bold;
  color: #409eff;
}
.stat-label {
  font-size: 14px;
  color: #909399;
  margin-top: 8px;
}
.metric-cell {
  border: 1px solid #ebeef5;
  border-radius: 4px;
  padding: 12px;
  text-align: center;
  margin-bottom: 10px;
  background: #fafafa;
}
.metric-value {
  font-size: 22px;
  font-weight: bold;
  color: #303133;
}
.metric-label {
  font-size: 12px;
  color: #909399;
  margin-top: 6px;
}
</style>
