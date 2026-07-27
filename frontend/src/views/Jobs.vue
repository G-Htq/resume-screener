<template>
  <div class="jobs-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>岗位管理</span>
          <el-button type="primary" @click="showDialog = true; resetForm()">
            <el-icon><Plus /></el-icon>
            新增岗位
          </el-button>
        </div>
      </template>

      <!-- 筛选条件栏 -->
      <div class="filter-bar">
        <el-input
          v-model="filters.keyword"
          placeholder="名称搜索"
          clearable
          style="width: 180px"
          @keyup.enter="applyFilters"
        />
        <el-input
          v-model="filters.department"
          placeholder="部门筛选"
          clearable
          style="width: 160px"
          @keyup.enter="applyFilters"
        />
        <el-select v-model="filters.jobType" placeholder="岗位类型" clearable style="width: 150px">
          <el-option
            v-for="t in jobTypes"
            :key="t.code"
            :label="t.name"
            :value="t.code"
          />
        </el-select>
        <el-select v-model="filters.active" placeholder="状态" clearable style="width: 130px">
          <el-option label="全部" :value="undefined" />
          <el-option label="启用" :value="true" />
          <el-option label="停用" :value="false" />
        </el-select>
        <el-select v-model="filters.minEducation" placeholder="最低学历" clearable style="width: 130px">
          <el-option label="大专" value="大专" />
          <el-option label="本科" value="本科" />
          <el-option label="硕士" value="硕士" />
          <el-option label="博士" value="博士" />
        </el-select>
        <el-button type="primary" @click="applyFilters">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table :data="jobs" style="width: 100%" v-loading="loading">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="jobName" label="岗位名称" width="150" />
        <el-table-column prop="department" label="部门" width="120" />
        <el-table-column label="岗位类型" width="120">
          <template #default="{ row }">
            <el-tag :type="getJobTypeTagType(row.jobType)">
              {{ getJobTypeName(row.jobType) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="headcount" label="招聘人数" width="100" />
        <el-table-column label="紧急度" width="100">
          <template #default="{ row }">
            <el-tag :type="getUrgencyTagType(row.urgency)" size="small">
              {{ getUrgencyName(row.urgency) }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="minEducation" label="最低学历" width="100" />
        <el-table-column label="工作年限" width="120">
          <template #default="{ row }">
            {{ row.minWorkYears }}-{{ row.maxWorkYears }} 年
          </template>
        </el-table-column>
        <el-table-column prop="mustHaveSkills" label="必备技能" min-width="200" show-overflow-tooltip />
        <el-table-column prop="active" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.active ? 'success' : 'info'">
              {{ row.active ? '启用' : '停用' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="editJob(row)">编辑</el-button>
            <el-button size="small" type="danger" @click="deleteJob(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增/编辑对话框 -->
    <el-dialog v-model="showDialog" :title="isEdit ? '编辑岗位' : '新增岗位'" width="600">
      <el-form :model="form" :rules="rules" ref="formRef" label-width="100px">
        <el-form-item label="岗位名称" prop="jobName">
          <el-input v-model="form.jobName" placeholder="请输入岗位名称" />
        </el-form-item>
        
        <el-form-item label="岗位类型" prop="jobType">
          <el-select v-model="form.jobType" placeholder="请选择岗位类型">
            <el-option
              v-for="t in jobTypes"
              :key="t.code"
              :label="t.name"
              :value="t.code"
            />
          </el-select>
        </el-form-item>
        
        <el-form-item label="部门" prop="department">
          <el-input v-model="form.department" placeholder="请输入部门" />
        </el-form-item>

        <el-form-item label="招聘人数" prop="headcount">
          <el-input-number v-model="form.headcount" :min="1" placeholder="招聘人数" />
        </el-form-item>

        <el-form-item label="紧急度" prop="urgency">
          <el-select v-model="form.urgency" placeholder="请选择紧急度">
            <el-option label="高" value="high" />
            <el-option label="中" value="normal" />
            <el-option label="低" value="low" />
          </el-select>
        </el-form-item>
        
        <el-form-item label="最低学历" prop="minEducation">
          <el-select v-model="form.minEducation" placeholder="请选择">
            <el-option label="高中" value="高中" />
            <el-option label="大专" value="大专" />
            <el-option label="本科" value="本科" />
            <el-option label="硕士" value="硕士" />
            <el-option label="博士" value="博士" />
          </el-select>
        </el-form-item>
        
        <el-form-item label="工作年限">
          <el-col :span="11">
            <el-input-number v-model="form.minWorkYears" :min="0" placeholder="最低" />
          </el-col>
          <el-col :span="2" style="text-align: center">-</el-col>
          <el-col :span="11">
            <el-input-number v-model="form.maxWorkYears" :min="0" placeholder="最高" />
          </el-col>
        </el-form-item>
        
        <el-form-item label="必备技能">
          <el-input v-model="form.mustHaveSkills" type="textarea" placeholder="多个技能用逗号分隔" />
        </el-form-item>
        
        <el-form-item label="加分技能">
          <el-input v-model="form.niceToHaveSkills" type="textarea" placeholder="多个技能用逗号分隔" />
        </el-form-item>
        
        <el-form-item label="关键词">
          <el-input v-model="form.keywords" type="textarea" placeholder="多个关键词用逗号分隔，如 Java,Python,数据分析" />
        </el-form-item>
        
        <el-form-item label="年龄要求">
          <el-col :span="11">
            <el-input-number v-model="form.minAge" :min="18" placeholder="最低" />
          </el-col>
          <el-col :span="2" style="text-align: center">-</el-col>
          <el-col :span="11">
            <el-input-number v-model="form.maxAge" :min="18" placeholder="最高" />
          </el-col>
        </el-form-item>
        
        <el-divider content-position="left">评分权重配置</el-divider>
        
        <el-form-item label="学历权重">
          <el-slider v-model="weightEducation" :format-tooltip="(v: number) => `${v}%`" />
        </el-form-item>
        
        <el-form-item label="经验权重">
          <el-slider v-model="weightExperience" :format-tooltip="(v: number) => `${v}%`" />
        </el-form-item>
        
        <el-form-item label="技能权重">
          <el-slider v-model="weightSkills" :format-tooltip="(v: number) => `${v}%`" />
        </el-form-item>
        
        <el-form-item label="状态">
          <el-switch v-model="form.active" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      
      <template #footer>
        <el-button @click="showDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { FormInstance } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { jobApi } from '../api'

const loading = ref(false)
const submitting = ref(false)
const jobs = ref<any[]>([])
const jobTypes = ref<any[]>([])
const showDialog = ref(false)
const isEdit = ref(false)
const editId = ref<number | null>(null)
const formRef = ref<FormInstance>()

const weightEducation = ref(20)
const weightExperience = ref(30)
const weightSkills = ref(40)

// 筛选条件
const filters = reactive({
  keyword: '',
  department: '',
  jobType: '',
  active: undefined as boolean | undefined,
  minEducation: ''
})

const form = ref({
  jobName: '',
  jobType: 'OTHER',
  department: '',
  headcount: 1,
  urgency: 'normal',
  minEducation: '本科',
  minWorkYears: 0,
  maxWorkYears: 10,
  mustHaveSkills: '',
  niceToHaveSkills: '',
  keywords: '',
  minAge: 22,
  maxAge: 35,
  active: true
})

const rules = {
  jobName: [{ required: true, message: '请输入岗位名称', trigger: 'blur' }]
}

async function loadJobs() {
  loading.value = true
  try {
    const params: any = {}
    if (filters.keyword) params.keyword = filters.keyword
    if (filters.department) params.department = filters.department
    if (filters.jobType) params.jobType = filters.jobType
    if (filters.active !== undefined) params.active = filters.active
    if (filters.minEducation) params.minEducation = filters.minEducation
    jobs.value = await jobApi.list(params) as any
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}

function applyFilters() {
  loadJobs()
}

function resetFilters() {
  filters.keyword = ''
  filters.department = ''
  filters.jobType = ''
  filters.active = undefined
  filters.minEducation = ''
  loadJobs()
}

async function loadJobTypes() {
  try {
    jobTypes.value = await jobApi.types() as any
  } catch (e) {
    // ignore
  }
}

function getJobTypeName(code: string): string {
  const t = jobTypes.value.find(j => j.code === code)
  return t ? t.name : (code || '其他')
}

function getJobTypeTagType(code: string): string {
  switch (code) {
    case 'TECH': return 'success'
    case 'PRODUCT': return 'warning'
    case 'DESIGN': return 'danger'
    case 'OPERATION': return 'primary'
    default: return 'info'
  }
}

function getUrgencyName(code: string): string {
  switch (code) {
    case 'high': return '高'
    case 'normal': return '中'
    case 'low': return '低'
    default: return code || '中'
  }
}

function getUrgencyTagType(code: string): string {
  switch (code) {
    case 'high': return 'danger'
    case 'normal': return 'warning'
    case 'low': return 'info'
    default: return 'info'
  }
}

function resetForm() {
  isEdit.value = false
  editId.value = null
  form.value = {
    jobName: '',
    jobType: 'OTHER',
    department: '',
    headcount: 1,
    urgency: 'normal',
    minEducation: '本科',
    minWorkYears: 0,
    maxWorkYears: 10,
    mustHaveSkills: '',
    niceToHaveSkills: '',
    keywords: '',
    minAge: 22,
    maxAge: 35,
    active: true
  }
  weightEducation.value = 20
  weightExperience.value = 30
  weightSkills.value = 40
}

function editJob(job: any) {
  isEdit.value = true
  editId.value = job.id
  // H12: explicitly map only editable fields to avoid sending null for unknown fields
  form.value = {
    jobName: job.jobName ?? '',
    jobType: job.jobType ?? 'OTHER',
    department: job.department ?? '',
    headcount: job.headcount ?? 1,
    urgency: job.urgency ?? 'normal',
    minEducation: job.minEducation ?? '本科',
    minWorkYears: job.minWorkYears ?? 0,
    maxWorkYears: job.maxWorkYears ?? 10,
    mustHaveSkills: job.mustHaveSkills ?? '',
    niceToHaveSkills: job.niceToHaveSkills ?? '',
    keywords: job.keywords ?? '',
    minAge: job.minAge ?? 22,
    maxAge: job.maxAge ?? 35,
    active: job.active ?? true
  }
  weightEducation.value = Math.round((job.weightEducation || 0.2) * 100)
  weightExperience.value = Math.round((job.weightExperience || 0.3) * 100)
  weightSkills.value = Math.round((job.weightSkills || 0.4) * 100)
  showDialog.value = true
}

async function handleSubmit() {
  await formRef.value?.validate()
  
  // H11: validate weight sum does not exceed 1.0
  const weightSum = weightEducation.value + weightExperience.value + weightSkills.value
  if (weightSum > 100) {
    ElMessage.warning(`权重总和超过100%（当前${weightSum}%），请调整后再提交`)
    return
  }
  
  submitting.value = true
  try {
    const data = {
      ...form.value,
      weightEducation: weightEducation.value / 100,
      weightExperience: weightExperience.value / 100,
      weightSkills: weightSkills.value / 100,
      weightOther: (100 - weightEducation.value - weightExperience.value - weightSkills.value) / 100
    }
    
    if (isEdit.value && editId.value) {
      await jobApi.update(editId.value, data)
      ElMessage.success('更新成功')
    } else {
      await jobApi.create(data)
      ElMessage.success('创建成功')
    }
    
    showDialog.value = false
    loadJobs()
  } catch (e: any) {
    ElMessage.error(e.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

async function deleteJob(job: any) {
  // H10: separate confirm from API call so cancel does not show error
  try {
    await ElMessageBox.confirm('确定要删除这个岗位吗？', '提示', {
      type: 'warning'
    })
  } catch {
    return // user cancelled
  }
  
  try {
    await jobApi.delete(job.id)
    ElMessage.success('删除成功')
    loadJobs()
  } catch (e) {
    ElMessage.error('删除失败')
  }
}

onMounted(() => {
  loadJobs()
  loadJobTypes()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.filter-bar {
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}
</style>
