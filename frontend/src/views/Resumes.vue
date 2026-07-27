<template>
  <div class="resumes-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>简历管理</span>
          <div>
            <el-button @click="openTrash">回收站</el-button>
            <el-button type="primary" @click="showUploadDialog = true">
              <el-icon><Upload /></el-icon>
              上传简历
            </el-button>
          </div>
        </div>
      </template>

      <!-- LLM提供商选择 -->
      <div class="provider-select">
        <span>解析模型：</span>
        <el-select v-model="selectedProvider" placeholder="选择AI模型" style="width: 200px">
          <el-option label="默认模型" value="" />
          <el-option
            v-for="p in providers"
            :key="p.code"
            :label="p.name + (p.available === 'true' ? ' ✓' : ' (未配置)')"
            :value="p.code"
          />
        </el-select>
        <span style="margin-left: 10px; color: #909399; font-size: 12px;">
          选择"默认模型"使用第一个可用的模型
        </span>
      </div>

      <!-- 筛选条件栏 -->
      <div class="filter-bar">
        <el-input
          v-model="filters.candidateName"
          placeholder="姓名搜索"
          clearable
          style="width: 160px"
          @keyup.enter="applyFilters"
        />
        <el-select v-model="filters.education" placeholder="学历" clearable style="width: 120px">
          <el-option label="大专" value="大专" />
          <el-option label="本科" value="本科" />
          <el-option label="硕士" value="硕士" />
          <el-option label="博士" value="博士" />
        </el-select>
        <el-input
          v-model="filters.major"
          placeholder="专业搜索"
          clearable
          style="width: 160px"
          @keyup.enter="applyFilters"
        />
        <el-select v-model="filters.status" placeholder="状态" clearable style="width: 130px">
          <el-option label="QUEUED" value="QUEUED" />
          <el-option label="PARSED" value="PARSED" />
          <el-option label="PARSING" value="PARSING" />
          <el-option label="FAILED" value="FAILED" />
        </el-select>
        <el-select v-model="filters.dedupStatus" placeholder="去重状态" clearable style="width: 150px">
          <el-option label="NEW" value="NEW" />
          <el-option label="DUPLICATE" value="DUPLICATE" />
          <el-option label="PENDING_CONFIRM" value="PENDING_CONFIRM" />
        </el-select>
        <el-button type="primary" @click="applyFilters">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <!-- 解析进度指示 -->
      <div v-if="parsingCount > 0" class="parsing-progress">
        <el-icon class="is-loading"><Loading /></el-icon>
        解析中: {{ parsedCount }}/{{ parsedCount + parsingCount }}
      </div>

      <!-- 简历列表 -->
      <el-table :data="resumes" style="width: 100%" v-loading="loading">
        <el-table-column prop="id" label="ID" width="80" />
        <el-table-column prop="candidateName" label="姓名" width="120" />
        <el-table-column prop="phone" label="手机号" width="140" />
        <el-table-column prop="education" label="学历" width="100" />
        <el-table-column prop="school" label="院校" width="150" />
        <el-table-column prop="workYears" label="工作年限" width="100">
          <template #default="{ row }">
            {{ row.workYears }} 年
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="getStatusType(row.status)">{{ row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="去重状态" width="130">
          <template #default="{ row }">
            <el-tag :type="getDedupStatusType(row.dedupStatus)" size="small">
              {{ row.dedupStatus || '-' }}
            </el-tag>
            <el-button
              v-if="row.duplicateOfId"
              size="small"
              link
              type="primary"
              style="margin-left: 4px"
              @click="viewOriginal(row.duplicateOfId)"
            >
              查看原件
            </el-button>
          </template>
        </el-table-column>
        <el-table-column prop="fileName" label="文件名" min-width="150" show-overflow-tooltip />
        <el-table-column label="意向岗位" width="150" show-overflow-tooltip>
          <template #default="{ row }">
            <el-tag v-if="row.intentPosition" type="warning" size="small">
              {{ row.intentPosition }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="推荐岗位" width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <template v-if="parseSuggestedJobs(row.suggestedJobs).length">
              <el-tag
                v-for="(job, idx) in parseSuggestedJobs(row.suggestedJobs)"
                :key="idx"
                size="small"
                style="margin: 2px"
              >
                {{ job }}
              </el-tag>
            </template>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="200" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="viewResume(row)">查看</el-button>
            <el-button size="small" type="danger" @click="deleteResume(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 上传对话框 -->
    <el-dialog v-model="showUploadDialog" title="上传简历" width="500">
      <el-upload
        ref="uploadRef"
        drag
        :auto-upload="false"
        :on-change="handleFileChange"
        :on-remove="handleFileRemove"
        :file-list="fileList"
        multiple
        accept=".pdf,.doc,.docx,.txt,.rtf"
      >
        <el-icon class="el-icon--upload"><Upload /></el-icon>
        <div class="el-upload__text">
          将文件拖到此处，或<em>点击上传</em>
        </div>
        <template #tip>
          <div class="el-upload__tip">
            支持 PDF、Word、TXT、RTF 格式，单个文件不超过10MB
          </div>
        </template>
      </el-upload>
      
      <template #footer>
        <el-button @click="showUploadDialog = false">取消</el-button>
        <el-button type="primary" :loading="uploading" @click="handleUpload">
          开始上传
        </el-button>
      </template>
    </el-dialog>

    <!-- 回收站对话框 -->
    <el-dialog v-model="showTrashDialog" title="回收站" width="700">
      <el-table :data="trashResumes" v-loading="trashLoading" empty-text="回收站暂无数据">
        <el-table-column prop="id" label="ID" width="60" />
        <el-table-column prop="candidateName" label="姓名" width="120" />
        <el-table-column prop="education" label="学历" width="70" />
        <el-table-column prop="fileName" label="文件名" min-width="150" show-overflow-tooltip />
        <el-table-column prop="deleteReason" label="删除原因" min-width="150" show-overflow-tooltip />
        <el-table-column label="删除时间" width="160">
          <template #default="{ row }">{{ formatTime(row.deletedAt) }}</template>
        </el-table-column>
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" :loading="restoringId === row.id" @click="restoreResume(row)">恢复</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-dialog>

    <!-- 简历详情对话框 -->
    <el-dialog v-model="showDetailDialog" title="简历详情" width="780">
      <el-descriptions :column="2" border v-if="currentResume">
        <el-descriptions-item label="姓名">{{ currentResume.candidateName }}</el-descriptions-item>
        <el-descriptions-item label="手机号">{{ currentResume.phone }}</el-descriptions-item>
        <el-descriptions-item label="邮箱">{{ currentResume.email }}</el-descriptions-item>
        <el-descriptions-item label="性别">{{ currentResume.gender }}</el-descriptions-item>
        <el-descriptions-item label="年龄">{{ currentResume.age }}</el-descriptions-item>
        <el-descriptions-item label="学历">{{ currentResume.education }}</el-descriptions-item>
        <el-descriptions-item label="院校">{{ currentResume.school }}</el-descriptions-item>
        <el-descriptions-item label="专业">{{ currentResume.major }}</el-descriptions-item>
        <el-descriptions-item label="工作年限">{{ currentResume.workYears }} 年</el-descriptions-item>
        <el-descriptions-item label="状态">{{ currentResume.status }}</el-descriptions-item>
        <el-descriptions-item label="去重状态">{{ currentResume.dedupStatus || '-' }}</el-descriptions-item>
        <el-descriptions-item label="技能" :span="2">
          <el-tag v-for="skill in parseSkills(currentResume.skills)" :key="skill" style="margin: 2px">
            {{ skill }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="自我评价" :span="2">
          {{ currentResume.selfEvaluation || '无' }}
        </el-descriptions-item>
      </el-descriptions>

      <!-- 意向分析 -->
      <div class="intent-section" v-if="currentResume">
        <el-divider content-position="left">意向分析</el-divider>

        <div class="intent-row" v-if="currentResume.intentPosition">
          <span class="intent-label">意向岗位：</span>
          <el-tag type="warning" size="large">
            {{ currentResume.intentPosition }}
          </el-tag>
        </div>

        <div class="intent-row" v-if="parseSuggestedJobs(currentResume.suggestedJobs).length">
          <span class="intent-label">推荐岗位：</span>
          <el-tag
            v-for="(job, idx) in parseSuggestedJobs(currentResume.suggestedJobs)"
            :key="idx"
            type="success"
            style="margin: 2px"
          >
            {{ job }}
          </el-tag>
        </div>

        <!-- intentAnalysis JSON 详情 -->
        <template v-if="parsedIntentAnalysis">
          <div class="intent-row" v-if="parsedIntentAnalysis.intentSummary">
            <span class="intent-label">意向概述：</span>
            <div class="intent-text">{{ parsedIntentAnalysis.intentSummary }}</div>
          </div>

          <div class="intent-subsection" v-if="parsedIntentAnalysis.recommendedJobs?.length">
            <div class="intent-subheading">推荐岗位明细</div>
            <el-table :data="parsedIntentAnalysis.recommendedJobs" size="small" border>
              <el-table-column prop="jobName" label="岗位" min-width="120" />
              <el-table-column prop="department" label="部门" width="100" />
              <el-table-column label="匹配分" width="90" align="center">
                <template #default="{ row }">
                  <span :style="{ color: getScoreColor(row.score), fontWeight: 'bold' }">
                    {{ row.score }}
                  </span>
                </template>
              </el-table-column>
              <el-table-column prop="reason" label="推荐理由" min-width="180" show-overflow-tooltip />
            </el-table>
          </div>

          <div class="intent-subsection" v-if="parsedIntentAnalysis.redirectSuggestions?.length">
            <div class="intent-subheading">调剂建议</div>
            <ul class="redirect-list">
              <li v-for="(s, idx) in parsedIntentAnalysis.redirectSuggestions" :key="idx">
                {{ s }}
              </li>
            </ul>
          </div>
        </template>

        <el-empty
          v-if="!currentResume.intentPosition && !parseSuggestedJobs(currentResume.suggestedJobs).length && !parsedIntentAnalysis"
          description="暂无意向分析数据"
          :image-size="60"
        />
      </div>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, onMounted, onUnmounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import type { UploadFile } from 'element-plus'
import { Upload, Loading } from '@element-plus/icons-vue'
import { resumeApi, llmApi } from '../api'

const loading = ref(false)
const uploading = ref(false)
const resumes = ref<any[]>([])
const providers = ref<any[]>([])
const selectedProvider = ref('')
const fileList = ref<UploadFile[]>([])
const showUploadDialog = ref(false)
const showDetailDialog = ref(false)
const showTrashDialog = ref(false)
const trashResumes = ref<any[]>([])
const trashLoading = ref(false)
const restoringId = ref<number | null>(null)
const currentResume = ref<any>(null)

// 筛选条件
const filters = reactive({
  candidateName: '',
  education: '',
  major: '',
  status: '',
  dedupStatus: '',
  minWorkYears: undefined as number | undefined
})

// 解析进度统计
const parsedCount = computed(() => resumes.value.filter(r => r.status === 'PARSED' || r.status === 'FAILED').length)
const parsingCount = computed(() => resumes.value.filter(r => r.status === 'QUEUED' || r.status === 'PARSING').length)

// 自动刷新定时器
let refreshTimer: ReturnType<typeof setInterval> | null = null

async function loadResumes() {
  loading.value = true
  try {
    // 仅传非空参数
    const params: any = {}
    if (filters.candidateName) params.candidateName = filters.candidateName
    if (filters.education) params.education = filters.education
    if (filters.major) params.major = filters.major
    if (filters.status) params.status = filters.status
    if (filters.dedupStatus) params.dedupStatus = filters.dedupStatus
    if (filters.minWorkYears != null) params.minWorkYears = filters.minWorkYears
    resumes.value = await resumeApi.list(params) as any
    updateAutoRefresh()
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}

function applyFilters() {
  loadResumes()
}

function resetFilters() {
  filters.candidateName = ''
  filters.education = ''
  filters.major = ''
  filters.status = ''
  filters.dedupStatus = ''
  filters.minWorkYears = undefined
  loadResumes()
}

// 自动刷新：当存在 PARSING 状态的简历时，每5秒刷新一次
function updateAutoRefresh() {
  if (parsingCount.value > 0) {
    if (!refreshTimer) {
      refreshTimer = setInterval(() => {
        loadResumes()
      }, 5000)
    }
  } else {
    stopAutoRefresh()
  }
}

function stopAutoRefresh() {
  if (refreshTimer) {
    clearInterval(refreshTimer)
    refreshTimer = null
  }
}

async function loadProviders() {
  try {
    providers.value = await llmApi.getProviders() as any
  } catch (e) {
    // ignore
  }
}

function getStatusType(status: string) {
  switch (status) {
    case 'PARSED': return 'success'
    case 'QUEUED': return 'info'
    case 'PARSING': return 'warning'
    case 'FAILED': return 'danger'
    default: return 'info'
  }
}

function getDedupStatusType(dedupStatus: string) {
  switch (dedupStatus) {
    case 'NEW': return 'success'
    case 'DUPLICATE': return 'danger'
    case 'PENDING_CONFIRM': return 'warning'
    default: return 'info'
  }
}

function parseSkills(skills: string): string[] {
  try {
    return JSON.parse(skills)
  } catch {
    return []
  }
}

// 解析 suggestedJobs：可能是 "Java开发(85分);后端架构(78分)" 或 JSON 数组
function parseSuggestedJobs(suggested: any): string[] {
  if (!suggested) return []
  // JSON 数组形式
  if (Array.isArray(suggested)) {
    return suggested.map((j: any) => typeof j === 'string' ? j : `${j.jobName || j.name || ''}${j.score != null ? '(' + j.score + '分)' : ''}`).filter(Boolean)
  }
  if (typeof suggested === 'string') {
    // 尝试 JSON 解析
    try {
      const arr = JSON.parse(suggested)
      if (Array.isArray(arr)) return parseSuggestedJobs(arr)
    } catch {
      // 退化为分号/逗号分隔字符串
    }
    return suggested.split(/[,，;；]/).map(s => s.trim()).filter(Boolean)
  }
  return []
}

// 解析 intentAnalysis JSON 字符串
const parsedIntentAnalysis = computed(() => {
  if (!currentResume.value?.intentAnalysis) return null
  const raw = currentResume.value.intentAnalysis
  if (typeof raw === 'object') return raw
  try {
    return JSON.parse(raw)
  } catch {
    return null
  }
})

function getScoreColor(score: number): string {
  if (score == null) return '#909399'
  if (score >= 85) return '#f56c6c'
  if (score >= 70) return '#e6a23c'
  if (score >= 60) return '#409eff'
  return '#909399'
}

function handleFileChange(file: UploadFile) {
  fileList.value.push(file)
}

function handleFileRemove(_file: any, files: any) {
  fileList.value = files
}

async function handleUpload() {
  if (fileList.value.length === 0) {
    ElMessage.warning('请选择要上传的文件')
    return
  }

  uploading.value = true
  try {
    const files = fileList.value.map(f => f.raw!).filter(Boolean)
    const results = await resumeApi.upload(files, selectedProvider.value) as any
    
    // 检查上传结果
    let successCount = 0
    let failCount = 0
    
    for (const result of results) {
      if (result.error) {
        ElMessage.error(`${result.fileName}: ${result.error}`)
        failCount++
      } else if (result.status === 'FAILED') {
        ElMessage.warning(`${result.fileName}: 解析失败`)
        failCount++
      } else {
        successCount++
      }
    }

    if (successCount > 0) {
      // 上传成功，后台异步解析
      ElMessage.success('上传成功，正在后台解析...')
    }
    if (failCount > 0) {
      ElMessage.warning(`${failCount} 份简历上传或解析失败`)
    }
    
    showUploadDialog.value = false
    fileList.value = []
    loadResumes()
  } catch (e: any) {
    ElMessage.error(e.message || '上传失败')
  } finally {
    uploading.value = false
  }
}

async function viewResume(resume: any) {
  // 拉取完整简历数据以获取意向分析字段
  try {
    currentResume.value = await resumeApi.get(resume.id) as any
  } catch {
    currentResume.value = resume
  }
  showDetailDialog.value = true
}

async function viewOriginal(duplicateOfId: number) {
  try {
    const original = await resumeApi.get(duplicateOfId) as any
    currentResume.value = original
    showDetailDialog.value = true
  } catch (e: any) {
    ElMessage.error(e.message || '查看原件失败')
  }
}

async function deleteResume(resume: any) {
  // H10: separate confirm from API call so cancel does not show error
  try {
    await ElMessageBox.confirm('确定要删除这份简历吗？', '提示', {
      type: 'warning'
    })
  } catch {
    return // user cancelled
  }
  
  try {
    await resumeApi.delete(resume.id)
    ElMessage.success('删除成功')
    loadResumes()
  } catch (e) {
    ElMessage.error('删除失败')
  }
}

async function openTrash() {
  showTrashDialog.value = true
  trashLoading.value = true
  try {
    trashResumes.value = await resumeApi.trash() as any
  } catch (e: any) {
    ElMessage.error(e.message || '加载回收站失败')
  } finally {
    trashLoading.value = false
  }
}

async function restoreResume(resume: any) {
  restoringId.value = resume.id
  try {
    await resumeApi.restore(resume.id)
    ElMessage.success('简历已恢复')
    trashResumes.value = trashResumes.value.filter(item => item.id !== resume.id)
    await loadResumes()
  } catch (e: any) {
    ElMessage.error(e.message || '恢复失败')
  } finally {
    restoringId.value = null
  }
}

function formatTime(value: string) {
  if (!value) return ''
  return value.replace('T', ' ').substring(0, 19)
}

onMounted(() => {
  loadResumes()
  loadProviders()
})

onUnmounted(() => {
  stopAutoRefresh()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.provider-select {
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 8px;
}

.filter-bar {
  margin-bottom: 16px;
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.parsing-progress {
  margin-bottom: 12px;
  padding: 8px 12px;
  background: #fdf6ec;
  color: #e6a23c;
  border-radius: 4px;
  font-size: 13px;
  display: flex;
  align-items: center;
  gap: 6px;
}

.intent-section {
  margin-top: 8px;
}

.intent-row {
  display: flex;
  align-items: flex-start;
  margin-bottom: 12px;
  gap: 8px;
  flex-wrap: wrap;
}

.intent-label {
  font-weight: bold;
  color: #303133;
  min-width: 80px;
}

.intent-text {
  flex: 1;
  color: #606266;
  line-height: 1.6;
  background: #f5f7fa;
  padding: 8px 12px;
  border-radius: 4px;
  min-width: 200px;
}

.intent-subsection {
  margin-bottom: 16px;
}

.intent-subheading {
  font-weight: bold;
  color: #303133;
  margin-bottom: 8px;
  padding-left: 8px;
  border-left: 3px solid #409eff;
}

.redirect-list {
  margin: 0;
  padding-left: 20px;
  color: #606266;
  line-height: 1.8;
}
</style>
