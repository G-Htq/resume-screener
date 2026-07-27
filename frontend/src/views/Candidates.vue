<template>
  <div class="candidates-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>候选人管理</span>
          <div>
            <el-input
              v-model="searchKeyword"
              placeholder="搜索姓名/手机/邮箱"
              clearable
              style="width: 220px; margin-right: 10px"
              @keyup.enter="loadList"
              @clear="loadList"
            />
            <el-switch
              v-model="filterBlacklisted"
              active-text="仅黑名单"
              inactive-text="全部"
              style="margin-right: 10px"
              @change="loadList"
            />
            <el-button type="primary" @click="openCreateDialog">新增候选人</el-button>
          </div>
        </div>
      </template>

      <el-table
        :data="list"
        v-loading="loading"
        style="width: 100%"
        @row-click="openDetail"
        highlight-current-row
      >
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column prop="phone" label="手机" width="140" />
        <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
        <el-table-column prop="source" label="来源" width="120">
          <template #default="{ row }">{{ row.source || '-' }}</template>
        </el-table-column>
        <el-table-column label="黑名单" width="100">
          <template #default="{ row }">
            <el-tag :type="row.blacklisted ? 'danger' : 'success'">
              {{ row.blacklisted ? '黑名单' : '正常' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="180">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row, $event }">
            <el-button
              size="small"
              :type="row.blacklisted ? 'success' : 'danger'"
              @click.stop="toggleBlacklist(row)"
            >
              {{ row.blacklisted ? '取消黑名单' : '加入黑名单' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detailVisible" title="候选人详情" size="60%" destroy-on-close>
      <div v-loading="detailLoading">
        <el-descriptions title="基本信息" :column="2" border>
          <el-descriptions-item label="姓名">{{ detail?.name || '-' }}</el-descriptions-item>
          <el-descriptions-item label="手机">{{ detail?.phone || '-' }}</el-descriptions-item>
          <el-descriptions-item label="邮箱">{{ detail?.email || '-' }}</el-descriptions-item>
          <el-descriptions-item label="来源">{{ detail?.source || '-' }}</el-descriptions-item>
          <el-descriptions-item label="黑名单状态">
            <el-tag :type="detail?.blacklisted ? 'danger' : 'success'">
              {{ detail?.blacklisted ? '黑名单' : '正常' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="黑名单原因">{{ detail?.blacklistReason || '-' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ formatTime(detail?.createdAt) }}</el-descriptions-item>
        </el-descriptions>

        <h3 style="margin: 20px 0 10px">岗位流程</h3>
        <el-table
          :data="positions"
          v-loading="positionsLoading"
          border
          highlight-current-row
          @current-change="onSelectPosition"
          style="width: 100%"
        >
          <el-table-column prop="id" label="ID" width="80" />
          <el-table-column prop="positionName" label="岗位名称" min-width="180" show-overflow-tooltip>
            <template #default="{ row }">{{ row.positionName || row.position?.name || '-' }}</template>
          </el-table-column>
          <el-table-column prop="stage" label="阶段" width="120">
            <template #default="{ row }">
              <el-tag>{{ row.stage || '-' }}</el-tag>
            </template>
          </el-table-column>
          <el-table-column label="是否拒绝" width="100">
            <template #default="{ row }">
              <el-tag :type="row.rejected ? 'danger' : 'success'">
                {{ row.rejected ? '已拒绝' : '进行中' }}
              </el-tag>
            </template>
          </el-table-column>
          <el-table-column label="创建时间" width="180">
            <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
          </el-table-column>
        </el-table>

        <h3 style="margin: 20px 0 10px">阶段转换日志</h3>
        <el-timeline v-loading="logsLoading">
          <el-timeline-item
            v-for="log in logs"
            :key="log.id"
            :timestamp="formatTime(log.createdAt || log.transitionAt)"
            :type="getLogType(log)"
          >
            <h4>{{ log.fromStage || '起始' }} → {{ log.toStage || log.stage || '-' }}</h4>
            <p v-if="log.reason">原因：{{ log.reason }}</p>
            <p v-if="log.operator">操作人：{{ log.operator }}</p>
          </el-timeline-item>
          <el-empty v-if="!logsLoading && logs.length === 0" description="请选择上方岗位流程查看日志" />
        </el-timeline>
      </div>
    </el-drawer>

    <!-- 新增候选人对话框 -->
    <el-dialog v-model="createDialogVisible" title="新增候选人" width="500">
      <el-form :model="createForm" label-width="80px">
        <el-form-item label="姓名" required>
          <el-input v-model="createForm.name" placeholder="请输入姓名" />
        </el-form-item>
        <el-form-item label="手机">
          <el-input v-model="createForm.phone" placeholder="请输入手机号" />
        </el-form-item>
        <el-form-item label="邮箱">
          <el-input v-model="createForm.email" placeholder="请输入邮箱" />
        </el-form-item>
        <el-form-item label="来源">
          <el-input v-model="createForm.source" placeholder="如：内推、邮件、招聘网站" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>

    <!-- 黑名单原因对话框 -->
    <el-dialog v-model="blacklistDialogVisible" title="加入黑名单" width="450">
      <el-form :model="blacklistForm" label-width="100px">
        <el-form-item label="候选人">
          <span>{{ blacklistTarget?.name }}</span>
        </el-form-item>
        <el-form-item label="黑名单原因" required>
          <el-input
            v-model="blacklistForm.reason"
            type="textarea"
            :rows="4"
            placeholder="请输入拉黑原因"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="blacklistDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="confirmBlacklist">确认拉黑</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { candidateApi } from '../api'

const list = ref<any[]>([])
const loading = ref(false)
const searchKeyword = ref('')
const filterBlacklisted = ref(false)

const detailVisible = ref(false)
const detailLoading = ref(false)
const detail = ref<any>(null)
const positions = ref<any[]>([])
const positionsLoading = ref(false)
const selectedPosition = ref<any>(null)
const logs = ref<any[]>([])
const logsLoading = ref(false)

const createDialogVisible = ref(false)
const createForm = reactive({
  name: '',
  phone: '',
  email: '',
  source: ''
})
const submitting = ref(false)

const blacklistDialogVisible = ref(false)
const blacklistTarget = ref<any>(null)
const blacklistForm = reactive({ reason: '' })

async function loadList() {
  loading.value = true
  try {
    const params: { keyword?: string; blacklisted?: boolean } = {}
    if (searchKeyword.value) params.keyword = searchKeyword.value
    if (filterBlacklisted.value) params.blacklisted = true
    const res = await candidateApi.list(params) as any
    list.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function openDetail(row: any) {
  detailVisible.value = true
  detailLoading.value = true
  detail.value = null
  positions.value = []
  logs.value = []
  selectedPosition.value = null
  try {
    detail.value = await candidateApi.get(row.id)
    positionsLoading.value = true
    const ps = await candidateApi.listCandidatePositions({ candidateId: row.id }) as any
    positions.value = Array.isArray(ps) ? ps : (ps?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载详情失败')
  } finally {
    detailLoading.value = false
    positionsLoading.value = false
  }
}

async function onSelectPosition(row: any) {
  if (!row) return
  selectedPosition.value = row
  logs.value = []
  logsLoading.value = true
  try {
    const res = await candidateApi.listLogs(row.id) as any
    logs.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载日志失败')
  } finally {
    logsLoading.value = false
  }
}

function openCreateDialog() {
  createForm.name = ''
  createForm.phone = ''
  createForm.email = ''
  createForm.source = ''
  createDialogVisible.value = true
}

async function submitCreate() {
  if (!createForm.name) {
    ElMessage.warning('请输入姓名')
    return
  }
  submitting.value = true
  try {
    await candidateApi.create({ ...createForm })
    ElMessage.success('新增成功')
    createDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '新增失败')
  } finally {
    submitting.value = false
  }
}

function toggleBlacklist(row: any) {
  if (row.blacklisted) {
    ElMessageBox.confirm(`确认将「${row.name}」从黑名单移出？`, '取消黑名单', {
      type: 'warning'
    })
      .then(async () => {
        try {
          await candidateApi.unblacklist(row.id)
          ElMessage.success('已移出黑名单')
          loadList()
        } catch (e: any) {
          ElMessage.error(e.response?.data?.message || e.message || '操作失败')
        }
      })
      .catch(() => {})
  } else {
    blacklistTarget.value = row
    blacklistForm.reason = ''
    blacklistDialogVisible.value = true
  }
}

async function confirmBlacklist() {
  if (!blacklistForm.reason) {
    ElMessage.warning('请输入拉黑原因')
    return
  }
  if (!blacklistTarget.value) return
  submitting.value = true
  try {
    await candidateApi.blacklist(blacklistTarget.value.id, blacklistForm.reason)
    ElMessage.success('已加入黑名单')
    blacklistDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

function getLogType(log: any) {
  if (log.rejected) return 'danger'
  if (log.toStage === 'HIRED' || log.toStage === 'ONBOARDED') return 'success'
  return 'primary'
}

onMounted(() => {
  loadList()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
