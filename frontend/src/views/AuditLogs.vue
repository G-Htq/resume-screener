<template>
  <div class="audit-log-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>操作审计日志</span>
          <div>
            <el-select
              v-model="filterOperation"
              placeholder="操作类型"
              clearable
              style="width: 200px; margin-right: 10px"
              @change="loadLogs"
            >
              <el-option
                v-for="op in operationOptions"
                :key="op.value"
                :label="op.label"
                :value="op.value"
              />
            </el-select>
            <el-button @click="loadLogs" :loading="loading">
              <el-icon><Refresh /></el-icon>
              刷新
            </el-button>
          </div>
        </div>
      </template>

      <el-alert
        title="审计说明"
        type="info"
        :closable="false"
        style="margin-bottom: 20px"
      >
        <template #default>
          <p>审计日志覆盖：下载、导出、解密、批量查询、状态纠错、同步重放、密钥读写、登录登出等敏感操作。</p>
          <p>审计日志为 append-only，不可修改、不可删除。失败操作同样会被记录。</p>
        </template>
      </el-alert>

      <el-table :data="logs" v-loading="loading" style="width: 100%">
        <el-table-column label="时间" width="180">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180">
          <template #default="{ row }">
            <el-tag :type="getOperationType(row.operation)" size="small">
              {{ row.operation }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="100">
          <template #default="{ row }">
            <el-tag :type="row.result === 'SUCCESS' ? 'success' : 'danger'" size="small">
              {{ row.result }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作人" width="160">
          <template #default="{ row }">
            <div>{{ row.operatorName || '-' }}</div>
            <div style="font-size: 12px; color: #909399">{{ row.operatorIp || '' }}</div>
          </template>
        </el-table-column>
        <el-table-column label="目标" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.targetType">
              {{ row.targetType }}
              <span v-if="row.targetId" style="color: #909399">#{{ row.targetId }}</span>
            </span>
            <span v-if="row.targetDesc" style="color: #606266; margin-left: 8px">
              {{ row.targetDesc }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="参数" min-width="280" show-overflow-tooltip>
          <template #default="{ row }">
            <code style="font-size: 12px; color: #606266">{{ row.params || '-' }}</code>
          </template>
        </el-table-column>
        <el-table-column label="错误" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.errorMessage" style="color: #f56c6c">{{ row.errorMessage }}</span>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="追踪 ID" width="160" show-overflow-tooltip>
          <template #default="{ row }">
            <code style="font-size: 12px; color: #909399">{{ row.traceId || '-' }}</code>
          </template>
        </el-table-column>
      </el-table>

      <div style="margin-top: 20px; display: flex; justify-content: flex-end">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="pageSize"
          :total="total"
          :page-sizes="[20, 50, 100, 200]"
          layout="total, sizes, prev, pager, next"
          @size-change="loadLogs"
          @current-change="loadLogs"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { auditApi } from '../api'

interface AuditLog {
  id: number
  operation: string
  result: string
  operatorId?: number
  operatorName?: string
  operatorIp?: string
  targetType?: string
  targetId?: number
  targetDesc?: string
  businessId?: number
  businessType?: string
  params?: string
  errorMessage?: string
  traceId?: string
  createdAt: string
}

const logs = ref<AuditLog[]>([])
const loading = ref(false)
const filterOperation = ref('')
const page = ref(1)
const pageSize = ref(20)
const total = ref(0)

const operationOptions = [
  { label: '下载', value: 'DOWNLOAD' },
  { label: '导出', value: 'EXPORT' },
  { label: '解密查看', value: 'DECRYPT' },
  { label: '批量查询', value: 'BATCH_QUERY' },
  { label: '状态纠错', value: 'STATE_CORRECTION' },
  { label: '同步重放', value: 'SYNC_REPLAY' },
  { label: '密钥读取', value: 'SECRET_ACCESS' },
  { label: '密钥写入', value: 'SECRET_UPDATE' },
  { label: '登录', value: 'LOGIN' },
  { label: '登出', value: 'LOGOUT' },
  { label: '数据范围变更', value: 'DATA_RANGE_CHANGE' }
]

async function loadLogs() {
  loading.value = true
  try {
    const params: any = {
      page: page.value - 1,
      size: pageSize.value
    }
    if (filterOperation.value) params.operation = filterOperation.value
    const res = await auditApi.list(params)
    const data = (res as any).data
    logs.value = data?.content || []
    total.value = data?.totalElements || 0
  } catch (e: any) {
    ElMessage.error('加载审计日志失败：' + (e?.message || ''))
  } finally {
    loading.value = false
  }
}

function getOperationType(op: string) {
  const map: Record<string, string> = {
    DOWNLOAD: 'primary',
    EXPORT: 'warning',
    DECRYPT: 'danger',
    BATCH_QUERY: 'info',
    STATE_CORRECTION: 'warning',
    SYNC_REPLAY: 'info',
    SECRET_ACCESS: 'danger',
    SECRET_UPDATE: 'danger',
    LOGIN: 'success',
    LOGOUT: 'info',
    DATA_RANGE_CHANGE: 'danger'
  }
  return map[op] || 'info'
}

function formatTime(t: string) {
  if (!t) return '-'
  return t.replace('T', ' ').substring(0, 19)
}

onMounted(() => {
  loadLogs()
})
</script>

<style scoped>
.audit-log-page {
  padding: 20px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
