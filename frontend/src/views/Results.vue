<template>
  <div class="results-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>筛选结果</span>
          <div>
            <el-button @click="loadResults">
              <el-icon><Refresh /></el-icon>
              刷新
            </el-button>
            <el-button type="success" :loading="exporting" @click="exportCsv">
              <el-icon><Download /></el-icon>
              导出CSV
            </el-button>
          </div>
        </div>
      </template>

      <!-- 筛选条件 -->
      <div class="filter-bar">
        <el-input
          v-model="filterName"
          placeholder="候选人姓名"
          clearable
          style="width: 150px"
        />
        <el-input
          v-model="filterJobName"
          placeholder="岗位名称"
          clearable
          style="width: 150px; margin-left: 8px"
        />
        <el-select v-model="filterRecommend" placeholder="推荐等级" clearable style="width: 130px; margin-left: 8px">
          <el-option label="强烈推荐" value="强烈推荐" />
          <el-option label="推荐" value="推荐" />
          <el-option label="待定" value="待定" />
          <el-option label="不推荐" value="不推荐" />
        </el-select>
        <el-select v-model="filterEducation" placeholder="学历" clearable style="width: 110px; margin-left: 8px">
          <el-option label="博士" value="博士" />
          <el-option label="硕士" value="硕士" />
          <el-option label="本科" value="本科" />
          <el-option label="大专" value="大专" />
          <el-option label="高中" value="高中" />
        </el-select>
        <el-select v-model="filterDedup" placeholder="去重状态" clearable style="width: 130px; margin-left: 8px">
          <el-option label="新候选人" value="NEW" />
          <el-option label="重复" value="DUPLICATE" />
          <el-option label="待确认" value="PENDING_CONFIRM" />
        </el-select>
        <el-select v-model="filterScoreRange" placeholder="分数区间" clearable style="width: 130px; margin-left: 8px">
          <el-option label="90-100 (强烈推荐线)" value="90-100" />
          <el-option label="75-89 (推荐线)" value="75-89" />
          <el-option label="60-74 (待定线)" value="60-74" />
          <el-option label="<60 (不推荐)" value="0-59" />
        </el-select>
        <el-input
          v-model="filterSkill"
          placeholder="匹配技能（如Java）"
          clearable
          style="width: 160px; margin-left: 8px"
        />
        <el-button type="primary" style="margin-left: 8px" @click="applyFilters">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
        <span class="result-count" v-if="!loading">共 {{ filteredResults.length }} 条结果</span>
      </div>

      <!-- 候选人汇总（选了候选人筛选时展示） -->
      <div class="candidate-summary" v-if="filterName && filteredResults.length > 0">
        <el-tag type="info" size="large">
          候选人「{{ filterName }}」共匹配 {{ filteredResults.length }} 个岗位
        </el-tag>
        <el-tag
          v-if="filteredResults.some(r => r.dedupStatus === 'DUPLICATE')"
          type="warning"
          size="large"
          style="margin-left: 8px"
        >
          ⚠ 存在重复简历
        </el-tag>
      </div>

      <!-- 结果列表 -->
      <el-table :data="filteredResults" style="width: 100%" v-loading="loading" @sort-change="handleSortChange">
        <el-table-column prop="resume.candidateName" label="候选人" width="120" sortable="custom" />
        <el-table-column prop="resume.education" label="学历" width="80" />
        <el-table-column prop="resume.workYears" label="年限" width="70" sortable="custom" />
        <el-table-column prop="job.jobName" label="岗位" width="150" />
        <el-table-column prop="totalScore" label="得分" width="100" sortable="custom">
          <template #default="{ row }">
            <span :style="{ color: getScoreColor(row.totalScore), fontWeight: 'bold', fontSize: '16px' }">
              {{ row.totalScore }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="关键词匹配度" width="120" sortable>
          <template #default="{ row }">
            <el-tag
              v-if="row.keywordScore != null"
              :type="getKeywordScoreType(row.keywordScore)"
              size="small"
            >
              {{ row.keywordScore }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="recommendation" label="推荐等级" width="120">
          <template #default="{ row }">
            <el-tag :type="getRecommendType(row.recommendation)" effect="dark">
              {{ row.recommendation }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="去重" width="90">
          <template #default="{ row }">
            <el-tag
              v-if="row.resume?.dedupStatus && row.resume.dedupStatus !== 'NEW'"
              :type="getDedupType(row.resume.dedupStatus)"
              size="small"
            >
              {{ getDedupLabel(row.resume.dedupStatus) }}
            </el-tag>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column prop="matchedSkills" label="匹配技能" min-width="150" show-overflow-tooltip />
        <el-table-column prop="missingSkills" label="缺少技能" min-width="150" show-overflow-tooltip />
        <el-table-column prop="summary" label="总结" min-width="200" show-overflow-tooltip />
        <el-table-column prop="llmProvider" label="模型" width="100" />
        <el-table-column label="操作" width="180" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="viewDetail(row)">详情</el-button>
            <el-button size="small" type="success" @click="openInterviewDialog(row)">安排面试</el-button>
          </template>
        </el-table-column>
      </el-table>

      <!-- 分页 -->
      <div class="pagination-bar" v-if="pagedResults.length < filteredResults.length || currentPage > 1">
        <el-pagination
          v-model:current-page="currentPage"
          :page-size="pageSize"
          :total="filteredResults.length"
          layout="prev, pager, next, total"
          background
        />
      </div>
    </el-card>

    <!-- 详情对话框 -->
    <el-dialog v-model="showDetail" title="筛选详情" width="700">
      <el-descriptions :column="2" border v-if="currentResult">
        <el-descriptions-item label="候选人">{{ currentResult.resume?.candidateName }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ currentResult.job?.jobName }}</el-descriptions-item>
        <el-descriptions-item label="学历">{{ currentResult.resume?.education || '-' }}</el-descriptions-item>
        <el-descriptions-item label="工作年限">{{ currentResult.resume?.workYears || '-' }} 年</el-descriptions-item>
        <el-descriptions-item label="综合得分" :span="2">
          <span :style="{ color: getScoreColor(currentResult.totalScore), fontSize: '24px', fontWeight: 'bold' }">
            {{ currentResult.totalScore }} 分
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="推荐等级" :span="2">
          <el-tag :type="getRecommendType(currentResult.recommendation)" size="large">
            {{ currentResult.recommendation }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="关键词命中" :span="2">{{ currentResult.keywordMatch || '无' }}</el-descriptions-item>
        <el-descriptions-item label="关键词匹配度" :span="2">
          <el-tag
            v-if="currentResult.keywordScore != null"
            :type="getKeywordScoreType(currentResult.keywordScore)"
            size="large"
          >
            {{ currentResult.keywordScore }}
          </el-tag>
          <span v-else>-</span>
        </el-descriptions-item>
        <el-descriptions-item label="学历匹配分析" :span="2">{{ currentResult.educationAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="经验匹配分析" :span="2">{{ currentResult.experienceAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="技能匹配分析" :span="2">{{ currentResult.skillsAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="匹配技能" :span="2">
          <el-tag v-for="skill in splitSkills(currentResult.matchedSkills)" :key="skill" type="success" style="margin: 2px">
            {{ skill }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="缺少技能" :span="2">
          <el-tag v-for="skill in splitSkills(currentResult.missingSkills)" :key="skill" type="danger" style="margin: 2px">
            {{ skill }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="亮点" :span="2">{{ currentResult.highlights }}</el-descriptions-item>
        <el-descriptions-item label="顾虑" :span="2">{{ currentResult.concerns }}</el-descriptions-item>
        <el-descriptions-item label="总结" :span="2">
          <strong>{{ currentResult.summary }}</strong>
        </el-descriptions-item>
        <el-descriptions-item label="使用模型">{{ currentResult.llmProvider || '默认' }}</el-descriptions-item>
        <el-descriptions-item label="筛选时间">{{ currentResult.createdAt }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>

    <!-- 安排面试对话框 -->
    <el-dialog v-model="showInterviewDialog" title="安排面试" width="600">
      <el-form :model="interviewForm" label-width="100px" v-if="interviewForm">
        <el-form-item label="候选人姓名">
          <el-input v-model="interviewForm.candidateName" placeholder="候选人姓名" disabled />
        </el-form-item>
        <el-form-item label="联系电话">
          <el-input v-model="interviewForm.candidatePhone" placeholder="联系电话" disabled />
        </el-form-item>
        <el-form-item label="应聘岗位">
          <el-input v-model="interviewForm.positionName" placeholder="应聘岗位" disabled />
        </el-form-item>
        <el-form-item label="部门">
          <el-input v-model="interviewForm.department" placeholder="部门" disabled />
        </el-form-item>
        <el-form-item label="面试轮次">
          <el-select v-model="interviewForm.interviewRound" placeholder="选择面试轮次" style="width: 100%">
            <el-option label="初试" value="初试" />
            <el-option label="复试" value="复试" />
            <el-option label="终试" value="终试" />
          </el-select>
        </el-form-item>
        <el-form-item label="面试官">
          <el-input v-model="interviewForm.interviewerName" placeholder="面试官姓名" />
        </el-form-item>
        <el-form-item label="面试时间">
          <el-date-picker
            v-model="interviewForm.interviewTime"
            type="datetime"
            placeholder="选择面试时间"
            style="width: 100%"
          />
        </el-form-item>
        <el-form-item label="面试地点">
          <el-input v-model="interviewForm.location" placeholder="面试地点/线上会议链接" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="interviewForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showInterviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="submittingInterview" @click="submitInterview">确认安排</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { Refresh, Download } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { screeningApi, recruitmentApi } from '../api'

const loading = ref(false)
const exporting = ref(false)
const results = ref<any[]>([])

// 筛选条件
const filterRecommend = ref('')
const filterName = ref('')
const filterJobName = ref('')
const filterEducation = ref('')
const filterDedup = ref('')
const filterScoreRange = ref('')
const filterSkill = ref('')

// 排序
const sortProp = ref('')
const sortOrder = ref('')

// 分页
const currentPage = ref(1)
const pageSize = 50

const showDetail = ref(false)
const currentResult = ref<any>(null)

// 安排面试
const showInterviewDialog = ref(false)
const submittingInterview = ref(false)
const interviewForm = ref<any>(null)
const currentResultId = ref<number | null>(null)

function openInterviewDialog(row: any) {
  currentResultId.value = row.id
  interviewForm.value = {
    candidateName: row.resume?.candidateName || '',
    candidatePhone: row.resume?.phone || '',
    positionName: row.job?.jobName || '',
    department: row.job?.department || '',
    interviewRound: '初试',
    interviewerName: '',
    interviewTime: null,
    location: '',
    remark: ''
  }
  showInterviewDialog.value = true
}

async function submitInterview() {
  if (!currentResultId.value) {
    ElMessage.error('无法确定筛选结果ID')
    return
  }
  if (!interviewForm.value.interviewerName) {
    ElMessage.warning('请填写面试官姓名')
    return
  }
  if (!interviewForm.value.interviewTime) {
    ElMessage.warning('请选择面试时间')
    return
  }
  submittingInterview.value = true
  try {
    const payload = {
      candidateName: interviewForm.value.candidateName,
      candidatePhone: interviewForm.value.candidatePhone,
      positionName: interviewForm.value.positionName,
      department: interviewForm.value.department,
      interviewRound: interviewForm.value.interviewRound,
      interviewerName: interviewForm.value.interviewerName,
      interviewTime: interviewForm.value.interviewTime,
      location: interviewForm.value.location,
      remark: interviewForm.value.remark
    }
    await recruitmentApi.createInterviewFromResult(currentResultId.value, payload)
    ElMessage.success('面试安排成功')
    showInterviewDialog.value = false
  } catch (e: any) {
    ElMessage.error(e.message || '安排面试失败')
  } finally {
    submittingInterview.value = false
  }
}

const filteredResults = computed(() => {
  let list = results.value.filter(r => {
    // 推荐等级
    if (filterRecommend.value && r.recommendation !== filterRecommend.value) return false
    // 岗位名称
    if (filterJobName.value) {
      const job = filterJobName.value.toLowerCase()
      if (!r.job?.jobName?.toLowerCase().includes(job)) return false
    }
    // 候选人姓名
    if (filterName.value) {
      const name = filterName.value.toLowerCase()
      if (!r.resume?.candidateName?.toLowerCase().includes(name)) return false
    }
    // 学历
    if (filterEducation.value && r.resume?.education !== filterEducation.value) return false
    // 去重状态
    if (filterDedup.value && r.resume?.dedupStatus !== filterDedup.value) return false
    // 分数区间
    if (filterScoreRange.value) {
      const [min, max] = filterScoreRange.value.split('-').map(Number)
      if (r.totalScore < min || r.totalScore > max) return false
    }
    // 匹配技能
    if (filterSkill.value) {
      const skill = filterSkill.value.toLowerCase()
      const matched = (r.matchedSkills || '').toLowerCase()
      if (!matched.includes(skill)) return false
    }
    return true
  })

  // 排序
  if (sortProp.value) {
    const prop = sortProp.value
    const order = sortOrder.value === 'ascending' ? 1 : -1
    list = [...list].sort((a, b) => {
      let valA, valB
      if (prop === 'resume.candidateName') {
        valA = a.resume?.candidateName || ''
        valB = b.resume?.candidateName || ''
        return valA.localeCompare(valB, 'zh-CN') * order
      }
      if (prop === 'resume.workYears') {
        valA = a.resume?.workYears || 0
        valB = b.resume?.workYears || 0
        return (valA - valB) * order
      }
      valA = a[prop] ?? 0
      valB = b[prop] ?? 0
      return (valA - valB) * order
    })
  }

  return list
})

// 分页后的数据
const pagedResults = computed(() => {
  const start = (currentPage.value - 1) * pageSize
  return filteredResults.value.slice(start, start + pageSize)
})

function handleSortChange({ prop, order }: { prop: string; order: string | null }) {
  sortProp.value = prop || ''
  sortOrder.value = order || ''
}

function applyFilters() {
  currentPage.value = 1
}

function resetFilters() {
  filterRecommend.value = ''
  filterName.value = ''
  filterJobName.value = ''
  filterEducation.value = ''
  filterDedup.value = ''
  filterScoreRange.value = ''
  filterSkill.value = ''
  currentPage.value = 1
}

async function loadResults() {
  loading.value = true
  try {
    results.value = await screeningApi.getResults() as any
  } catch (e) {
    // ignore
  } finally {
    loading.value = false
  }
}

async function exportCsv() {
  exporting.value = true
  try {
    const blob = await screeningApi.exportResults() as any
    const url = window.URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = 'screening_results.csv'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.URL.revokeObjectURL(url)
    ElMessage.success('导出成功')
  } catch (e: any) {
    ElMessage.error(e.message || '导出失败')
  } finally {
    exporting.value = false
  }
}

function viewDetail(result: any) {
  currentResult.value = result
  showDetail.value = true
}

function splitSkills(skills: string): string[] {
  if (!skills || skills === '无') return []
  return skills.split(/[,，;；]/).map(s => s.trim()).filter(Boolean)
}

function getScoreColor(score: number): string {
  if (score >= 90) return '#f56c6c'
  if (score >= 75) return '#e6a23c'
  if (score >= 60) return '#409eff'
  return '#909399'
}

function getRecommendType(recommend: string): string {
  if (recommend === '强烈推荐') return 'danger'
  if (recommend === '推荐') return 'warning'
  if (recommend === '待定') return 'info'
  return ''
}

function getKeywordScoreType(score: number): string {
  if (score >= 80) return 'success'
  if (score >= 60) return 'warning'
  return 'danger'
}

function getDedupType(status: string): string {
  if (status === 'DUPLICATE') return 'danger'
  if (status === 'PENDING_CONFIRM') return 'warning'
  return 'success'
}

function getDedupLabel(status: string): string {
  if (status === 'DUPLICATE') return '重复'
  if (status === 'PENDING_CONFIRM') return '待确认'
  return '新'
}

onMounted(() => {
  loadResults()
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
  flex-wrap: wrap;
  gap: 0;
}

.result-count {
  margin-left: 12px;
  color: #909399;
  font-size: 13px;
}

.candidate-summary {
  margin-bottom: 12px;
  padding: 8px 12px;
  background: #f4f4f5;
  border-radius: 4px;
}

.pagination-bar {
  margin-top: 16px;
  display: flex;
  justify-content: center;
}
</style>
