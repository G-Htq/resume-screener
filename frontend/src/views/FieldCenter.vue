<template>
  <div class="field-center-page">
    <el-row :gutter="16">
      <!-- 左侧：字段定义列表 -->
      <el-col :span="10">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>字段定义</span>
              <el-button type="primary" size="small" @click="openCreateDialog">新建字段</el-button>
            </div>
          </template>

          <div class="filters">
            <el-select
              v-model="filterObjectType"
              placeholder="对象类型"
              clearable
              size="small"
              style="width: 140px; margin-right: 8px"
              @change="loadDefinitions"
            >
              <el-option v-for="o in objectTypes" :key="o" :label="o" :value="o" />
            </el-select>
            <el-select
              v-model="filterStatus"
              placeholder="状态"
              clearable
              size="small"
              style="width: 120px"
              @change="loadDefinitions"
            >
              <el-option label="草稿" value="DRAFT" />
              <el-option label="启用" value="ACTIVE" />
              <el-option label="废弃" value="DEPRECATED" />
            </el-select>
          </div>

          <el-table
            :data="definitions"
            v-loading="loadingDefs"
            highlight-current-row
            @current-change="onSelectDefinition"
            style="width: 100%; margin-top: 10px"
            size="small"
          >
            <el-table-column prop="fieldCode" label="字段编码" min-width="140" show-overflow-tooltip />
            <el-table-column prop="objectType" label="对象" width="100" />
            <el-table-column prop="fieldType" label="类型" width="100" />
            <el-table-column prop="status" label="状态" width="90">
              <template #default="{ row }">
                <el-tag :type="getStatusType(row.status)" size="small">{{ getStatusLabel(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="currentVersion" label="版本" width="70">
              <template #default="{ row }">{{ row.currentVersion || row.currentVersionNumber || '-' }}</template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 右侧：字段详情 Tab -->
      <el-col :span="14">
        <el-card v-if="!selectedDefinition">
          <el-empty description="请选择左侧字段查看详情" />
        </el-card>
        <el-card v-else>
          <el-tabs v-model="activeTab" @tab-change="onTabChange">
            <!-- Tab1 基本信息 -->
            <el-tab-pane label="基本信息" name="info">
              <el-descriptions :column="2" border>
                <el-descriptions-item label="字段编码">{{ selectedDefinition.fieldCode }}</el-descriptions-item>
                <el-descriptions-item label="对象类型">{{ selectedDefinition.objectType }}</el-descriptions-item>
                <el-descriptions-item label="字段类型">{{ selectedDefinition.fieldType }}</el-descriptions-item>
                <el-descriptions-item label="状态">
                  <el-tag :type="getStatusType(selectedDefinition.status)">{{ getStatusLabel(selectedDefinition.status) }}</el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="是否系统字段">{{ selectedDefinition.isSystem ? '是' : '否' }}</el-descriptions-item>
                <el-descriptions-item label="当前版本">{{ selectedDefinition.currentVersion || '-' }}</el-descriptions-item>
                <el-descriptions-item label="描述" :span="2">{{ selectedDefinition.description || '-' }}</el-descriptions-item>
              </el-descriptions>

              <div style="margin-top: 16px">
                <el-button type="primary" size="small" @click="openEditDialog">编辑</el-button>
                <el-button type="danger" size="small" @click="deprecateField">废弃</el-button>
              </div>
            </el-tab-pane>

            <!-- Tab2 版本历史 -->
            <el-tab-pane label="版本历史" name="versions">
              <div style="margin-bottom: 10px">
                <el-button type="primary" size="small" @click="openVersionDialog">发布新版本</el-button>
              </div>
              <el-table :data="versions" v-loading="loadingVersions" border size="small">
                <el-table-column prop="version" label="版本号" width="80" />
                <el-table-column prop="displayName" label="显示名称" min-width="140" />
                <el-table-column prop="isRequired" label="必填" width="80">
                  <template #default="{ row }">{{ row.isRequired ? '是' : '否' }}</template>
                </el-table-column>
                <el-table-column prop="isDisplayed" label="显示" width="80">
                  <template #default="{ row }">{{ row.isDisplayed ? '是' : '否' }}</template>
                </el-table-column>
                <el-table-column prop="isEditable" label="可编辑" width="80">
                  <template #default="{ row }">{{ row.isEditable ? '是' : '否' }}</template>
                </el-table-column>
                <el-table-column label="发布时间" width="180">
                  <template #default="{ row }">{{ formatTime(row.publishedAt || row.createdAt) }}</template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <!-- Tab3 选项管理 -->
            <el-tab-pane label="选项管理" name="options">
              <div style="margin-bottom: 10px">
                <el-button type="primary" size="small" @click="openOptionDialog">添加选项</el-button>
                <el-checkbox v-model="onlyActiveOptions" @change="loadOptions" style="margin-left: 12px">仅看启用</el-checkbox>
              </div>
              <el-table :data="options" v-loading="loadingOptions" border size="small">
                <el-table-column prop="optionCode" label="选项编码" min-width="120" />
                <el-table-column prop="optionLabel" label="选项标签" min-width="120" />
                <el-table-column prop="sortOrder" label="排序" width="80" />
                <el-table-column prop="isActive" label="启用" width="100">
                  <template #default="{ row }">
                    <el-switch
                      :model-value="row.isActive"
                      @change="(val: any) => toggleOption(row, val)"
                    />
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>

            <!-- Tab4 权限配置 -->
            <el-tab-pane label="权限配置" name="permissions">
              <div style="margin-bottom: 10px">
                <el-button type="primary" size="small" @click="openPermissionDialog">授权</el-button>
              </div>
              <el-table :data="permissions" v-loading="loadingPermissions" border size="small">
                <el-table-column prop="roleCode" label="角色编码" width="120" />
                <el-table-column prop="dataScope" label="数据范围" width="120" />
                <el-table-column prop="canView" label="可查看" width="80">
                  <template #default="{ row }">{{ row.canView ? '是' : '否' }}</template>
                </el-table-column>
                <el-table-column prop="canEdit" label="可编辑" width="80">
                  <template #default="{ row }">{{ row.canEdit ? '是' : '否' }}</template>
                </el-table-column>
                <el-table-column prop="maskStrategy" label="脱敏策略" width="120" />
                <el-table-column prop="priority" label="优先级" width="80" />
                <el-table-column label="操作" width="100" fixed="right">
                  <template #default="{ row }">
                    <el-button type="danger" size="small" link @click="revokePermission(row)">撤销</el-button>
                  </template>
                </el-table-column>
              </el-table>
            </el-tab-pane>
          </el-tabs>
        </el-card>
      </el-col>
    </el-row>

    <!-- 新建字段定义对话框 -->
    <el-dialog v-model="createDialogVisible" title="新建字段定义" width="560">
      <el-form :model="createForm" label-width="100px">
        <el-form-item label="对象类型" required>
          <el-select v-model="createForm.objectType" placeholder="选择对象" style="width: 100%">
            <el-option v-for="o in objectTypes" :key="o" :label="o" :value="o" />
          </el-select>
        </el-form-item>
        <el-form-item label="字段编码" required>
          <el-input v-model="createForm.fieldCode" placeholder="如：candidate_priority" />
        </el-form-item>
        <el-form-item label="字段类型" required>
          <el-select v-model="createForm.fieldType" placeholder="选择类型" style="width: 100%">
            <el-option label="文本" value="TEXT" />
            <el-option label="数字" value="NUMBER" />
            <el-option label="日期" value="DATE" />
            <el-option label="单选" value="SELECT" />
            <el-option label="多选" value="MULTI_SELECT" />
            <el-option label="引用" value="REFERENCE" />
            <el-option label="布尔" value="BOOLEAN" />
          </el-select>
        </el-form-item>
        <el-form-item label="系统字段">
          <el-switch v-model="createForm.isSystem" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="createDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">保存</el-button>
      </template>
    </el-dialog>

    <!-- 编辑字段定义对话框 -->
    <el-dialog v-model="editDialogVisible" title="编辑字段定义" width="560">
      <el-form :model="editForm" label-width="100px">
        <el-form-item label="对象类型">
          <el-input :model-value="editForm.objectType" disabled />
        </el-form-item>
        <el-form-item label="字段编码">
          <el-input :model-value="editForm.fieldCode" disabled />
        </el-form-item>
        <el-form-item label="字段类型">
          <el-input :model-value="editForm.fieldType" disabled />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="editForm.description" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitEdit">保存</el-button>
      </template>
    </el-dialog>

    <!-- 发布新版本对话框 -->
    <el-dialog v-model="versionDialogVisible" title="发布新版本" width="560">
      <el-form :model="versionForm" label-width="100px">
        <el-form-item label="显示名称" required>
          <el-input v-model="versionForm.displayName" />
        </el-form-item>
        <el-form-item label="必填">
          <el-switch v-model="versionForm.isRequired" />
        </el-form-item>
        <el-form-item label="显示">
          <el-switch v-model="versionForm.isDisplayed" />
        </el-form-item>
        <el-form-item label="可编辑">
          <el-switch v-model="versionForm.isEditable" />
        </el-form-item>
        <el-form-item label="默认值">
          <el-input v-model="versionForm.defaultValue" />
        </el-form-item>
        <el-form-item label="校验规则">
          <el-input v-model="versionForm.validationRule" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="versionDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitVersion">发布</el-button>
      </template>
    </el-dialog>

    <!-- 添加选项对话框 -->
    <el-dialog v-model="optionDialogVisible" title="添加选项" width="500">
      <el-form :model="optionForm" label-width="100px">
        <el-form-item label="选项编码" required>
          <el-input v-model="optionForm.optionCode" />
        </el-form-item>
        <el-form-item label="选项标签" required>
          <el-input v-model="optionForm.optionLabel" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="optionForm.sortOrder" :min="0" />
        </el-form-item>
        <el-form-item label="启用">
          <el-switch v-model="optionForm.isActive" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="optionDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitOption">添加</el-button>
      </template>
    </el-dialog>

    <!-- 授权对话框 -->
    <el-dialog v-model="permissionDialogVisible" title="授予权限" width="500">
      <el-form :model="permissionForm" label-width="100px">
        <el-form-item label="角色编码" required>
          <el-input v-model="permissionForm.roleCode" placeholder="如：HR_ADMIN" />
        </el-form-item>
        <el-form-item label="数据范围">
          <el-select v-model="permissionForm.dataScope" style="width: 100%">
            <el-option label="全部" value="ALL" />
            <el-option label="部门" value="DEPARTMENT" />
            <el-option label="本人" value="SELF" />
          </el-select>
        </el-form-item>
        <el-form-item label="可查看">
          <el-switch v-model="permissionForm.canView" />
        </el-form-item>
        <el-form-item label="可编辑">
          <el-switch v-model="permissionForm.canEdit" />
        </el-form-item>
        <el-form-item label="脱敏策略">
          <el-input v-model="permissionForm.maskStrategy" placeholder="如：PHONE_MASK" />
        </el-form-item>
        <el-form-item label="优先级">
          <el-input-number v-model="permissionForm.priority" :min="0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="permissionDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitPermission">授权</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { metadataApi } from '../api'

const objectTypes = ['CANDIDATE', 'RESUME', 'POSITION', 'REQUEST', 'OFFER', 'EMPLOYEE']

const definitions = ref<any[]>([])
const loadingDefs = ref(false)
const filterObjectType = ref('')
const filterStatus = ref('')

const selectedDefinition = ref<any>(null)
const activeTab = ref('info')

const versions = ref<any[]>([])
const loadingVersions = ref(false)
const options = ref<any[]>([])
const loadingOptions = ref(false)
const onlyActiveOptions = ref(false)
const permissions = ref<any[]>([])
const loadingPermissions = ref(false)

const submitting = ref(false)

const createDialogVisible = ref(false)
const createForm = reactive({
  objectType: '',
  fieldCode: '',
  fieldType: '',
  isSystem: false,
  description: ''
})

const editDialogVisible = ref(false)
const editForm = reactive({
  id: 0,
  objectType: '',
  fieldCode: '',
  fieldType: '',
  description: ''
})

const versionDialogVisible = ref(false)
const versionForm = reactive({
  displayName: '',
  isRequired: false,
  isDisplayed: true,
  isEditable: true,
  defaultValue: '',
  validationRule: ''
})

const optionDialogVisible = ref(false)
const optionForm = reactive({
  optionCode: '',
  optionLabel: '',
  sortOrder: 0,
  isActive: true
})

const permissionDialogVisible = ref(false)
const permissionForm = reactive({
  roleCode: '',
  dataScope: 'DEPARTMENT',
  canView: true,
  canEdit: false,
  maskStrategy: '',
  priority: 0
})

async function loadDefinitions() {
  loadingDefs.value = true
  try {
    const params: { objectType?: string; status?: string } = {}
    if (filterObjectType.value) params.objectType = filterObjectType.value
    if (filterStatus.value) params.status = filterStatus.value
    const res = await metadataApi.listDefinitions(params) as any
    definitions.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载失败')
  } finally {
    loadingDefs.value = false
  }
}

function onSelectDefinition(row: any) {
  if (!row) return
  selectedDefinition.value = row
  activeTab.value = 'info'
  loadTabData()
}

function onTabChange(tab: string) {
  activeTab.value = tab
  loadTabData()
}

function loadTabData() {
  if (!selectedDefinition.value) return
  if (activeTab.value === 'versions') loadVersions()
  else if (activeTab.value === 'options') loadOptions()
  else if (activeTab.value === 'permissions') loadPermissions()
}

async function loadVersions() {
  if (!selectedDefinition.value) return
  loadingVersions.value = true
  try {
    const res = await metadataApi.listVersions(selectedDefinition.value.id) as any
    versions.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载版本失败')
  } finally {
    loadingVersions.value = false
  }
}

async function loadOptions() {
  if (!selectedDefinition.value) return
  loadingOptions.value = true
  try {
    const res = await metadataApi.listOptions(selectedDefinition.value.id, onlyActiveOptions.value) as any
    options.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载选项失败')
  } finally {
    loadingOptions.value = false
  }
}

async function loadPermissions() {
  if (!selectedDefinition.value) return
  loadingPermissions.value = true
  try {
    const res = await metadataApi.listPermissions(selectedDefinition.value.id) as any
    permissions.value = Array.isArray(res) ? res : (res?.content || [])
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '加载权限失败')
  } finally {
    loadingPermissions.value = false
  }
}

function openCreateDialog() {
  createForm.objectType = ''
  createForm.fieldCode = ''
  createForm.fieldType = ''
  createForm.isSystem = false
  createForm.description = ''
  createDialogVisible.value = true
}

async function submitCreate() {
  if (!createForm.objectType || !createForm.fieldCode || !createForm.fieldType) {
    ElMessage.warning('请填写完整信息')
    return
  }
  submitting.value = true
  try {
    await metadataApi.createDefinition({ ...createForm })
    ElMessage.success('新建成功')
    createDialogVisible.value = false
    loadDefinitions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '新建失败')
  } finally {
    submitting.value = false
  }
}

function openEditDialog() {
  if (!selectedDefinition.value) return
  editForm.id = selectedDefinition.value.id
  editForm.objectType = selectedDefinition.value.objectType
  editForm.fieldCode = selectedDefinition.value.fieldCode
  editForm.fieldType = selectedDefinition.value.fieldType
  editForm.description = selectedDefinition.value.description || ''
  editDialogVisible.value = true
}

async function submitEdit() {
  submitting.value = true
  try {
    await metadataApi.updateDefinition(editForm.id, { description: editForm.description })
    ElMessage.success('更新成功')
    editDialogVisible.value = false
    const updated = await metadataApi.getDefinition(editForm.id)
    selectedDefinition.value = updated
    loadDefinitions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '更新失败')
  } finally {
    submitting.value = false
  }
}

