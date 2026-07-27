<template>
  <div class="manpower-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>编制计划</span>
          <div>
            <el-date-picker
              v-model="yearFilter"
              type="year"
              placeholder="选择年份"
              value-format="YYYY"
              style="width: 130px; margin-right: 10px"
              @change="loadPlans"
            />
            <el-select
              v-model="statusFilter"
              placeholder="状态过滤"
              clearable
              style="width: 140px; margin-right: 10px"
              @change="loadPlans"
            >
              <el-option label="草稿" value="DRAFT" />
              <el-option label="审批中" value="APPROVING" />
              <el-option label="已审批" value="APPROVED" />
              <el-option label="已驳回" value="REJECTED" />
              <el-option label="已归档" value="ARCHIVED" />
            </el-select>
            <el-button type="primary" @click="openCreatePlanDialog">新建计划</el-button>
          </div>
        </div>
      </template>

      <el-table
        :data="plans"
        v-loading="loading"
        style="width: 100%"
        row-key="id"
        @expand-change="onExpandChange"
      >
        <el-table-column type="expand">
          <template #default="{ row }">
            <div class="expand-content">
              <div class="expand-header">
                <span>编制明细</span>
                <el-button size="small" type="primary" @click="openCreateLineDialog(row)">新增编制行</el-button>
              </div>
              <el-table
                :data="lineMap[row.id] || []"
                v-loading="loadingLines[row.id]"
                size="small"
                border
                style="margin-top: 8px"
              >
                <el-table-column prop="departmentName" label="部门" min-width="120" show-overflow-tooltip />
                <el-table-column prop="positionName" label="岗位" min-width="140" show-overflow-tooltip />
                <el-table-column prop="employmentType" label="用工类型" width="100">
                  <template #default="{ row: line }">{{ employmentTypeText(line.employmentType) }}</template>
                </el-table-column>
                <el-table-column prop="headcount" label="编制数" width="80" />
                <el-table-column prop="currentCount" label="在岗数" width="80" />
                <el-table-column prop="gapCount" label="缺口" width="70">
                  <template #default="{ row: line }">
                    <span :style="{ color: line.gapCount > 0 ? '#f56c6c' : '#67c23a' }">
                      {{ line.gapCount }}
                    </span>
                  </template>
                </el-table-column>
                <el-table-column prop="note" label="备注" min-width="140" show-overflow-tooltip />
                <el-table-column label="操作" width="100">
                  <template #default="{ row: line }">
                    <el-button size="small" link type="primary" @click="openEditLineDialog(line)">编辑</el-button>
                  </template>
                </el-table-column>
              </el-table>
              <div v-if="!(lineMap[row.id] || []).length && !loadingLines[row.id]" class="empty-tip">
                暂无编制明细
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="year" label="年份" width="80" />
        <el-table-column prop="name" label="计划名称" min-width="180" show-overflow-tooltip />
        <el-table-column prop="status" label="状态" width="110">
          <template #default="{ row }">
            <el-tag :type="planStatusTag(row.status)">{{ planStatusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="headcountTotal" label="编制总数" width="100" />
        <el-table-column prop="currentTotal" label="在岗总数" width="100" />
        <el-table-column prop="gapTotal" label="缺口总数" width="100">
          <template #default="{ row }">
            <span :style="{ color: row.gapTotal > 0 ? '#f56c6c' : '#67c23a' }">
              {{ row.gapTotal }}
            </span>
          </template>
        </el-table-column>
        <el-table-column prop="createdAt" label="创建时间" width="170">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="row.status === 'DRAFT' || row.status === 'APPROVING'"
              size="small"
              type="success"
              @click="approvePlan(row)"
            >审批</el-button>
            <el-button
              v-if="row.status !== 'APPROVED'"
              size="small"
              @click="openEditPlanDialog(row)"
            >编辑</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="!plans.length && !loading" class="empty-tip">暂无编制计划</div>
    </el-card>

    <!-- 新建/编辑计划对话框 -->
    <el-dialog v-model="showPlanDialog" :title="planForm.id ? '编辑计划' : '新建计划'" width="500">
      <el-form :model="planForm" label-width="80px">
        <el-form-item label="年份" required>
          <el-input-number v-model="planForm.year" :min="2024" :max="2035" />
        </el-form-item>
        <el-form-item label="计划名称" required>
          <el-input v-model="planForm.name" placeholder="如 2026年研发中心编制计划" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="planForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showPlanDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitPlan">保存</el-button>
      </template>
    </el-dialog>

    <!-- 新增/编辑编制行对话框 -->
    <el-dialog v-model="showLineDialog" :title="lineForm.id ? '编辑编制行' : '新增编制行'" width="560">
      <el-form :model="lineForm" label-width="100px">
        <el-form-item label="部门ID" required>
          <el-input-number v-model="lineForm.departmentId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="岗位ID">
          <el-input-number v-model="lineForm.positionId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="岗位名称" required>
          <el-input v-model="lineForm.positionName" />
        </el-form-item>
        <el-form-item label="用工类型" required>
          <el-select v-model="lineForm.employmentType" style="width: 100%">
            <el-option label="全职" value="FULL_TIME" />
            <el-option label="兼职" value="PART_TIME" />
            <el-option label="实习" value="INTERN" />
            <el-option label="外包" value="OUTSOURCE" />
          </el-select>
        </el-form-item>
        <el-form-item label="编制数" required>
          <el-input-number v-model="lineForm.headcount" :min="0" :step="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="lineForm.note" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showLineDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitLine">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { manpowerApi } from '../api'

const loading = ref(false)
const submitting = ref(false)
const loadingLines = reactive<Record<number, boolean>>({})

const plans = ref<any[]>([])
const lineMap = reactive<Record<number, any[]>>({})

const yearFilter = ref<string>(String(new Date().getFullYear()))
const statusFilter = ref('')

// 计划对话框
const showPlanDialog = ref(false)
const planForm = reactive({
  id: undefined as number | undefined,
  year: new Date().getFullYear(),
  name: '',
  description: ''
})

// 编制行对话框
const showLineDialog = ref(false)
const lineForm = reactive({
  id: undefined as number | undefined,
  planId: undefined as number | undefined,
  departmentId: undefined as number | undefined,
  positionId: undefined as number | undefined,
  positionName: '',
  employmentType: 'FULL_TIME',
  headcount: 1,
  note: ''
})

async function loadPlans() {
  loading.value = true
  try {
    const params: any = {}
    if (yearFilter.value) params.year = Number(yearFilter.value)
    if (statusFilter.value) params.status = statusFilter.value
    const res = await manpowerApi.listPlans(params)
    plans.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载编制计划失败')
  } finally {
    loading.value = false
  }
}

async function loadLines(planId: number) {
  loadingLines[planId] = true
  try {
    const res = await manpowerApi.listLines(planId)
    lineMap[planId] = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载编制明细失败')
    lineMap[planId] = []
  } finally {
    loadingLines[planId] = false
  }
}

async function onExpandChange(row: any, expanded: any[]) {
  if (expanded.length) {
    await loadLines(row.id)
  }
}

// 计划操作
function openCreatePlanDialog() {
  planForm.id = undefined
  planForm.year = Number(yearFilter.value) || new Date().getFullYear()
  planForm.name = ''
  planForm.description = ''
  showPlanDialog.value = true
}

function openEditPlanDialog(row: any) {
  planForm.id = row.id
  planForm.year = row.year
  planForm.name = row.name
  planForm.description = row.description || ''
  showPlanDialog.value = true
}

async function submitPlan() {
  if (!planForm.year || !planForm.name) {
    ElMessage.warning('请填写完整')
    return
  }
  submitting.value = true
  try {
    const payload = {
      year: planForm.year,
      name: planForm.name,
      description: planForm.description
    }
    if (planForm.id) {
      await manpowerApi.updatePlan(planForm.id, payload)
    } else {
      await manpowerApi.createPlan(payload)
    }
    ElMessage.success('保存成功')
    showPlanDialog.value = false
    await loadPlans()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '保存失败')
  } finally {
    submitting.value = false
  }
}

async function approvePlan(row: any) {
  try {
    await ElMessageBox.confirm(`确认审批通过此计划「${row.name}」？`, '提示', { type: 'warning' })
  } catch {
    return
  }
  try {
    await manpowerApi.approvePlan(row.id)
    ElMessage.success('审批成功')
    await loadPlans()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '审批失败')
  }
}

