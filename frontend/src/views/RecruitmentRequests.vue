<template>
  <div class="recruitment-requests-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>招聘需求</span>
          <div>
            <el-select
              v-model="filterStatus"
              placeholder="状态"
              clearable
              style="width: 140px; margin-right: 10px"
              @change="loadList"
            >
              <el-option
                v-for="s in statusOptions"
                :key="s.value"
                :label="s.label"
                :value="s.value"
              />
            </el-select>
            <el-select
              v-model="filterDepartmentId"
              placeholder="部门"
              clearable
              style="width: 180px; margin-right: 10px"
              @change="loadList"
            >
              <el-option
                v-for="dept in departments"
                :key="dept.id"
                :label="dept.deptName || dept.name"
                :value="dept.id"
              />
            </el-select>
            <el-button type="primary" @click="openCreateDialog">新建需求</el-button>
          </div>
        </div>
      </template>

      <el-table
        :data="list"
        v-loading="loading"
        style="width: 100%"
        row-key="id"
        :expand-row-keys="expandedRows"
        @expand-change="onExpandChange"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="expand-panel" v-loading="row._loading">
              <h4>变更记录</h4>
              <el-table :data="row._changes || []" border size="small">
                <el-table-column prop="changeType" label="变更类型" width="120" />
                <el-table-column prop="fromStatus" label="原状态" width="120" />
                <el-table-column prop="toStatus" label="新状态" width="120" />
                <el-table-column prop="operator" label="操作人" width="120" />
                <el-table-column prop="remark" label="备注" min-width="200" show-overflow-tooltip />
                <el-table-column label="时间" width="180">
                  <template #default="{ row: r }">{{ formatTime(r.createdAt) }}</template>
                </el-table-column>
              </el-table>
              <h4 style="margin-top: 12px">审批实例</h4>
              <el-table :data="row._approvals || []" border size="small">
                <el-table-column prop="approvalCode" label="审批编号" width="160" />
                <el-table-column prop="approver" label="审批人" width="120" />
                <el-table-column prop="result" label="结果" width="100">
                  <template #default="{ row: r }">
                    <el-tag :type="getApprovalResultType(r.result)">{{ r.result || '-' }}</el-tag>
                  </template>
                </el-table-column>
                <el-table-column prop="comment" label="意见" min-width="200" show-overflow-tooltip />
                <el-table-column label="时间" width="180">
                  <template #default="{ row: r }">{{ formatTime(r.approvedAt || r.createdAt) }}</template>
                </el-table-column>
              </el-table>
              <el-empty v-if="(row._changes?.length || 0) === 0 && (row._approvals?.length || 0) === 0" description="暂无轨迹" />
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="requestCode" label="需求编号" width="160" />
        <el-table-column label="部门" width="140">
          <template #default="{ row }">{{ row.department?.deptName || row.departmentName || '-' }}</template>
        </el-table-column>
        <el-table-column label="岗位" width="140">
          <template #default="{ row }">{{ row.position?.name || row.positionName || '-' }}</template>
        </el-table-column>
        <el-table-column prop="headcount" label="人数" width="80" />
        <el-table-column label="状态" width="120">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)">{{ getStatusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="紧急度" width="100">
          <template #default="{ row }">
            <el-tag :type="getUrgencyType(row.urgency)">{{ getUrgencyLabel(row.urgency) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="创建时间" width="180">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="280" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" v-if="row.status === 'DRAFT'" @click="submitRequest(row)">提交</el-button>
            <el-button size="small" type="warning" v-if="row.status === 'SUBMITTED'" @click="openApprovalDialog(row)">启动审批</el-button>
            <el-button size="small" v-if="row.status === 'SUBMITTED'" @click="cancelRequest(row)">取消</el-button>
            <el-button size="small" type="success" v-if="row.status === 'APPROVED'" @click="convertRequest(row)">转计划</el-button>
            <el-button size="small" type="danger" v-if="!isTerminal(row.status)" @click="closeRequest(row)">关闭</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新建需求对话框 -->
    <el-dialog v-model="createDialogVisible" title="新建招聘需求" width="600">
      <el-form :model="createForm" label-width="100px">
        <el-form-item label="需求编号" required>
          <el-input v-model="createForm.requestCode" placeholder="如：RR-2026-001" />
        </el-form-item>
        <el-form-item label="部门" required>
          <el-select v-model="createForm.departmentId" placeholder="选择部门" style="width: 100%">
            <el-option
              v-for="dept in departments"
              :key="dept.id"
              :label="dept.deptName || dept.name"
              :value="dept.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位" required>
          <el-select v-model="createForm.positionId" placeholder="选择岗位" style="width: 100%">
            <el-option
              v-for="pos in positions"
              :key="pos.id"
              :label="pos.name || pos.positionName"
              :value="pos.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="人数" required>
          <el-input-number v-model="createForm.headcount" :min="1" />
        </el-form-item>
        <el-form-item label="紧急度">
          <el-select v-model="createForm.urgency" style="width: 100%">
            <el-option label="普通" value="NORMAL" />
            <el-option label="紧急" value="URGENT" />
            <el-option label="非常紧急" value="Critical" />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="createForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>

    <!-- 启动审批对话框 -->
    <el-dialog v-model="approvalDialogVisible" title="启动审批" width="500">
      <el-form :model="approvalForm" label-width="100px">
        <el-form-item label="需求编号">
          <span>{{ approvalTarget?.requestCode }}</span>
        </el-form-item>
        <el-form-item label="审批载荷" required>
          <el-input
            v-model="approvalForm.payload"
            type="textarea"
            :rows="4"
            placeholder="请输入审批载荷（JSON 或文本）"
          />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="approvalDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="confirmStartApproval">启动审批</el-button>
      </template>
    </el-dialog>

    <!-- 转计划对话框 -->
    <el-dialog v-model="convertDialogVisible" title="转招聘计划" width="450">
      <el-form :model="convertForm" label-width="120px">
        <el-form-item label="需求编号">
          <span>{{ convertTarget?.requestCode }}</span>
        </el-form-item>
        <el-form-item label="目标计划ID">
          <el-input-number v-model="convertForm.targetPlanId" :min="0" placeholder="留空则新建" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="convertDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="confirmConvert">确认转计划</el-button>
      </template>
    </el-dialog>

    <!-- 取消需求对话框 -->
    <el-dialog v-model="cancelDialogVisible" title="取消需求" width="450">
      <el-form :model="cancelForm" label-width="100px">
        <el-form-item label="需求编号">
          <span>{{ cancelTarget?.requestCode }}</span>
        </el-form-item>
        <el-form-item label="取消原因" required>
          <el-input v-model="cancelForm.reason" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="cancelDialogVisible = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="confirmCancel">确认取消</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { recruitmentRequestApi, organizationApi, manpowerApi } from '../api'

const list = ref<any[]>([])
const loading = ref(false)
const expandedRows = ref<string[]>([])

const filterStatus = ref('')
const filterDepartmentId = ref<number | null>(null)

const departments = ref<any[]>([])
const positions = ref<any[]>([])

const statusOptions = [
  { value: 'DRAFT', label: '草稿' },
  { value: 'SUBMITTED', label: '已提交' },
  { value: 'APPROVING', label: '审批中' },
  { value: 'APPROVED', label: '已批准' },
  { value: 'REJECTED', label: '已驳回' },
  { value: 'CONVERTED', label: '已转计划' },
  { value: 'CLOSED', label: '已关闭' },
  { value: 'CANCELLED', label: '已取消' }
]

const createDialogVisible = ref(false)
const createForm = reactive({
  requestCode: '',
  departmentId: null as number | null,
  positionId: null as number | null,
  headcount: 1,
  urgency: 'NORMAL',
  description: ''
})
const submitting = ref(false)

const approvalDialogVisible = ref(false)
const approvalTarget = ref<any>(null)
const approvalForm = reactive({ payload: '' })

const convertDialogVisible = ref(false)
const convertTarget = ref<any>(null)
const convertForm = reactive({ targetPlanId: undefined as number | undefined })

const cancelDialogVisible = ref(false)
const cancelTarget = ref<any>(null)
const cancelForm = reactive({ reason: '' })

async function loadDepartments() {
  try {
    const res = await organizationApi.listDepartments() as any
    departments.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e) {
    /* ignore */
  }
}

async function loadPositions() {
  try {
    const res = await manpowerApi.listPositions() as any
    positions.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e) {
    /* ignore */
  }
}

async function loadList() {
  loading.value = true
  try {
    const params: { status?: string; departmentId?: number } = {}
    if (filterStatus.value) params.status = filterStatus.value
    if (filterDepartmentId.value) params.departmentId = filterDepartmentId.value
    const res = await recruitmentRequestApi.list(params) as any
    list.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadExpandData(row: any) {
  row._loading = true
  try {
    const [changes, approvals] = await Promise.all([
      recruitmentRequestApi.listChanges(row.id).catch(() => []),
      recruitmentRequestApi.listApprovals(row.id).catch(() => [])
    ]) as [any, any]
    row._changes = Array.isArray(changes) ? changes : (changes?.content || [])
    row._approvals = Array.isArray(approvals) ? approvals : (approvals?.content || [])
  } finally {
    row._loading = false
  }
}

function onExpandChange(row: any, expandedRows: any[]) {
  const isExpanded = expandedRows.some((r: any) => r.id === row.id)
  if (isExpanded) {
    loadExpandData(row)
  }
}

function openCreateDialog() {
  createForm.requestCode = ''
  createForm.departmentId = null
  createForm.positionId = null
  createForm.headcount = 1
  createForm.urgency = 'NORMAL'
  createForm.description = ''
  createDialogVisible.value = true
}

async function submitCreate() {
  if (!createForm.requestCode || !createForm.departmentId || !createForm.positionId) {
    ElMessage.warning('请填写完整信息')
    return
  }
  submitting.value = true
  try {
    await recruitmentRequestApi.create({ ...createForm })
    ElMessage.success('新建成功')
    createDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '新建失败')
  } finally {
    submitting.value = false
  }
}

async function submitRequest(row: any) {
  try {
    await ElMessageBox.confirm(`确认提交需求「${row.requestCode}」？`, '提交', { type: 'warning' })
    await recruitmentRequestApi.submit(row.id)
    ElMessage.success('已提交')
    loadList()
  } catch (e: any) {
    if (e === 'cancel') return
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  }
}

function openApprovalDialog(row: any) {
  approvalTarget.value = row
  approvalForm.payload = ''
  approvalDialogVisible.value = true
}

async function confirmStartApproval() {
  if (!approvalForm.payload) {
    ElMessage.warning('请输入审批载荷')
    return
  }
  if (!approvalTarget.value) return
  submitting.value = true
  try {
    await recruitmentRequestApi.startApproval(approvalTarget.value.id, approvalForm.payload)
    ElMessage.success('审批已启动')
    approvalDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

function cancelRequest(row: any) {
  cancelTarget.value = row
  cancelForm.reason = ''
  cancelDialogVisible.value = true
}

async function confirmCancel() {
  if (!cancelForm.reason) {
    ElMessage.warning('请输入取消原因')
    return
  }
  if (!cancelTarget.value) return
  submitting.value = true
  try {
    await recruitmentRequestApi.cancel(cancelTarget.value.id, cancelForm.reason)
    ElMessage.success('已取消')
    cancelDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

function convertRequest(row: any) {
  convertTarget.value = row
  convertForm.targetPlanId = undefined
  convertDialogVisible.value = true
}

async function confirmConvert() {
  if (!convertTarget.value) return
  submitting.value = true
  try {
    await recruitmentRequestApi.convert(convertTarget.value.id, convertForm.targetPlanId)
    ElMessage.success('已转计划')
    convertDialogVisible.value = false
    loadList()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

async function closeRequest(row: any) {
  try {
    await ElMessageBox.confirm(`确认关闭需求「${row.requestCode}」？关闭后不可恢复。`, '关闭', { type: 'warning' })
    await recruitmentRequestApi.close(row.id)
    ElMessage.success('已关闭')
    loadList()
  } catch (e: any) {
    if (e === 'cancel') return
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  }
}

function isTerminal(status: string) {
  return ['CLOSED', 'CANCELLED', 'CONVERTED', 'REJECTED'].includes(status)
}

function getStatusType(status: string) {
  switch (status) {
    case 'DRAFT': return 'info'
    case 'SUBMITTED': return ''
    case 'APPROVING': return 'warning'
    case 'APPROVED': return 'success'
    case 'REJECTED': return 'danger'
    case 'CONVERTED': return 'success'
    case 'CLOSED': return 'info'
    case 'CANCELLED': return 'info'
    default: return 'info'
  }
}

function getStatusLabel(status: string) {
  const item = statusOptions.find(o => o.value === status)
  return item ? item.label : status
}

function getUrgencyType(urgency: string) {
  switch (urgency) {
    case 'URGENT': return 'warning'
    case 'Critical': return 'danger'
    case 'NORMAL': return 'info'
    default: return 'info'
  }
}

function getUrgencyLabel(urgency: string) {
  switch (urgency) {
    case 'URGENT': return '紧急'
    case 'Critical': return '非常紧急'
    case 'NORMAL': return '普通'
    default: return urgency
  }
}

function getApprovalResultType(result: string) {
  switch (result) {
    case 'APPROVED': return 'success'
    case 'REJECTED': return 'danger'
    default: return 'info'
  }
}

function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

onMounted(() => {
  loadDepartments()
  loadPositions()
  loadList()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.expand-panel {
  padding: 10px 20px;
  background: #fafafa;
}
</style>