async function deprecateField() {
  if (!selectedDefinition.value) return
  try {
    await ElMessageBox.confirm(`确认废弃字段「${selectedDefinition.value.fieldCode}」？`, '废弃', { type: 'warning' })
    await metadataApi.deprecate(selectedDefinition.value.id)
    ElMessage.success('已废弃')
    const updated = await metadataApi.getDefinition(selectedDefinition.value.id)
    selectedDefinition.value = updated
    loadDefinitions()
  } catch (e: any) {
    if (e === 'cancel') return
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
  }
}

function openVersionDialog() {
  versionForm.displayName = ''
  versionForm.isRequired = false
  versionForm.isDisplayed = true
  versionForm.isEditable = true
  versionForm.defaultValue = ''
  versionForm.validationRule = ''
  versionDialogVisible.value = true
}

async function submitVersion() {
  if (!versionForm.displayName) {
    ElMessage.warning('请输入显示名称')
    return
  }
  if (!selectedDefinition.value) return
  submitting.value = true
  try {
    await metadataApi.publishVersion(selectedDefinition.value.id, { ...versionForm })
    ElMessage.success('已发布新版本')
    versionDialogVisible.value = false
    loadVersions()
    const updated = await metadataApi.getDefinition(selectedDefinition.value.id)
    selectedDefinition.value = updated
    loadDefinitions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '发布失败')
  } finally {
    submitting.value = false
  }
}