// 编制行操作
function openCreateLineDialog(row: any) {
  lineForm.id = undefined
  lineForm.planId = row.id
  lineForm.departmentId = undefined
  lineForm.positionId = undefined
  lineForm.positionName = ''
  lineForm.employmentType = 'FULL_TIME'
  lineForm.headcount = 1
  lineForm.note = ''
  showLineDialog.value = true
}

function openEditLineDialog(line: any) {
  lineForm.id = line.id
  lineForm.planId = line.planId
  lineForm.departmentId = line.departmentId
  lineForm.positionId = line.positionId
  lineForm.positionName = line.positionName || ''
  lineForm.employmentType = line.employmentType || 'FULL_TIME'
  lineForm.headcount = line.headcount ?? 0
  lineForm.note = line.note || ''
  showLineDialog.value = true
}

async function submitLine() {
  if (!lineForm.planId || !lineForm.departmentId || !lineForm.positionName) {
    ElMessage.warning('请填写完整必填项')
    return
  }
  submitting.value = true
  try {
    const payload = {
      departmentId: lineForm.departmentId,
      positionId: lineForm.positionId,
      positionName: lineForm.positionName,
      employmentType: lineForm.employmentType,
      headcount: lineForm.headcount,
      note: lineForm.note
    }
    if (lineForm.id) {
      await manpowerApi.updateLine(lineForm.id, payload)
    } else if (lineForm.planId) {
      await manpowerApi.createLine(lineForm.planId, payload)
    }
    ElMessage.success('保存成功')
    showLineDialog.value = false
    if (lineForm.planId) {
      await loadLines(lineForm.planId)
    }
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '保存失败')
  } finally {
    submitting.value = false
  }
}

// 工具方法
function formatTime(t: string) {
  if (!t) return '-'
  return new Date(t).toLocaleString('zh-CN')
}
function planStatusText(s: string) {
  const map: Record<string, string> = {
    DRAFT: '草稿',
    APPROVING: '审批中',
    APPROVED: '已审批',
    REJECTED: '已驳回',
    ARCHIVED: '已归档'
  }
  return map[s] || s
}
function planStatusTag(s: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    DRAFT: 'info',
    APPROVING: 'warning',
    APPROVED: 'success',
    REJECTED: 'danger',
    ARCHIVED: 'info'
  }
  return map[s] || ''
}
function employmentTypeText(t: string) {
  const map: Record<string, string> = {
    FULL_TIME: '全职',
    PART_TIME: '兼职',
    INTERN: '实习',
    OUTSOURCE: '外包'
  }
  return map[t] || t || '-'
}

onMounted(() => {
  loadPlans()
})
</script>

<style scoped>
.manpower-page {
  padding: 0;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.expand-content {
  padding: 8px 16px 16px 48px;
}
.expand-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.empty-tip {
  text-align: center;
  padding: 16px 0;
  color: #909399;
  font-size: 14px;
}
</style>
