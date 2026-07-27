<template>
  <div class="interviews-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>面试管理</span>
          <div>
            <el-input
              v-model="searchCpId"
              placeholder="输入候选人岗位ID查询"
              style="width: 220px; margin-right: 10px"
              clearable
              @keyup.enter="loadByCp"
            />
            <el-select
              v-model="filterStatus"
              placeholder="状态过滤"
              clearable
              style="width: 140px; margin-right: 10px"
              @change="applyFilter"
            >
              <el-option
                v-for="opt in statusOptions"
                :key="opt.value"
                :label="opt.label"
                :value="opt.value"
              />
            </el-select>
            <el-button type="primary" @click="openScheduleDialog">安排面试</el-button>
          </div>
        </div>
      </template>

      <el-table
        :data="filteredInterviews"
        v-loading="loading"
        style="width: 100%"
        @row-click="openDetail"
        highlight-current-row
      >
        <el-table-column prop="candidatePositionId" label="候选人岗位ID" width="130" />
        <el-table-column prop="round" label="面试轮次" width="100" />
        <el-table-column prop="interviewType" label="面试类型" width="110">
          <template #default="{ row }">
            <el-tag :type="interviewTypeTag(row.interviewType)">
              {{ interviewTypeText(row.interviewType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="scheduledStart" label="开始时间" width="170">
          <template #default="{ row }">{{ formatTime(row.scheduledStart) }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="statusTag(row.status)">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="location" label="地点" min-width="160" show-overflow-tooltip />
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row, $event }">
            <div @click.stop>
              <el-button
                v-if="row.status === 'SCHEDULED'"
                size="small"
                type="primary"
                @click="openReschedule(row)"
              >改期</el-button>
              <el-button
                v-if="row.status === 'SCHEDULED'"
                size="small"
                type="danger"
                @click="openCancel(row)"
              >取消</el-button>
              <el-button
                v-if="row.status === 'COMPLETED'"
                size="small"
                @click="openDetail(row)"
              >查看评价</el-button>
              <el-button
                v-if="row.status === 'COMPLETED'"
                size="small"
                type="success"
                @click="openDecide(row)"
              >综合决策</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="!interviews.length && !loading" class="empty-tip">
        暂无面试数据，请按候选人岗位ID查询或安排新面试
      </div>
    </el-card>

    <!-- 安排面试对话框 -->
    <el-dialog v-model="showScheduleDialog" title="安排面试" width="600">
      <el-form :model="scheduleForm" label-width="120px">
        <el-form-item label="候选人岗位ID" required>
          <el-input-number v-model="scheduleForm.candidatePositionId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="面试轮次" required>
          <el-input-number v-model="scheduleForm.round" :min="1" :max="10" style="width: 100%" />
        </el-form-item>
        <el-form-item label="面试类型" required>
          <el-select v-model="scheduleForm.interviewType" style="width: 100%">
            <el-option label="现场" value="ONSITE" />
            <el-option label="电话" value="PHONE" />
            <el-option label="视频" value="VIDEO" />
          </el-select>
        </el-form-item>
        <el-form-item label="开始时间" required>
          <el-date-picker
            v-model="scheduleForm.scheduledStart"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择开始时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="结束时间" required>
          <el-date-picker
            v-model="scheduleForm.scheduledEnd"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择结束时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="地点">
          <el-input v-model="scheduleForm.location" placeholder="面试地点或会议链接" />
        </el-form-item>
        <el-form-item label="面试官ID">
          <el-select
            v-model="scheduleForm.interviewerIds"
            multiple
            filterable
            allow-create
            default-first-option
            placeholder="输入面试官ID后回车"
            style="width: 100%"
          >
            <el-option
              v-for="id in scheduleForm.interviewerIds"
              :key="id"
              :label="String(id)"
              :value="id"
            />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showScheduleDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitSchedule">保存</el-button>
      </template>
    </el-dialog>

    <!-- 改期对话框 -->
    <el-dialog v-model="showRescheduleDialog" title="改期" width="500">
      <el-form :model="rescheduleForm" label-width="100px">
        <el-form-item label="开始时间" required>
          <el-date-picker
            v-model="rescheduleForm.scheduledStart"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择开始时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="结束时间" required>
          <el-date-picker
            v-model="rescheduleForm.scheduledEnd"
            type="datetime"
            value-format="YYYY-MM-DDTHH:mm:ss"
            placeholder="选择结束时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="原因">
          <el-input v-model="rescheduleForm.reason" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showRescheduleDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitReschedule">确认改期</el-button>
      </template>
    </el-dialog>

    <!-- 取消对话框 -->
    <el-dialog v-model="showCancelDialog" title="取消面试" width="500">
      <el-form :model="cancelForm" label-width="80px">
        <el-form-item label="取消原因" required>
          <el-input v-model="cancelForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCancelDialog = false">关闭</el-button>
        <el-button type="danger" :loading="submitting" @click="submitCancel">确认取消</el-button>
      </template>
    </el-dialog>

    <!-- 综合决策对话框 -->
    <el-dialog v-model="showDecideDialog" title="综合决策" width="500">
      <el-form :model="decideForm" label-width="80px">
        <el-form-item label="决策" required>
          <el-radio-group v-model="decideForm.decision">
            <el-radio value="PASS">通过</el-radio>
            <el-radio value="FAIL">不通过</el-radio>
            <el-radio value="PENDING">待定</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="评语">
          <el-input v-model="decideForm.comment" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showDecideDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitDecide">提交</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="showDetailDrawer" :title="`面试详情 #${currentInterview?.id}`" size="60%">
      <div v-if="currentInterview" class="detail-content">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="候选人岗位ID">{{ currentInterview.candidatePositionId }}</el-descriptions-item>
          <el-descriptions-item label="面试轮次">{{ currentInterview.round }}</el-descriptions-item>
          <el-descriptions-item label="面试类型">{{ interviewTypeText(currentInterview.interviewType) }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag :type="statusTag(currentInterview.status)">{{ statusText(currentInterview.status) }}</el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="开始时间">{{ formatTime(currentInterview.scheduledStart) }}</el-descriptions-item>
          <el-descriptions-item label="结束时间">{{ formatTime(currentInterview.scheduledEnd) }}</el-descriptions-item>
          <el-descriptions-item label="地点" :span="2">{{ currentInterview.location || '-' }}</el-descriptions-item>
        </el-descriptions>

        <el-tabs v-model="detailTab" style="margin-top: 16px">
          <el-tab-pane label="参与者" name="participants">
            <el-table :data="participants" v-loading="loadingDetail" size="small">
              <el-table-column prop="interviewerId" label="面试官ID" />
              <el-table-column prop="confirmed" label="确认状态">
                <template #default="{ row }">
                  <el-tag :type="row.confirmed ? 'success' : 'info'">
                    {{ row.confirmed ? '已确认' : '待确认' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="evaluated" label="已评价">
                <template #default="{ row }">
                  <el-tag :type="row.evaluated ? 'success' : 'warning'">
                    {{ row.evaluated ? '已评价' : '未评价' }}
                  </el-tag>
                </template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="评价列表" name="evaluations">
            <el-table :data="evaluations" v-loading="loadingDetail" size="small">
              <el-table-column prop="interviewerId" label="面试官ID" width="100" />
              <el-table-column prop="rating" label="评分" width="80" />
              <el-table-column prop="decision" label="决策" width="90">
                <template #default="{ row }">
                  <el-tag :type="decisionTag(row.decision)">{{ decisionText(row.decision) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="comment" label="评语" show-overflow-tooltip />
              <el-table-column prop="submittedAt" label="提交时间" width="160">
                <template #default="{ row }">{{ formatTime(row.submittedAt) }}</template>
              </el-table-column>
            </el-table>
          </el-tab-pane>

          <el-tab-pane label="提交评价" name="submitEval">
            <el-form :model="evalForm" label-width="80px">
              <el-form-item label="面试官ID" required>
                <el-input-number v-model="evalForm.interviewerId" :min="1" style="width: 100%" />
              </el-form-item>
              <el-form-item label="评分" required>
                <el-rate v-model="evalForm.rating" :max="5" />
              </el-form-item>
              <el-form-item label="决策" required>
                <el-radio-group v-model="evalForm.decision">
                  <el-radio value="PASS">通过</el-radio>
                  <el-radio value="FAIL">不通过</el-radio>
                  <el-radio value="PENDING">待定</el-radio>
                </el-radio-group>
              </el-form-item>
              <el-form-item label="评语">
                <el-input v-model="evalForm.comment" type="textarea" :rows="3" />
              </el-form-item>
              <el-form-item>
                <el-button type="primary" :loading="submitting" @click="submitEvaluation">提交评价</el-button>
              </el-form-item>
            </el-form>
          </el-tab-pane>

          <el-tab-pane label="变更日志" name="logs">
            <el-timeline v-loading="loadingDetail">
              <el-timeline-item
                v-for="log in changeLogs"
                :key="log.id"
                :timestamp="formatTime(log.createdAt)"
                :type="logType(log.changeType)"
              >
                <h4>{{ log.changeType }}</h4>
                <p>{{ log.description || log.reason || '-' }}</p>
                <p v-if="log.operatorId" style="color: #909399; font-size: 12px">操作人: {{ log.operatorId }}</p>
              </el-timeline-item>
              <div v-if="!changeLogs.length && !loadingDetail" class="empty-tip">暂无日志</div>
            </el-timeline>
          </el-tab-pane>
        </el-tabs>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { interviewV2Api } from '../api'

const loading = ref(false)
const loadingDetail = ref(false)
const submitting = ref(false)

const interviews = ref<any[]>([])
const searchCpId = ref<number | null>(null)
const filterStatus = ref('')

const statusOptions = [
  { label: '已安排', value: 'SCHEDULED' },
  { label: '进行中', value: 'IN_PROGRESS' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '已取消', value: 'CANCELLED' },
  { label: '未到岗', value: 'NO_SHOW' }
]

const filteredInterviews = computed(() => {
  if (!filterStatus.value) return interviews.value
  return interviews.value.filter(i => i.status === filterStatus.value)
})

function applyFilter() {
  // 仅触发 computed 重算
}

async function loadByCp() {
  if (!searchCpId.value) {
    ElMessage.warning('请输入候选人岗位ID')
    return
  }
  loading.value = true
  try {
    const res = await interviewV2Api.byCandidatePosition(searchCpId.value)
    interviews.value = Array.isArray(res) ? res : (res?.data || [])
    ElMessage.success(`查询到 ${interviews.value.length} 条面试记录`)
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '查询失败')
  } finally {
    loading.value = false
  }
}

// 安排面试
const showScheduleDialog = ref(false)
const scheduleForm = reactive({
  candidatePositionId: undefined as number | undefined,
  round: 1,
  interviewType: 'ONSITE',
  scheduledStart: '',
  scheduledEnd: '',
  location: '',
  interviewerIds: [] as number[]
})

function openScheduleDialog() {
  Object.assign(scheduleForm, {
    candidatePositionId: searchCpId.value || undefined,
    round: 1,
    interviewType: 'ONSITE',
    scheduledStart: '',
    scheduledEnd: '',
    location: '',
    interviewerIds: []
  })
  showScheduleDialog.value = true
}

async function submitSchedule() {
  if (!scheduleForm.candidatePositionId || !scheduleForm.scheduledStart || !scheduleForm.scheduledEnd) {
    ElMessage.warning('请填写完整必填项')
    return
  }
  submitting.value = true
  try {
    await interviewV2Api.schedule({
      candidatePositionId: scheduleForm.candidatePositionId,
      round: scheduleForm.round,
      interviewType: scheduleForm.interviewType,
      scheduledStart: scheduleForm.scheduledStart,
      scheduledEnd: scheduleForm.scheduledEnd,
      location: scheduleForm.location,
      interviewerIds: scheduleForm.interviewerIds
    })
    ElMessage.success('面试已安排')
    showScheduleDialog.value = false
    if (searchCpId.value === scheduleForm.candidatePositionId) {
      await loadByCp()
    } else {
      searchCpId.value = scheduleForm.candidatePositionId
      await loadByCp()
    }
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '安排失败')
  } finally {
    submitting.value = false
  }
}

// 改期
const showRescheduleDialog = ref(false)
const rescheduleForm = reactive({
  id: 0,
  scheduledStart: '',
  scheduledEnd: '',
  reason: ''
})

function openReschedule(row: any) {
  rescheduleForm.id = row.id
  rescheduleForm.scheduledStart = ''
  rescheduleForm.scheduledEnd = ''
  rescheduleForm.reason = ''
  showRescheduleDialog.value = true
}

async function submitReschedule() {
  if (!rescheduleForm.scheduledStart || !rescheduleForm.scheduledEnd) {
    ElMessage.warning('请选择时间')
    return
  }
  submitting.value = true
  try {
    await interviewV2Api.reschedule(rescheduleForm.id, {
      scheduledStart: rescheduleForm.scheduledStart,
      scheduledEnd: rescheduleForm.scheduledEnd,
      reason: rescheduleForm.reason
    })
    ElMessage.success('改期成功')
    showRescheduleDialog.value = false
    await loadByCp()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '改期失败')
  } finally {
    submitting.value = false
  }
}

// 取消
const showCancelDialog = ref(false)
const cancelForm = reactive({ id: 0, reason: '' })

function openCancel(row: any) {
  cancelForm.id = row.id
  cancelForm.reason = ''
  showCancelDialog.value = true
}

async function submitCancel() {
  if (!cancelForm.reason) {
    ElMessage.warning('请填写取消原因')
    return
  }
  try {
    await ElMessageBox.confirm('确认取消此面试？', '提示', { type: 'warning' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await interviewV2Api.cancel(cancelForm.id, { reason: cancelForm.reason })
    ElMessage.success('面试已取消')
    showCancelDialog.value = false
    await loadByCp()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '取消失败')
  } finally {
    submitting.value = false
  }
}

// 综合决策
const showDecideDialog = ref(false)
const decideForm = reactive({ id: 0, decision: 'PASS', comment: '' })

function openDecide(row: any) {
  decideForm.id = row.id
  decideForm.decision = 'PASS'
  decideForm.comment = ''
  showDecideDialog.value = true
}

async function submitDecide() {
  submitting.value = true
  try {
    await interviewV2Api.decide(decideForm.id, {
      decision: decideForm.decision,
      comment: decideForm.comment
    })
    ElMessage.success('决策已提交')
    showDecideDialog.value = false
    await loadByCp()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '决策失败')
  } finally {
    submitting.value = false
  }
}

// 详情抽屉
const showDetailDrawer = ref(false)
const currentInterview = ref<any>(null)
const detailTab = ref('participants')
const participants = ref<any[]>([])
const evaluations = ref<any[]>([])
const changeLogs = ref<any[]>([])

async function openDetail(row: any) {
  currentInterview.value = row
  showDetailDrawer.value = true
  detailTab.value = 'participants'
  await loadDetailData(row.id)
}

async function loadDetailData(id: number) {
  loadingDetail.value = true
  try {
    const [ps, evs, logs] = await Promise.all([
      interviewV2Api.listParticipants(id).catch(() => []),
      interviewV2Api.listEvaluations(id).catch(() => []),
      interviewV2Api.listChangeLogs(id).catch(() => [])
    ])
    participants.value = Array.isArray(ps) ? ps : (ps?.data || [])
    evaluations.value = Array.isArray(evs) ? evs : (evs?.data || [])
    changeLogs.value = Array.isArray(logs) ? logs : (logs?.data || [])
  } finally {
    loadingDetail.value = false
  }
}

// 提交评价
const evalForm = reactive({
  interviewerId: undefined as number | undefined,
  rating: 0,
  decision: 'PENDING',
  comment: ''
})

async function submitEvaluation() {
  if (!currentInterview.value) return
  if (!evalForm.interviewerId || !evalForm.rating) {
    ElMessage.warning('请填写面试官ID与评分')
    return
  }
  submitting.value = true
  try {
    await interviewV2Api.submitEvaluation(currentInterview.value.id, {
      interviewerId: evalForm.interviewerId,
      rating: evalForm.rating,
      decision: evalForm.decision,
      comment: evalForm.comment
    })
    ElMessage.success('评价已提交')
    evalForm.interviewerId = undefined
    evalForm.rating = 0
    evalForm.decision = 'PENDING'
    evalForm.comment = ''
    await loadDetailData(currentInterview.value.id)
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '提交评价失败')
  } finally {
    submitting.value = false
  }
}

// 工具方法
function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

function statusText(status: string) {
  const map: Record<string, string> = {
    SCHEDULED: '已安排',
    IN_PROGRESS: '进行中',
    COMPLETED: '已完成',
    CANCELLED: '已取消',
    NO_SHOW: '未到岗'
  }
  return map[status] || status
}

function statusTag(status: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    SCHEDULED: 'info',
    IN_PROGRESS: 'warning',
    COMPLETED: 'success',
    CANCELLED: 'danger',
    NO_SHOW: 'danger'
  }
  return map[status] || ''
}

function interviewTypeText(t: string) {
  const map: Record<string, string> = { ONSITE: '现场', PHONE: '电话', VIDEO: '视频' }
  return map[t] || t
}

function interviewTypeTag(t: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    ONSITE: 'success',
    PHONE: 'info',
    VIDEO: 'warning'
  }
  return map[t] || ''
}

function decisionText(d: string) {
  const map: Record<string, string> = { PASS: '通过', FAIL: '不通过', PENDING: '待定' }
  return map[d] || d
}

function decisionTag(d: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    PASS: 'success',
    FAIL: 'danger',
    PENDING: 'warning'
  }
  return map[d] || ''
}

function logType(t: string): 'primary' | 'success' | 'warning' | 'danger' | 'info' {
  if (!t) return 'info'
  if (t.includes('CANCEL')) return 'danger'
  if (t.includes('RESCHEDULE')) return 'warning'
  if (t.includes('COMPLETE')) return 'success'
  return 'primary'
}

onMounted(() => {
  // 初始无数据，等用户输入候选人岗位ID或安排新面试
})
</script>

<style scoped>
.interviews-page {
  padding: 0;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.empty-tip {
  text-align: center;
  padding: 32px 0;
  color: #909399;
  font-size: 14px;
}
.detail-content {
  padding: 0 16px 16px;
}
</style>
