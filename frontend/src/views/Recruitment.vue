<template>
  <div class="recruitment-page">
    <el-tabs v-model="activeTab">
      <!-- 人力编制规划 -->
      <el-tab-pane label="人力编制规划" name="manpower">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>人力编制规划</span>
              <div>
                <el-date-picker
                  v-model="manpowerYear"
                  type="year"
                  placeholder="选择年份"
                  style="width: 120px; margin-right: 10px"
                />
                <el-button type="primary" @click="showManpowerDialog = true; resetManpowerForm()">
                  新增规划
                </el-button>
              </div>
            </div>
          </template>

          <el-table :data="manpowerPlans" style="width: 100%">
            <el-table-column prop="department.deptName" label="部门" width="120" />
            <el-table-column prop="positionName" label="岗位" width="150" />
            <el-table-column prop="headcount" label="编制人数" width="100" />
            <el-table-column prop="currentCount" label="现有人数" width="100" />
            <el-table-column prop="gapCount" label="缺口人数" width="100">
              <template #default="{ row }">
                <span :style="{ color: row.gapCount > 0 ? '#f56c6c' : '#67c23a' }">
                  {{ row.gapCount }}
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="reason" label="需求原因" min-width="200" show-overflow-tooltip />
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'APPROVED' ? 'success' : 'info'">
                  {{ row.status === 'APPROVED' ? '已审批' : '草稿' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="150">
              <template #default="{ row }">
                <el-button size="small" @click="editManpower(row)">编辑</el-button>
                <el-button size="small" type="success" @click="approveManpower(row)" v-if="row.status === 'DRAFT'">
                  审批
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- 招聘计划 -->
      <el-tab-pane label="招聘计划" name="plans">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>招聘计划</span>
              <el-button type="primary" @click="showPlanDialog = true; resetPlanForm()">
                新增计划
              </el-button>
            </div>
          </template>

          <el-table :data="recruitmentPlans" style="width: 100%">
            <el-table-column prop="planNo" label="计划编号" width="150" />
            <el-table-column prop="title" label="计划标题" width="200" />
            <el-table-column prop="department.deptName" label="部门" width="100" />
            <el-table-column prop="positionName" label="岗位" width="120" />
            <el-table-column prop="headcount" label="招聘人数" width="100" />
            <el-table-column prop="urgency" label="紧急程度" width="100">
              <template #default="{ row }">
                <el-tag :type="getUrgencyType(row.urgency)">{{ row.urgency }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'APPROVED' ? 'success' : 'info'">
                  {{ row.status === 'APPROVED' ? '已审批' : '草稿' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="200">
              <template #default="{ row }">
                <el-button size="small" @click="viewPlan(row)">查看</el-button>
                <el-button size="small" @click="editPlan(row)">编辑</el-button>
                <el-button size="small" type="success" @click="approvePlan(row)" v-if="row.status === 'DRAFT'">
                  审批
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- 面试管理 -->
      <el-tab-pane label="面试管理" name="interviews">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>面试管理</span>
              <el-button type="primary" @click="showInterviewDialog = true; resetInterviewForm()">
                安排面试
              </el-button>
            </div>
          </template>

          <el-table :data="interviews" style="width: 100%">
            <el-table-column prop="candidateName" label="候选人" width="120" />
            <el-table-column prop="plan.positionName" label="应聘岗位" width="120" />
            <el-table-column prop="interviewRound" label="面试轮次" width="100" />
            <el-table-column prop="interviewerName" label="面试官" width="100" />
            <el-table-column prop="interviewTime" label="面试时间" width="180">
              <template #default="{ row }">
                {{ formatTime(row.interviewTime) }}
              </template>
            </el-table-column>
            <el-table-column prop="result" label="结果" width="100">
              <template #default="{ row }">
                <el-tag :type="getInterviewResultType(row.result)" v-if="row.result">
                  {{ row.result }}
                </el-tag>
                <span v-else>-</span>
              </template>
            </el-table-column>
            <el-table-column prop="status" label="状态" width="100">
              <template #default="{ row }">
                <el-tag :type="row.status === 'COMPLETED' ? 'success' : 'warning'">
                  {{ row.status === 'COMPLETED' ? '已完成' : '待进行' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="220">
              <template #default="{ row }">
                <el-button size="small" @click="editInterview(row)">编辑</el-button>
                <el-button size="small" type="primary" @click="recordResult(row)" v-if="row.status !== 'COMPLETED'">
                  录入结果
                </el-button>
                <el-button size="small" type="success" @click="openOfferFromInterview(row)" v-if="row.result === 'PASS' || row.result === '通过'">
                  发Offer
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- Offer管理 -->
      <el-tab-pane label="Offer管理" name="offers">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>Offer管理</span>
              <el-button type="primary" @click="showOfferDialog = true; resetOfferForm()">
                发起Offer
              </el-button>
            </div>
          </template>

          <el-table :data="offers" style="width: 100%">
            <el-table-column prop="candidateName" label="候选人" width="120" />
            <el-table-column prop="positionName" label="岗位" width="120" />
            <el-table-column prop="department.deptName" label="部门" width="100" />
            <el-table-column prop="salaryOffer" label="薪资" width="120">
              <template #default="{ row }">
                {{ row.salaryOffer }} 元/月
              </template>
            </el-table-column>
            <el-table-column prop="entryDate" label="入职日期" width="120" />
            <el-table-column prop="offerStatus" label="状态" width="120">
              <template #default="{ row }">
                <el-tag :type="getOfferStatusType(row.offerStatus)">
                  {{ getOfferStatusText(row.offerStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="200">
              <template #default="{ row }">
                <el-button size="small" type="primary" @click="sendOffer(row)" v-if="row.offerStatus === 'PENDING'">
                  发送
                </el-button>
                <el-button size="small" type="success" @click="confirmOffer(row)" v-if="row.offerStatus === 'SENT'">
                  确认接受
                </el-button>
                <el-button size="small" type="danger" @click="rejectOffer(row)" v-if="row.offerStatus === 'SENT'">
                  拒绝
                </el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- 招聘统计 -->
      <el-tab-pane label="招聘统计" name="stats">
        <el-row :gutter="20">
          <el-col :span="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ stats.totalPlans || 0 }}</div>
              <div class="stat-label">招聘计划</div>
            </el-card>
          </el-col>
          <el-col :span="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ stats.totalInterviews || 0 }}</div>
              <div class="stat-label">面试总数</div>
            </el-card>
          </el-col>
          <el-col :span="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ stats.totalOffers || 0 }}</div>
              <div class="stat-label">Offer总数</div>
            </el-card>
          </el-col>
          <el-col :span="6">
            <el-card shadow="hover" class="stat-card">
              <div class="stat-value">{{ stats.confirmedOffers || 0 }}</div>
              <div class="stat-label">已入职</div>
            </el-card>
          </el-col>
        </el-row>
      </el-tab-pane>
    </el-tabs>

    <!-- 人力编制对话框 -->
    <el-dialog v-model="showManpowerDialog" title="人力编制规划" width="500">
      <el-form :model="manpowerForm" label-width="100px">
        <el-form-item label="年份">
          <el-input-number v-model="manpowerForm.year" :min="2024" :max="2030" />
        </el-form-item>
        <el-form-item label="月份">
          <el-input-number v-model="manpowerForm.month" :min="1" :max="12" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="manpowerForm.departmentId" placeholder="选择部门">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.deptName" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位名称">
          <el-input v-model="manpowerForm.positionName" />
        </el-form-item>
        <el-form-item label="编制人数">
          <el-input-number v-model="manpowerForm.headcount" :min="0" />
        </el-form-item>
        <el-form-item label="现有人数">
          <el-input-number v-model="manpowerForm.currentCount" :min="0" />
        </el-form-item>
        <el-form-item label="需求原因">
          <el-input v-model="manpowerForm.reason" type="textarea" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showManpowerDialog = false">取消</el-button>
        <el-button type="primary" @click="saveManpowerPlan">保存</el-button>
      </template>
    </el-dialog>

    <!-- 招聘计划对话框 -->
    <el-dialog v-model="showPlanDialog" title="招聘计划" width="600">
      <el-form :model="planForm" label-width="100px">
        <el-form-item label="计划标题">
          <el-input v-model="planForm.title" />
        </el-form-item>
        <el-form-item label="年份">
          <el-input-number v-model="planForm.year" :min="2024" :max="2030" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="planForm.departmentId" placeholder="选择部门">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.deptName" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位名称">
          <el-input v-model="planForm.positionName" />
        </el-form-item>
        <el-form-item label="招聘人数">
          <el-input-number v-model="planForm.headcount" :min="1" />
        </el-form-item>
        <el-form-item label="紧急程度">
          <el-select v-model="planForm.urgency">
            <el-option label="紧急" value="URGENT" />
            <el-option label="正常" value="NORMAL" />
            <el-option label="不急" value="LOW" />
          </el-select>
        </el-form-item>
        <el-form-item label="岗位描述">
          <el-input v-model="planForm.jobDescription" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="任职要求">
          <el-input v-model="planForm.requirements" type="textarea" :rows="3" />
        </el-form-item>
        <el-form-item label="期望到岗">
          <el-date-picker v-model="planForm.expectedDate" type="date" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showPlanDialog = false">取消</el-button>
        <el-button type="primary" @click="saveRecruitmentPlan">保存</el-button>
      </template>
    </el-dialog>

    <!-- M12: 面试对话框 -->
    <el-dialog v-model="showInterviewDialog" title="安排面试" width="600">
      <el-form :model="interviewForm" label-width="100px">
        <el-form-item label="候选人姓名">
          <el-input v-model="interviewForm.candidateName" placeholder="候选人姓名" />
        </el-form-item>
        <el-form-item label="应聘岗位">
          <el-select v-model="interviewForm.planId" placeholder="选择招聘计划" clearable style="width: 100%">
            <el-option
              v-for="plan in recruitmentPlans"
              :key="plan.id"
              :label="`${plan.positionName} - ${plan.title}`"
              :value="plan.id"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="面试轮次">
          <el-select v-model="interviewForm.interviewRound" placeholder="选择面试轮次">
            <el-option label="一面" value="一面" />
            <el-option label="二面" value="二面" />
            <el-option label="三面" value="三面" />
            <el-option label="终面" value="终面" />
            <el-option label="HR面" value="HR面" />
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
        <el-button type="primary" @click="saveInterview">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="showResultDialog" title="录入面试结果" width="500">
      <el-form :model="resultForm" label-width="90px">
        <el-form-item label="面试结果">
          <el-radio-group v-model="resultForm.result">
            <el-radio value="PASS">通过</el-radio>
            <el-radio value="FAIL">不通过</el-radio>
            <el-radio value="PENDING">待定</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="评分">
          <el-input-number v-model="resultForm.score" :min="0" :max="100" />
        </el-form-item>
        <el-form-item label="评价">
          <el-input v-model="resultForm.comments" type="textarea" :rows="4" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showResultDialog = false">取消</el-button>
        <el-button type="primary" @click="submitInterviewResult">保存结果</el-button>
      </template>
    </el-dialog>

    <!-- M12: Offer对话框 -->
    <el-dialog v-model="showOfferDialog" title="发起Offer" width="600">
      <el-form :model="offerForm" label-width="100px">
        <el-form-item label="候选人姓名">
          <el-input v-model="offerForm.candidateName" placeholder="候选人姓名" />
        </el-form-item>
        <el-form-item label="岗位名称">
          <el-input v-model="offerForm.positionName" placeholder="岗位名称" />
        </el-form-item>
        <el-form-item label="部门">
          <el-select v-model="offerForm.departmentId" placeholder="选择部门">
            <el-option v-for="dept in departments" :key="dept.id" :label="dept.deptName" :value="dept.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="薪资（元/月）">
          <el-input-number v-model="offerForm.salaryOffer" :min="0" :step="1000" />
        </el-form-item>
        <el-form-item label="入职日期">
          <el-date-picker v-model="offerForm.entryDate" type="date" placeholder="选择入职日期" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="offerForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showOfferDialog = false">取消</el-button>
        <el-button type="primary" @click="saveOffer">保存</el-button>
      </template>
    </el-dialog>

    <!-- 从面试发Offer对话框 -->
    <el-dialog v-model="showOfferFromInterviewDialog" title="发Offer" width="600">
      <el-form :model="offerFromInterviewForm" label-width="100px" v-if="offerFromInterviewForm">
        <el-form-item label="候选人姓名">
          <el-input v-model="offerFromInterviewForm.candidateName" placeholder="候选人姓名" disabled />
        </el-form-item>
        <el-form-item label="岗位">
          <el-input v-model="offerFromInterviewForm.positionName" placeholder="岗位" disabled />
        </el-form-item>
        <el-form-item label="部门">
          <el-input v-model="offerFromInterviewForm.department" placeholder="部门" disabled />
        </el-form-item>
        <el-form-item label="薪资（元/月）">
          <el-input-number v-model="offerFromInterviewForm.salaryOffer" :min="0" :step="1000" />
        </el-form-item>
        <el-form-item label="入职日期">
          <el-date-picker v-model="offerFromInterviewForm.entryDate" type="date" placeholder="选择入职日期" style="width: 100%" />
        </el-form-item>
        <el-form-item label="福利">
          <el-input v-model="offerFromInterviewForm.benefits" type="textarea" :rows="2" placeholder="如：五险一金、年终奖、餐补等" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="offerFromInterviewForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showOfferFromInterviewDialog = false">取消</el-button>
        <el-button type="primary" :loading="submittingOfferFromInterview" @click="submitOfferFromInterview">确认发Offer</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import request from '../api/request'
import { recruitmentApi } from '../api'

const activeTab = ref('manpower')
const manpowerYear = ref(new Date().getFullYear())

const departments = ref<any[]>([])
const manpowerPlans = ref<any[]>([])
const recruitmentPlans = ref<any[]>([])
const interviews = ref<any[]>([])
const offers = ref<any[]>([])
const stats = ref<any>({})

const showManpowerDialog = ref(false)
const showPlanDialog = ref(false)
const showInterviewDialog = ref(false)
const showOfferDialog = ref(false)
const showOfferFromInterviewDialog = ref(false)
const showResultDialog = ref(false)

const manpowerForm = ref<any>({})
const planForm = ref<any>({})
const interviewForm = ref<any>({})
const offerForm = ref<any>({})
const offerFromInterviewForm = ref<any>(null)
const submittingOfferFromInterview = ref(false)
const currentInterviewId = ref<number | null>(null)
const resultForm = ref<any>({ result: 'PASS', score: 80, comments: '' })

async function loadDepartments() {
  try {
    departments.value = await request.get('/api/recruitment/departments')
  } catch (e) { /* ignore */ }
}

async function loadManpowerPlans() {
  try {
    manpowerPlans.value = await request.get('/api/recruitment/manpower-plans', {
      params: { year: manpowerYear.value }
    })
  } catch (e) { /* ignore */ }
}

async function loadRecruitmentPlans() {
  try {
    recruitmentPlans.value = await request.get('/api/recruitment/plans')
  } catch (e) { /* ignore */ }
}

async function loadInterviews() {
  try {
    interviews.value = await request.get('/api/recruitment/interviews')
  } catch (e) { /* ignore */ }
}

async function loadOffers() {
  try {
    offers.value = await request.get('/api/recruitment/offers')
  } catch (e) { /* ignore */ }
}

async function loadStats() {
  try {
    stats.value = await request.get('/api/recruitment/stats')
  } catch (e) { /* ignore */ }
}

function resetManpowerForm() {
  manpowerForm.value = {
    year: new Date().getFullYear(),
    month: new Date().getMonth() + 1,
    headcount: 0,
    currentCount: 0
  }
}

function resetPlanForm() {
  planForm.value = {
    year: new Date().getFullYear(),
    headcount: 1,
    urgency: 'NORMAL'
  }
}

function resetInterviewForm() {
  interviewForm.value = {}
}

function resetOfferForm() {
  offerForm.value = {}
}

function editManpower(row: any) {
  manpowerForm.value = { ...row, departmentId: row.department?.id }
  showManpowerDialog.value = true
}

function editPlan(row: any) {
  planForm.value = { ...row, departmentId: row.department?.id }
  showPlanDialog.value = true
}

function viewPlan(row: any) {
  ElMessageBox.alert(
    `岗位：${row.positionName || '-'}\n部门：${row.department?.deptName || '-'}\n招聘人数：${row.headcount || 0}\n岗位描述：${row.jobDescription || '-'}\n任职要求：${row.requirements || '-'}`,
    row.title || '招聘计划详情',
    { confirmButtonText: '关闭' }
  )
}

function editInterview(row: any) {
  interviewForm.value = { ...row, planId: row.plan?.id, resumeId: row.resume?.id }
  showInterviewDialog.value = true
}

function recordResult(row: any) {
  currentInterviewId.value = row.id
  resultForm.value = {
    result: row.result || 'PASS',
    score: row.score ?? 80,
    comments: row.comments || ''
  }
  showResultDialog.value = true
}

async function saveManpowerPlan() {
  try {
    if (manpowerForm.value.id) {
      await recruitmentApi.updateManpowerPlan(manpowerForm.value.id, manpowerForm.value)
    } else {
      await recruitmentApi.createManpowerPlan(manpowerForm.value)
    }
    ElMessage.success('保存成功')
    showManpowerDialog.value = false
    loadManpowerPlans()
    loadStats()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

async function saveRecruitmentPlan() {
  try {
    if (planForm.value.id) {
      await recruitmentApi.updatePlan(planForm.value.id, planForm.value)
    } else {
      await recruitmentApi.createPlan(planForm.value)
    }
    ElMessage.success('保存成功')
    showPlanDialog.value = false
    loadRecruitmentPlans()
    loadStats()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

// M12: 面试保存
async function saveInterview() {
  try {
    if (interviewForm.value.id) {
      await recruitmentApi.updateInterview(interviewForm.value.id, interviewForm.value)
    } else {
      await recruitmentApi.createInterview(interviewForm.value)
    }
    ElMessage.success('保存成功')
    showInterviewDialog.value = false
    loadInterviews()
    loadStats()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

// M12: Offer保存
async function saveOffer() {
  try {
    if (offerForm.value.id) {
      await request.put(`/api/recruitment/offers/${offerForm.value.id}`, offerForm.value)
    } else {
      await recruitmentApi.createOffer(offerForm.value)
    }
    ElMessage.success('保存成功')
    showOfferDialog.value = false
    loadOffers()
    loadStats()
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  }
}

async function submitInterviewResult() {
  if (!currentInterviewId.value) return
  try {
    await recruitmentApi.updateInterviewResult(currentInterviewId.value, resultForm.value)
    ElMessage.success('面试结果已保存')
    showResultDialog.value = false
    await Promise.all([loadInterviews(), loadStats()])
  } catch (e: any) {
    ElMessage.error(e.message || '保存结果失败')
  }
}

async function approveManpower(row: any) {
  try {
    await request.put(`/api/recruitment/manpower-plans/${row.id}/approve`)
    ElMessage.success('审批成功')
    loadManpowerPlans()
    loadStats()
  } catch (e) {
    ElMessage.error('审批失败')
  }
}

async function approvePlan(row: any) {
  try {
    await request.put(`/api/recruitment/plans/${row.id}/approve`)
    ElMessage.success('审批成功')
    loadRecruitmentPlans()
    loadStats()
  } catch (e) {
    ElMessage.error('审批失败')
  }
}

async function sendOffer(row: any) {
  try {
    await request.put(`/api/recruitment/offers/${row.id}/send`)
    ElMessage.success('Offer已发送')
    loadOffers()
    loadStats()
  } catch (e) {
    ElMessage.error('发送失败')
  }
}

async function confirmOffer(row: any) {
  try {
    await request.put(`/api/recruitment/offers/${row.id}/confirm`)
    ElMessage.success('已确认接受')
    loadOffers()
    loadStats()
  } catch (e) {
    ElMessage.error('确认失败')
  }
}

async function rejectOffer(row: any) {
  try {
    await request.put(`/api/recruitment/offers/${row.id}/reject`, { reason: '候选人拒绝' })
    ElMessage.success('已标记拒绝')
    loadOffers()
    loadStats()
  } catch (e) {
    ElMessage.error('操作失败')
  }
}

// 从面试发Offer
function openOfferFromInterview(row: any) {
  currentInterviewId.value = row.id
  offerFromInterviewForm.value = {
    candidateName: row.candidateName || '',
    positionName: row.plan?.positionName || row.positionName || '',
    department: row.plan?.department?.deptName || row.department || '',
    salaryOffer: 0,
    entryDate: null,
    benefits: '',
    remark: ''
  }
  showOfferFromInterviewDialog.value = true
}

async function submitOfferFromInterview() {
  if (!currentInterviewId.value) {
    ElMessage.error('无法确定面试ID')
    return
  }
  if (!offerFromInterviewForm.value.salaryOffer || offerFromInterviewForm.value.salaryOffer <= 0) {
    ElMessage.warning('请填写薪资')
    return
  }
  if (!offerFromInterviewForm.value.entryDate) {
    ElMessage.warning('请选择入职日期')
    return
  }
  submittingOfferFromInterview.value = true
  try {
    const payload = {
      candidateName: offerFromInterviewForm.value.candidateName,
      positionName: offerFromInterviewForm.value.positionName,
      department: offerFromInterviewForm.value.department,
      salaryOffer: offerFromInterviewForm.value.salaryOffer,
      entryDate: offerFromInterviewForm.value.entryDate,
      benefits: offerFromInterviewForm.value.benefits,
      remark: offerFromInterviewForm.value.remark
    }
    await recruitmentApi.createOfferFromInterview(currentInterviewId.value, payload)
    ElMessage.success('Offer已创建')
    showOfferFromInterviewDialog.value = false
    loadOffers()
    loadStats()
  } catch (e: any) {
    ElMessage.error(e.message || '发Offer失败')
  } finally {
    submittingOfferFromInterview.value = false
  }
}

function formatTime(time: string) {
  if (!time) return '-'
  return new Date(time).toLocaleString('zh-CN')
}

function getUrgencyType(urgency: string) {
  switch (urgency) {
    case 'URGENT': return 'danger'
    case 'NORMAL': return 'info'
    case 'LOW': return 'success'
    default: return 'info'
  }
}

function getInterviewResultType(result: string) {
  switch (result) {
    case 'PASS': return 'success'
    case 'FAIL': return 'danger'
    default: return 'info'
  }
}

function getOfferStatusType(status: string) {
  switch (status) {
    case 'PENDING': return 'info'
    case 'SENT': return 'warning'
    case 'CONFIRMED': return 'success'
    case 'REJECTED': return 'danger'
    default: return 'info'
  }
}

function getOfferStatusText(status: string) {
  switch (status) {
    case 'PENDING': return '待发送'
    case 'SENT': return '已发送'
    case 'CONFIRMED': return '已接受'
    case 'REJECTED': return '已拒绝'
    default: return status
  }
}

watch(manpowerYear, () => {
  loadManpowerPlans()
})

onMounted(() => {
  loadDepartments()
  loadManpowerPlans()
  loadRecruitmentPlans()
  loadInterviews()
  loadOffers()
  loadStats()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}

.stat-card {
  text-align: center;
  padding: 20px;
}

.stat-value {
  font-size: 32px;
  font-weight: bold;
  color: #409eff;
}

.stat-label {
  font-size: 14px;
  color: #909399;
  margin-top: 8px;
}
</style>
