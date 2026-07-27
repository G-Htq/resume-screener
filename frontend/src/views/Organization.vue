<template>
  <div class="organization-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>组织架构</span>
          <div>
            <el-select
              v-model="currentCompanyId"
              placeholder="选择公司"
              style="width: 220px; margin-right: 10px"
              @change="onCompanyChange"
            >
              <el-option
                v-for="c in companies"
                :key="c.id"
                :label="c.name"
                :value="c.id"
              />
            </el-select>
            <el-button :loading="syncing" type="primary" plain @click="manualSync">手动同步</el-button>
          </div>
        </div>
      </template>

      <el-row :gutter="16">
        <!-- 部门树 -->
        <el-col :span="7">
          <el-card shadow="never">
            <template #header>
              <div class="sub-header">
                <span>部门</span>
                <el-input
                  v-model="deptFilter"
                  placeholder="过滤部门"
                  size="small"
                  style="width: 140px"
                  clearable
                />
              </div>
            </template>
            <el-tree
              ref="deptTreeRef"
              :data="departmentTree"
              :props="{ label: 'name', children: 'children' }"
              node-key="id"
              highlight-current
              default-expand-all
              :filter-node-method="filterDeptNode"
              @node-click="onDeptClick"
              v-loading="loadingDept"
              empty-text="暂无部门数据"
              style="height: 520px; overflow: auto"
            />
          </el-card>
        </el-col>

        <!-- 员工列表 -->
        <el-col :span="17">
          <el-card shadow="never">
            <template #header>
              <div class="sub-header">
                <span>
                  员工列表
                  <span v-if="currentDept" class="dept-tag">
                    <el-tag size="small" type="info" closable @close="clearDept">{{ currentDept.name }}</el-tag>
                  </span>
                </span>
                <div>
                  <el-input
                    v-model="keyword"
                    placeholder="搜索姓名/工号/邮箱"
                    style="width: 240px; margin-right: 10px"
                    clearable
                    @keyup.enter="loadEmployees"
                    @clear="loadEmployees"
                  />
                  <el-select
                    v-model="empStatusFilter"
                    placeholder="员工状态"
                    clearable
                    style="width: 140px"
                    @change="loadEmployees"
                  >
                    <el-option label="在职" value="ACTIVE" />
                    <el-option label="试用期" value="PROBATION" />
                    <el-option label="离职" value="RESIGNED" />
                    <el-option label="停职" value="SUSPENDED" />
                  </el-select>
                </div>
              </div>
            </template>

            <el-table
              :data="employees"
              v-loading="loadingEmp"
              style="width: 100%"
              @row-click="openEmployeeDetail"
              highlight-current-row
            >
              <el-table-column prop="name" label="姓名" width="100" />
              <el-table-column prop="employeeCode" label="工号" width="120" />
              <el-table-column prop="email" label="邮箱" min-width="180" show-overflow-tooltip />
              <el-table-column prop="positionName" label="职位" min-width="140" show-overflow-tooltip />
              <el-table-column prop="status" label="状态" width="100">
                <template #default="{ row }">
                  <el-tag :type="empStatusTag(row.status)">{{ empStatusText(row.status) }}</el-tag>
                </template>
              </el-table-column>
              <el-table-column prop="entryDate" label="入职日期" width="120">
                <template #default="{ row }">{{ formatDate(row.entryDate) }}</template>
              </el-table-column>
              <el-table-column label="操作" width="100" fixed="right">
                <template #default="{ row, $event }">
                  <div @click.stop>
                    <el-button size="small" link type="primary" @click="openEmployeeDetail(row)">详情</el-button>
                  </div>
                </template>
              </el-table-column>
            </el-table>

            <div v-if="!employees.length && !loadingEmp" class="empty-tip">
              暂无员工数据
            </div>
          </el-card>
        </el-col>
      </el-row>
    </el-card>

    <!-- 员工详情对话框 -->
    <el-dialog v-model="showDetailDialog" title="员工详情" width="640">
      <el-descriptions v-if="currentEmployee" :column="2" border>
        <el-descriptions-item label="姓名">{{ currentEmployee.name }}</el-descriptions-item>
        <el-descriptions-item label="工号">{{ currentEmployee.employeeCode }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">{{ currentEmployee.email }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ currentEmployee.phone || '-' }}</el-descriptions-item>
        <el-descriptions-item label="职位">{{ currentEmployee.positionName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="部门">{{ currentEmployee.departmentName || currentEmployee.department?.name || '-' }}</el-descriptions-item>
        <el-descriptions-item label="状态">
          <el-tag :type="empStatusTag(currentEmployee.status)">{{ empStatusText(currentEmployee.status) }}</el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="用工类型">{{ employmentTypeText(currentEmployee.employmentType) }}</el-descriptions-item>
        <el-descriptions-item label="入职日期">{{ formatDate(currentEmployee.entryDate) }}</el-descriptions-item>
        <el-descriptions-item label="转正日期">{{ formatDate(currentEmployee.confirmationDate) }}</el-descriptions-item>
        <el-descriptions-item label="直属上级">{{ currentEmployee.managerName || currentEmployee.manager?.name || '-' }}</el-descriptions-item>
        <el-descriptions-item label="工作地点">{{ currentEmployee.workLocation || '-' }}</el-descriptions-item>
        <el-descriptions-item label="公司">{{ currentEmployee.companyName || currentEmployee.company?.name || '-' }}</el-descriptions-item>
        <el-descriptions-item label="性别">{{ genderText(currentEmployee.gender) }}</el-descriptions-item>
      </el-descriptions>
      <template #footer>
        <el-button @click="showDetailDialog = false">关闭</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch, onMounted, nextTick } from 'vue'
import type { ElTree } from 'element-plus'
import { ElMessage } from 'element-plus'
import { organizationApi, connectorApi } from '../api'

const loadingDept = ref(false)
const loadingEmp = ref(false)
const syncing = ref(false)

const companies = ref<any[]>([])
const currentCompanyId = ref<number | undefined>(undefined)
const departments = ref<any[]>([])
const employees = ref<any[]>([])
const currentDept = ref<any>(null)

const keyword = ref('')
const empStatusFilter = ref('')
const deptFilter = ref('')

const deptTreeRef = ref<InstanceType<typeof ElTree>>()

const showDetailDialog = ref(false)
const currentEmployee = ref<any>(null)

const departmentTree = computed(() => buildTree(departments.value))

function buildTree(list: any[]): any[] {
  if (!Array.isArray(list) || !list.length) return []
  const map = new Map<number, any>()
  const roots: any[] = []
  list.forEach(item => {
    map.set(item.id, { ...item, children: [] })
  })
  map.forEach(node => {
    const parentId = node.parentId
    if (parentId && map.has(parentId)) {
      map.get(parentId).children.push(node)
    } else {
      roots.push(node)
    }
  })
  return roots
}

async function loadCompanies() {
  try {
    const res = await organizationApi.listCompanies()
    companies.value = Array.isArray(res) ? res : (res?.data || [])
    if (companies.value.length && currentCompanyId.value === undefined) {
      currentCompanyId.value = companies.value[0].id
      await loadDepartments()
    }
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载公司列表失败')
  }
}

async function loadDepartments() {
  loadingDept.value = true
  try {
    const res = await organizationApi.listDepartments(currentCompanyId.value)
    departments.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载部门失败')
  } finally {
    loadingDept.value = false
  }
}

async function loadEmployees() {
  loadingEmp.value = true
  try {
    const params: any = {}
    if (currentDept.value) params.departmentId = currentDept.value.id
    if (empStatusFilter.value) params.status = empStatusFilter.value
    if (keyword.value) params.keyword = keyword.value
    const res = await organizationApi.listEmployees(params)
    employees.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载员工失败')
  } finally {
    loadingEmp.value = false
  }
}

async function onCompanyChange() {
  currentDept.value = null
  await loadDepartments()
  await loadEmployees()
}

function onDeptClick(node: any) {
  currentDept.value = node
  loadEmployees()
}

function clearDept() {
  currentDept.value = null
  deptTreeRef.value?.setCurrentKey(null)
  loadEmployees()
}

function filterDeptNode(value: string, data: any) {
  if (!value) return true
  return (data.name || '').includes(value)
}

watch(deptFilter, (val) => {
  deptTreeRef.value?.filter(val)
})

async function openEmployeeDetail(row: any) {
  try {
    const res = await organizationApi.getEmployee(row.id)
    currentEmployee.value = res || row
  } catch (err: any) {
    currentEmployee.value = row
    ElMessage.warning(err.response?.data?.message || err.message || '加载详情失败，显示列表数据')
  } finally {
    showDetailDialog.value = true
  }
}

// 手动同步（调用 connector 同步）
async function manualSync() {
  if (!companies.value.length) {
    ElMessage.warning('无公司数据')
    return
  }
  syncing.value = true
  try {
    // 尝试触发人员同步任务，失败则只刷新本地数据
    try {
      await connectorApi.sync('JIANDAOYUN', 'PULL_EMPLOYEE')
      ElMessage.success('同步任务已触发')
    } catch {
      ElMessage.info('暂无可用的同步连接器，已刷新本地数据')
    }
    await Promise.all([loadDepartments(), loadEmployees()])
  } finally {
    syncing.value = false
  }
}

// 工具方法
function formatDate(t: string) {
  if (!t) return '-'
  return new Date(t).toLocaleDateString('zh-CN')
}
function empStatusText(s: string) {
  const map: Record<string, string> = {
    ACTIVE: '在职',
    PROBATION: '试用期',
    RESIGNED: '离职',
    SUSPENDED: '停职'
  }
  return map[s] || s || '-'
}
function empStatusTag(s: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    ACTIVE: 'success',
    PROBATION: 'warning',
    RESIGNED: 'info',
    SUSPENDED: 'danger'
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
function genderText(g: string) {
  if (g === 'M' || g === 'MALE') return '男'
  if (g === 'F' || g === 'FEMALE') return '女'
  return g || '-'
}

onMounted(async () => {
  await loadCompanies()
  await nextTick()
  await loadEmployees()
})
</script>

<style scoped>
.organization-page {
  padding: 0;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.sub-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.dept-tag {
  margin-left: 8px;
}
.empty-tip {
  text-align: center;
  padding: 32px 0;
  color: #909399;
  font-size: 14px;
}
</style>
