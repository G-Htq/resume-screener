<template>
  <div class="screening-page">
    <!-- 顶部：模式切换 + 模型选择 + 全量筛选 -->
    <el-card style="margin-bottom: 20px">
      <div class="top-bar">
        <el-radio-group v-model="mode" @change="onModeChange">
          <el-radio-button label="single">单简历全岗位</el-radio-button>
          <el-radio-button label="multi">多简历单岗位</el-radio-button>
          <el-radio-button label="all">全量筛选</el-radio-button>
        </el-radio-group>

        <div class="top-right">
          <el-button type="primary" plain @click="router.push('/results')">
            查看已保存结果（{{ results.length }}）
          </el-button>
          <el-select v-model="selectedProvider" placeholder="选择AI模型" size="default" style="width: 200px">
            <el-option label="默认模型" value="" />
            <el-option
              v-for="p in providers"
              :key="p.code"
              :label="p.name + (p.available === 'true' ? ' ✓' : '')"
              :value="p.code"
            />
          </el-select>

          <el-button
            v-if="mode === 'all'"
            type="danger"
            :loading="autoScreening"
            @click="screenAllAuto"
          >
            🚀 一键全量筛选
          </el-button>
        </div>
      </div>

      <!-- 全量筛选后台处理提示 -->
      <el-alert
        v-if="autoScreening"
        title="批量筛选已提交，正在后台处理..."
        type="info"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      />
    </el-card>

    <!-- 模式一：单简历全岗位 -->
    <el-row v-if="mode === 'single'" :gutter="20">
      <!-- 左侧：选择简历 -->
      <el-col :span="10">
        <el-card>
          <template #header>
            <span>选择简历</span>
          </template>
          
          <el-table
            :data="resumes"
            style="width: 100%"
            highlight-current-row
            @current-change="selectResume"
            v-loading="loadingResumes"
          >
            <el-table-column prop="candidateName" label="姓名" width="100" />
            <el-table-column prop="education" label="学历" width="80" />
            <el-table-column prop="workYears" label="年限" width="80">
              <template #default="{ row }">{{ row.workYears }}年</template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 'PARSED' ? 'success' : 'warning'" size="small">
                  {{ row.status }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 右侧：选择岗位并筛选 -->
      <el-col :span="14">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>选择岗位并筛选</span>
              <el-button
                type="primary"
                :disabled="!selectedResume"
                :loading="screening"
                @click="screenAllJobs"
              >
                筛选所有岗位
              </el-button>
            </div>
          </template>

          <el-table :data="jobs" style="width: 100%" v-loading="loadingJobs">
            <el-table-column prop="jobName" label="岗位名称" width="150" />
            <el-table-column prop="department" label="部门" width="100" />
            <el-table-column prop="minEducation" label="学历" width="80" />
            <el-table-column label="年限" width="100">
              <template #default="{ row }">{{ row.minWorkYears }}-{{ row.maxWorkYears }}年</template>
            </el-table-column>
            <el-table-column label="操作" width="100">
              <template #default="{ row }">
                <el-button
                  size="small"
                  type="primary"
                  :disabled="!selectedResume || !row.active"
                  :loading="screeningJobId === row.id"
                  @click="screenOneJob(row)"
                >
                  筛选
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <!-- 筛选结果 -->
        <el-card style="margin-top: 20px" v-if="results.length > 0">
          <template #header>
            <span>筛选结果</span>
          </template>
          
          <el-table :data="results" style="width: 100%">
            <el-table-column prop="job.jobName" label="岗位" width="150" />
            <el-table-column prop="totalScore" label="得分" width="100">
              <template #default="{ row }">
                <span :style="{ color: getScoreColor(row.totalScore), fontWeight: 'bold' }">
                  {{ row.totalScore }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="关键词匹配度" width="120">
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
            <el-table-column prop="recommendation" label="推荐" width="100">
              <template #default="{ row }">
                <el-tag :type="getRecommendType(row.recommendation)">
                  {{ row.recommendation }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="summary" label="总结" min-width="200" show-overflow-tooltip />
            <el-table-column label="操作" width="80">
              <template #default="{ row }">
                <el-button size="small" @click="viewDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>

          <!-- 意向分析（单简历模式） -->
          <div class="intent-section" v-if="selectedResume && (selectedResume.intentPosition || parseSuggestedJobs(selectedResume.suggestedJobs).length)">
            <el-divider content-position="left">意向分析</el-divider>
            <div class="intent-row" v-if="selectedResume.intentPosition">
              <span class="intent-label">意向岗位：</span>
              <el-tag type="warning" size="large">
                {{ selectedResume.intentPosition }}
              </el-tag>
            </div>
            <div class="intent-row" v-if="parseSuggestedJobs(selectedResume.suggestedJobs).length">
              <span class="intent-label">推荐岗位：</span>
              <el-tag
                v-for="(job, idx) in parseSuggestedJobs(selectedResume.suggestedJobs)"
                :key="idx"
                type="success"
                style="margin: 2px"
              >
                {{ job }}
              </el-tag>
            </div>
            <div class="intent-link">
              <el-button size="small" link type="primary" @click="goToResumeDetail(selectedResume)">
                查看完整意向分析 →
              </el-button>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 模式二：多简历单岗位 -->
    <el-row v-else-if="mode === 'multi'" :gutter="20">
      <!-- 左侧：选择岗位 -->
      <el-col :span="10">
        <el-card>
          <template #header>
            <span>选择岗位（单选）</span>
          </template>
          
          <el-table
            :data="jobs"
            style="width: 100%"
            highlight-current-row
            @current-change="selectJob"
            v-loading="loadingJobs"
          >
            <el-table-column prop="jobName" label="岗位名称" width="150" />
            <el-table-column prop="department" label="部门" width="100" />
            <el-table-column prop="minEducation" label="学历" width="80" />
            <el-table-column label="年限" width="100">
              <template #default="{ row }">{{ row.minWorkYears }}-{{ row.maxWorkYears }}年</template>
            </el-table-column>
            <el-table-column prop="active" label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.active ? 'success' : 'info'" size="small">
                  {{ row.active ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>

      <!-- 右侧：选择多份简历并批量筛选 -->
      <el-col :span="14">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>选择简历（多选）</span>
              <div>
                <span v-if="selectedJob" style="margin-right: 10px; color: #409eff;">
                  已选岗位: {{ selectedJob.jobName }}
                </span>
                <el-button
                  type="primary"
                  :disabled="!selectedJob || selectedResumes.length === 0"
                  :loading="batchScreening"
                  @click="batchScreenSelected"
                >
                  批量筛选选中简历 ({{ selectedResumes.length }})
                </el-button>
              </div>
            </div>
          </template>

          <el-table
            :data="resumes"
            style="width: 100%"
            v-loading="loadingResumes"
            @selection-change="onSelectionChange"
          >
            <el-table-column type="selection" width="50" />
            <el-table-column prop="candidateName" label="姓名" width="100" />
            <el-table-column prop="education" label="学历" width="80" />
            <el-table-column prop="workYears" label="年限" width="80">
              <template #default="{ row }">{{ row.workYears }}年</template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="80">
              <template #default="{ row }">
                <el-tag :type="row.status === 'PARSED' ? 'success' : 'warning'" size="small">
                  {{ row.status }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>
        </el-card>

        <!-- 批量筛选结果 -->
        <el-card style="margin-top: 20px" v-if="results.length > 0">
          <template #header>
            <span>筛选结果</span>
          </template>
          
          <el-table :data="results" style="width: 100%">
            <el-table-column prop="resume.candidateName" label="姓名" width="120" />
            <el-table-column prop="job.jobName" label="岗位" width="150" />
            <el-table-column prop="totalScore" label="得分" width="100">
              <template #default="{ row }">
                <span :style="{ color: getScoreColor(row.totalScore), fontWeight: 'bold' }">
                  {{ row.totalScore }}
                </span>
              </template>
            </el-table-column>
            <el-table-column label="关键词匹配度" width="120">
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
            <el-table-column prop="recommendation" label="推荐" width="100">
              <template #default="{ row }">
                <el-tag :type="getRecommendType(row.recommendation)">
                  {{ row.recommendation }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="summary" label="总结" min-width="200" show-overflow-tooltip />
            <el-table-column label="操作" width="80">
              <template #default="{ row }">
                <el-button size="small" @click="viewDetail(row)">详情</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-col>
    </el-row>

    <!-- 模式三：全量筛选结果 -->
    <el-card v-else>
      <template #header>
        <span>全量筛选结果</span>
      </template>
      <el-table :data="results" style="width: 100%" v-loading="autoScreening">
        <el-table-column prop="resume.candidateName" label="候选人" width="120" />
        <el-table-column prop="job.jobName" label="岗位" width="150" />
        <el-table-column prop="totalScore" label="得分" width="100">
          <template #default="{ row }">
            <span :style="{ color: getScoreColor(row.totalScore), fontWeight: 'bold' }">
              {{ row.totalScore }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="关键词匹配度" width="120">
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
        <el-table-column prop="recommendation" label="推荐" width="100">
          <template #default="{ row }">
            <el-tag :type="getRecommendType(row.recommendation)">
              {{ row.recommendation }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="summary" label="总结" min-width="200" show-overflow-tooltip />
        <el-table-column label="操作" width="80">
          <template #default="{ row }">
            <el-button size="small" @click="viewDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 详情对话框 -->
    <el-dialog v-model="showDetail" title="筛选详情" width="600">
      <el-descriptions :column="1" border v-if="currentResult">
        <el-descriptions-item label="候选人">{{ currentResult.resume?.candidateName }}</el-descriptions-item>
        <el-descriptions-item label="岗位">{{ currentResult.job?.jobName }}</el-descriptions-item>
        <el-descriptions-item label="综合得分">
          <span :style="{ color: getScoreColor(currentResult.totalScore), fontSize: '20px', fontWeight: 'bold' }">
            {{ currentResult.totalScore }}
          </span>
        </el-descriptions-item>
        <el-descriptions-item label="推荐等级">
          <el-tag :type="getRecommendType(currentResult.recommendation)" size="large">
            {{ currentResult.recommendation }}
          </el-tag>
        </el-descriptions-item>
        <el-descriptions-item label="关键词命中">{{ currentResult.keywordMatch || '无' }}</el-descriptions-item>
        <el-descriptions-item label="关键词匹配度">
          <el-tag
            v-if="currentResult.keywordScore != null"
            :type="getKeywordScoreType(currentResult.keywordScore)"
            size="large"
          >
            {{ currentResult.keywordScore }}
          </el-tag>
          <span v-else>-</span>
        </el-descriptions-item>
        <el-descriptions-item label="学历分析">{{ currentResult.educationAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="经验分析">{{ currentResult.experienceAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="技能分析">{{ currentResult.skillsAnalysis }}</el-descriptions-item>
        <el-descriptions-item label="匹配技能">{{ currentResult.matchedSkills }}</el-descriptions-item>
        <el-descriptions-item label="缺少技能">{{ currentResult.missingSkills }}</el-descriptions-item>
        <el-descriptions-item label="亮点">{{ currentResult.highlights }}</el-descriptions-item>
        <el-descriptions-item label="顾虑">{{ currentResult.concerns }}</el-descriptions-item>
        <el-descriptions-item label="总结">{{ currentResult.summary }}</el-descriptions-item>
        <el-descriptions-item label="使用模型">{{ currentResult.llmProvider || '默认' }}</el-descriptions-item>
      </el-descriptions>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { resumeApi, jobApi, screeningApi, llmApi } from '../api'

const router = useRouter()

const loadingResumes = ref(false)
const loadingJobs = ref(false)
const screening = ref(false)
const autoScreening = ref(false)
const batchScreening = ref(false)
const screeningJobId = ref<number | null>(null)
const resumes = ref<any[]>([])
const jobs = ref<any[]>([])
const providers = ref<any[]>([])
const selectedResume = ref<any>(null)
const selectedJob = ref<any>(null)
const selectedResumes = ref<any[]>([])
const selectedProvider = ref('')
const results = ref<any[]>([])
const showDetail = ref(false)
const currentResult = ref<any>(null)

// 模式: single(单简历全岗位) / multi(多简历单岗位) / all(全量筛选)
const mode = ref<'single' | 'multi' | 'all'>('single')

function onModeChange() {
  // 切换模式时清空结果与选择
  results.value = []
  selectedResume.value = null
  selectedJob.value = null
  selectedResumes.value = []
}

async function loadData() {
  loadingResumes.value = true
  loadingJobs.value = true
  
  try {
    const [resumeData, jobData, providerData] = await Promise.all([
      resumeApi.list(),
      jobApi.list(),
      llmApi.getProviders()
    ])
    resumes.value = resumeData as any
    jobs.value = jobData as any
    providers.value = providerData as any
  } catch (e) {
    // ignore
  } finally {
    loadingResumes.value = false
    loadingJobs.value = false
  }
}

function selectResume(row: any) {
  selectedResume.value = row
}

function selectJob(row: any) {
  selectedJob.value = row
}

function onSelectionChange(rows: any[]) {
  selectedResumes.value = rows
}

// 模式一：单简历对所有岗位
async function screenAllJobs() {
  if (!selectedResume.value) return
  
  screening.value = true
  try {
    results.value = await screeningApi.screenOneVsAllJobs(
      selectedResume.value.id,
      selectedProvider.value
    ) as any
    ElMessage.success(`筛选完成，共 ${results.value.length} 个结果`)
    refreshResults()
  } catch (e: any) {
    ElMessage.error(e.message || '筛选失败')
  } finally {
    screening.value = false
  }
}

async function screenOneJob(job: any) {
  if (!selectedResume.value) return
  
  screeningJobId.value = job.id
  try {
    const result = await screeningApi.screenOneVsOne(
      selectedResume.value.id,
      job.id,
      selectedProvider.value
    ) as any
    
    // 更新结果列表
    const index = results.value.findIndex(r => r.job?.id === job.id)
    if (index >= 0) {
      results.value[index] = result
    } else {
      results.value.push(result)
    }
    
    ElMessage.success('筛选完成')
    refreshResults()
  } catch (e: any) {
    ElMessage.error(e.message || '筛选失败')
  } finally {
    screeningJobId.value = null
  }
}

// 模式二：批量筛选选中的简历对单个岗位
// 逐个调用 screenOneVsOne，因为 screenAllVsOneJob 会筛所有简历而非选中简历
async function batchScreenSelected() {
  if (!selectedJob.value || selectedResumes.value.length === 0) return
  
  batchScreening.value = true
  results.value = []
  const total = selectedResumes.value.length
  let success = 0
  let fail = 0
  
  try {
    for (let i = 0; i < selectedResumes.value.length; i++) {
      const r = selectedResumes.value[i]
      try {
        const result = await screeningApi.screenOneVsOne(
          r.id,
          selectedJob.value.id,
          selectedProvider.value
        ) as any
        results.value.push(result)
        success++
      } catch (e: any) {
        fail++
        ElMessage.error(`${r.candidateName}: ${e.message || '筛选失败'}`)
      }
    }
    ElMessage.success(`批量筛选完成：成功 ${success}/${total}，失败 ${fail}`)
    refreshResults()
  } finally {
    batchScreening.value = false
  }
}

// 模式三：全量筛选
async function screenAllAuto() {
  autoScreening.value = true
  try {
    const res: any = await screeningApi.screenAll(selectedProvider.value)
    // 兼容两种返回：直接数组 或 { results, total, ... } 统计对象
    if (Array.isArray(res)) {
      results.value = res
      ElMessage.success(`全量筛选完成！共 ${res.length} 个结果`)
    } else {
      results.value = res.results || []
      ElMessage.success(`全量筛选完成！共 ${res.total} 个结果：强烈推荐 ${res.strongRecommend}、推荐 ${res.recommend}、待定 ${res.pending}、不推荐 ${res.notRecommend}`)
    }
    refreshResults()
  } catch (e: any) {
    ElMessage.error(e.message || '全量筛选失败')
  } finally {
    autoScreening.value = false
  }
}

// 筛选完成后自动刷新结果（从后端拉取最新）
async function refreshResults() {
  try {
    results.value = await screeningApi.getResults() as any
  } catch (e) {
    // 保留已有结果
  }
}

function viewDetail(result: any) {
  currentResult.value = result
  showDetail.value = true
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

// 解析 suggestedJobs
function parseSuggestedJobs(suggested: any): string[] {
  if (!suggested) return []
  if (Array.isArray(suggested)) {
    return suggested.map((j: any) => typeof j === 'string' ? j : `${j.jobName || j.name || ''}${j.score != null ? '(' + j.score + '分)' : ''}`).filter(Boolean)
  }
  if (typeof suggested === 'string') {
    try {
      const arr = JSON.parse(suggested)
      if (Array.isArray(arr)) return parseSuggestedJobs(arr)
    } catch {
      // 退化为分隔字符串
    }
    return suggested.split(/[,，;；]/).map(s => s.trim()).filter(Boolean)
  }
  return []
}

// 跳转到简历详情页查看完整意向分析
function goToResumeDetail(resume: any) {
  // 切换到简历页并打开详情：通过路由或直接提示
  // 此处通过 router 跳转（若可用）或提示用户前往简历管理查看
  ElMessage.info(`请前往「简历管理」查看「${resume.candidateName}」的完整意向分析`)
}

onMounted(() => {
  loadData()
  refreshResults()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.top-bar {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 12px;
}

.top-right {
  display: flex;
  align-items: center;
  gap: 10px;
}

.intent-section {
  margin-top: 16px;
}

.intent-row {
  display: flex;
  align-items: center;
  margin-bottom: 10px;
  gap: 8px;
  flex-wrap: wrap;
}

.intent-label {
  font-weight: bold;
  color: #303133;
  min-width: 80px;
}

.intent-link {
  margin-top: 4px;
}
</style>