function openOptionDialog() {
  optionForm.optionCode = ''
  optionForm.optionLabel = ''
  optionForm.sortOrder = 0
  optionForm.isActive = true
  optionDialogVisible.value = true
}

async function submitOption() {
  if (!optionForm.optionCode || !optionForm.optionLabel) {
    ElMessage.warning('请填写完整')
    return
  }
  if (!selectedDefinition.value) return
  submitting.value = true
  try {
    await metadataApi.addOption(selectedDefinition.value.id, { ...optionForm })
    ElMessage.success('选项已添加')
    optionDialogVisible.value = false
    loadOptions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '添加失败')
  } finally {
    submitting.value = false
  }
}

async function toggleOption(row: any, active: boolean) {
  try {
    await metadataApi.toggleOption(row.id, active)
    ElMessage.success(active ? '已启用' : '已停用')
    loadOptions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '操作失败')
    loadOptions()
  }
}

function openPermissionDialog() {
  permissionForm.roleCode = ''
  permissionForm.dataScope = 'DEPARTMENT'
  permissionForm.canView = true
  permissionForm.canEdit = false
  permissionForm.maskStrategy = ''
  permissionForm.priority = 0
  permissionDialogVisible.value = true
}

async function submitPermission() {
  if (!permissionForm.roleCode) {
    ElMessage.warning('请输入角色编码')
    return
  }
  if (!selectedDefinition.value) return
  submitting.value = true
  try {
    await metadataApi.grantPermission(selectedDefinition.value.id, { ...permissionForm })
    ElMessage.success('授权成功')
    permissionDialogVisible.value = false
    loadPermissions()
  } catch (e: any) {
    ElMessage.error(e.response?.data?.message || e.message || '授权失败')
  } finally {
    submitting.value = false
  }
}

async function revokePermission(row: any) {
  try {
    await ElMessageBox.confirm(`确认撤销角色「${row.roleCode}」的权限？`, '撤销权限', { type: 'warning' })
    await metadataApi.revokePermission(row.id)
    ElMessage.success('已撤销')
    loadPermissions()
  } catch (e: any) {
    if (e === 'cancel') return
    ElMessage.error(e.response?.data?.message || e.message || '撤销失败')
  }
}

function getStatusType(status: string) {
  switch (status) {
    case 'DRAFT': return 'info'
    case 'ACTIVE': return 'success'
    case 'DEPRECATED': return 'danger'
    default: return 'info'
  }
}

function getStatusLabel(status: string) {
  switch (status) {
    case 'DRAFT': return '草稿'
    case 'ACTIVE': return '启用'
    case 'DEPRECATED': return '废弃'
    default: return status
  }
}

function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

onMounted(() => {
  loadDefinitions()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filters {
  display: flex;
  align-items: center;
}
</style>
