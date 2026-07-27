<template>
  <div class="offers-page">
    <el-tabs v-model="activeTab">
      <!-- Offer 列表 -->
      <el-tab-pane label="Offer管理" name="offers">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>Offer列表</span>
              <div>
                <el-select
                  v-model="offerStatusFilter"
                  placeholder="状态过滤"
                  clearable
                  style="width: 160px; margin-right: 10px"
                  @change="loadOffers"
                >
                  <el-option
                    v-for="opt in offerStatusOptions"
                    :key="opt.value"
                    :label="opt.label"
                    :value="opt.value"
                  />
                </el-select>
                <el-button type="primary" @click="openCreateDialog">新建Offer</el-button>
              </div>
            </div>
          </template>

          <el-table :data="offers" v-loading="loadingOffers" style="width: 100%">
            <el-table-column prop="candidatePositionId" label="候选人岗位ID" width="130" />
            <el-table-column prop="positionName" label="岗位名称" min-width="140" show-overflow-tooltip />
            <el-table-column prop="salaryBase" label="薪资基数" width="110" />
            <el-table-column prop="offerStatus" label="状态" width="110">
              <template #default="{ row }">
                <el-tag :type="offerStatusTag(row.offerStatus)">
                  {{ offerStatusText(row.offerStatus) }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="expectedEntryDate" label="期望入职日期" width="130">
              <template #default="{ row }">{{ formatDate(row.expectedEntryDate) }}</template>
            </el-table-column>
            <el-table-column prop="createdAt" label="创建时间" width="170">
              <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
            </el-table-column>
            <el-table-column label="操作" width="340" fixed="right">
              <template #default="{ row }">
                <el-button v-if="row.offerStatus === 'DRAFT'" size="small" type="primary" @click="openSubmitApproval(row)">提交审批</el-button>
                <el-button v-if="row.offerStatus === 'DRAFT'" size="small" type="danger" @click="deleteOffer(row)">删除</el-button>
                <el-button v-if="row.offerStatus === 'APPROVING'" size="small" type="success" @click="openApprove(row)">审批通过</el-button>
                <el-button v-if="row.offerStatus === 'APPROVING'" size="small" type="danger" @click="openReject(row)">审批拒绝</el-button>
                <el-button v-if="row.offerStatus === 'APPROVED'" size="small" type="primary" @click="openGenerateDoc(row)">生成文档</el-button>
                <el-button v-if="row.offerStatus === 'APPROVED'" size="small" type="success" @click="openSend(row)">发送Offer</el-button>
                <el-button v-if="row.offerStatus === 'SENT'" size="small" type="success" @click="acceptOffer(row)">接受</el-button>
                <el-button v-if="row.offerStatus === 'SENT'" size="small" type="danger" @click="openDecline(row)">拒绝</el-button>
                <el-button v-if="row.offerStatus === 'SENT'" size="small" type="warning" @click="openExpire(row)">过期</el-button>
                <el-button v-if="row.offerStatus === 'ACCEPTED'" size="small" type="success" @click="startOnboarding(row)">启动入职</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>

      <!-- 入职管理 -->
      <el-tab-pane label="入职管理" name="onboarding">
        <el-card>
          <template #header>
            <div class="card-header">
              <span>入职列表</span>
              <el-select
                v-model="onboardingStatusFilter"
                placeholder="状态过滤"
                clearable
                style="width: 160px"
                @change="loadOnboarding"
              >
                <el-option
                  v-for="opt in onboardingStatusOptions"
                  :key="opt.value"
                  :label="opt.label"
                  :value="opt.value"
                />
              </el-select>
            </div>
          </template>

          <el-table :data="onboardingList" v-loading="loadingOnboarding" style="width: 100%">
            <el-table-column prop="offerId" label="Offer ID" width="100" />
            <el-table-column prop="employeeName" label="员工姓名" width="120" />
            <el-table-column prop="status" label="状态" width="120">
              <template #default="{ row }">
                <el-tag :type="onboardingStatusTag(row.status)">{{ onboardingStatusText(row.status) }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="actualEntryDate" label="实际入职日期" width="140">
              <template #default="{ row }">{{ formatDate(row.actualEntryDate) }}</template>
            </el-table-column>
            <el-table-column prop="employeeCode" label="员工编号" width="140" />
            <el-table-column label="操作" width="380" fixed="right">
              <template #default="{ row }">
                <el-button size="small" @click="openMaterials(row)">查看材料</el-button>
                <el-button v-if="row.status === 'PENDING' || row.status === 'IN_PROGRESS'" size="small" type="primary" @click="openSubmitMaterial(row)">提交材料</el-button>
                <el-button v-if="row.status === 'IN_PROGRESS'" size="small" type="warning" @click="openVerifyMaterial(row)">验证材料</el-button>
                <el-button v-if="row.status === 'IN_PROGRESS'" size="small" type="success" @click="openComplete(row)">完成入职</el-button>
                <el-button v-if="row.status === 'PENDING' || row.status === 'IN_PROGRESS'" size="small" type="danger" @click="openMarkNoShow(row)">未到岗</el-button>
                <el-button v-if="row.status === 'PENDING' || row.status === 'IN_PROGRESS'" size="small" @click="openCancelOnboarding(row)">取消</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-card>
      </el-tab-pane>
    </el-tabs>

    <!-- 新建 Offer 对话框 -->
    <el-dialog v-model="showCreateDialog" title="新建Offer" width="640">
      <el-form :model="createForm" label-width="120px">
        <el-form-item label="候选人岗位ID" required>
          <el-input-number v-model="createForm.candidatePositionId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="岗位名称" required>
          <el-input v-model="createForm.positionName" />
        </el-form-item>
        <el-form-item label="薪资基数" required>
          <el-input-number v-model="createForm.salaryBase" :min="0" :step="1000" style="width: 100%" />
        </el-form-item>
        <el-form-item label="薪资月数">
          <el-input-number v-model="createForm.salaryMonthCount" :min="12" :max="15" />
        </el-form-item>
        <el-form-item label="福利">
          <el-input v-model="createForm.benefits" type="textarea" :rows="2" />
        </el-form-item>
        <el-form-item label="期望入职日期">
          <el-date-picker v-model="createForm.expectedEntryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="试用期月数">
          <el-input-number v-model="createForm.probationMonths" :min="0" :max="6" />
        </el-form-item>
        <el-form-item label="工作地点">
          <el-input v-model="createForm.workLocation" />
        </el-form-item>
        <el-form-item label="用工类型">
          <el-select v-model="createForm.employmentType" style="width: 100%">
            <el-option label="全职" value="FULL_TIME" />
            <el-option label="兼职" value="PART_TIME" />
            <el-option label="实习" value="INTERN" />
            <el-option label="外包" value="OUTSOURCE" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCreateDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitCreate">创建</el-button>
      </template>
    </el-dialog>

    <!-- 提交审批对话框 -->
    <el-dialog v-model="showSubmitApprovalDialog" title="提交审批" width="500">
      <el-form :model="submitApprovalForm" label-width="100px">
        <el-form-item label="审批载荷" required>
          <el-input v-model="submitApprovalForm.payload" type="textarea" :rows="3" placeholder="审批流程标识/JSON" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showSubmitApprovalDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitSubmitApproval">提交</el-button>
      </template>
    </el-dialog>

    <!-- 审批通过对话框 -->
    <el-dialog v-model="showApproveDialog" title="审批通过" width="500">
      <el-form :model="approveForm" label-width="100px">
        <el-form-item label="审批意见">
          <el-input v-model="approveForm.comment" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showApproveDialog = false">取消</el-button>
        <el-button type="success" :loading="submitting" @click="submitApprove">通过</el-button>
      </template>
    </el-dialog>

    <!-- 审批拒绝对话框 -->
    <el-dialog v-model="showRejectDialog" title="审批拒绝" width="500">
      <el-form :model="rejectForm" label-width="100px">
        <el-form-item label="拒绝原因" required>
          <el-input v-model="rejectForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showRejectDialog = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitReject">拒绝</el-button>
      </template>
    </el-dialog>

    <!-- 生成文档对话框 -->
    <el-dialog v-model="showGenerateDocDialog" title="生成Offer文档" width="500">
      <el-form :model="generateDocForm" label-width="100px">
        <el-form-item label="文档类型" required>
          <el-select v-model="generateDocForm.documentType" style="width: 100%">
            <el-option label="Offer Letter" value="OFFER_LETTER" />
            <el-option label="雇佣合同" value="CONTRACT" />
            <el-option label="保密协议" value="NDA" />
          </el-select>
        </el-form-item>
        <el-form-item label="模板版本">
          <el-input v-model="generateDocForm.templateVersion" placeholder="如 v1.0" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showGenerateDocDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitGenerateDoc">生成</el-button>
      </template>
    </el-dialog>

    <!-- 发送Offer对话框 -->
    <el-dialog v-model="showSendDialog" title="发送Offer" width="500">
      <el-form :model="sendForm" label-width="100px">
        <el-form-item label="发送渠道" required>
          <el-select v-model="sendForm.channel" style="width: 100%">
            <el-option label="邮件" value="EMAIL" />
            <el-option label="短信" value="SMS" />
            <el-option label="系统站内信" value="SYSTEM" />
          </el-select>
        </el-form-item>
        <el-form-item label="接收人" required>
          <el-input v-model="sendForm.recipient" placeholder="邮箱/手机号" />
        </el-form-item>
        <el-form-item label="文档ID">
          <el-input-number v-model="sendForm.documentId" :min="1" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showSendDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitSend">发送</el-button>
      </template>
    </el-dialog>

    <!-- 拒绝Offer对话框 -->
    <el-dialog v-model="showDeclineDialog" title="拒绝Offer" width="500">
      <el-form :model="declineForm" label-width="100px">
        <el-form-item label="拒绝原因" required>
          <el-input v-model="declineForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showDeclineDialog = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitDecline">确认</el-button>
      </template>
    </el-dialog>

    <!-- 过期Offer对话框 -->
    <el-dialog v-model="showExpireDialog" title="标记过期" width="500">
      <el-form :model="expireForm" label-width="100px">
        <el-form-item label="过期原因" required>
          <el-input v-model="expireForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showExpireDialog = false">取消</el-button>
        <el-button type="warning" :loading="submitting" @click="submitExpire">确认</el-button>
      </template>
    </el-dialog>

    <!-- 完成入职对话框 -->
    <el-dialog v-model="showCompleteDialog" title="完成入职" width="500">
      <el-form :model="completeForm" label-width="110px">
        <el-form-item label="员工ID" required>
          <el-input-number v-model="completeForm.employeeId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="员工编号" required>
          <el-input v-model="completeForm.employeeCode" />
        </el-form-item>
        <el-form-item label="实际入职日期" required>
          <el-date-picker v-model="completeForm.actualEntryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCompleteDialog = false">取消</el-button>
        <el-button type="success" :loading="submitting" @click="submitComplete">完成</el-button>
      </template>
    </el-dialog>

    <!-- 提交材料对话框 -->
    <el-dialog v-model="showSubmitMaterialDialog" title="提交入职材料" width="500">
      <el-form :model="submitMaterialForm" label-width="100px">
        <el-form-item label="材料类型" required>
          <el-select v-model="submitMaterialForm.materialType" style="width: 100%">
            <el-option label="身份证" value="ID_CARD" />
            <el-option label="学历证书" value="DIPLOMA" />
            <el-option label="离职证明" value="RESIGNATION_CERT" />
            <el-option label="体检报告" value="MEDICAL_REPORT" />
            <el-option label="银行卡" value="BANK_CARD" />
          </el-select>
        </el-form-item>
        <el-form-item label="文件URL">
          <el-input v-model="submitMaterialForm.fileUrl" placeholder="文件URL或附件ID" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="submitMaterialForm.remark" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showSubmitMaterialDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitMaterial">提交</el-button>
      </template>
    </el-dialog>

    <!-- 验证材料对话框 -->
    <el-dialog v-model="showVerifyMaterialDialog" title="验证入职材料" width="500">
      <el-form :model="verifyMaterialForm" label-width="100px">
        <el-form-item label="材料ID" required>
          <el-input-number v-model="verifyMaterialForm.materialId" :min="1" style="width: 100%" />
        </el-form-item>
        <el-form-item label="验证结果" required>
          <el-radio-group v-model="verifyMaterialForm.verifyStatus">
            <el-radio value="VERIFIED">通过</el-radio>
            <el-radio value="REJECTED">不通过</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item v-if="verifyMaterialForm.verifyStatus === 'REJECTED'" label="拒绝原因">
          <el-input v-model="verifyMaterialForm.rejectReason" type="textarea" :rows="2" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showVerifyMaterialDialog = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="submitVerifyMaterial">验证</el-button>
      </template>
    </el-dialog>

    <!-- 标记未到岗对话框 -->
    <el-dialog v-model="showMarkNoShowDialog" title="标记未到岗" width="500">
      <el-form :model="markNoShowForm" label-width="100px">
        <el-form-item label="原因" required>
          <el-input v-model="markNoShowForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showMarkNoShowDialog = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitMarkNoShow">确认</el-button>
      </template>
    </el-dialog>

    <!-- 取消入职对话框 -->
    <el-dialog v-model="showCancelOnboardingDialog" title="取消入职" width="500">
      <el-form :model="cancelOnboardingForm" label-width="100px">
        <el-form-item label="原因" required>
          <el-input v-model="cancelOnboardingForm.reason" type="textarea" :rows="3" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="showCancelOnboardingDialog = false">取消</el-button>
        <el-button type="danger" :loading="submitting" @click="submitCancelOnboarding">确认</el-button>
      </template>
    </el-dialog>

    <!-- 材料列表抽屉 -->
    <el-drawer v-model="showMaterialsDrawer" title="入职材料" size="50%">
      <el-table :data="materials" v-loading="loadingMaterials" style="width: 100%">
        <el-table-column prop="id" label="ID" width="60" />
        <el-table-column prop="materialType" label="材料类型" width="140" />
        <el-table-column prop="verifyStatus" label="验证状态" width="120">
          <template #default="{ row }">
            <el-tag :type="row.verifyStatus === 'VERIFIED' ? 'success' : (row.verifyStatus === 'REJECTED' ? 'danger' : 'info')">
              {{ row.verifyStatus === 'VERIFIED' ? '已通过' : (row.verifyStatus === 'REJECTED' ? '未通过' : '待验证') }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="filePath" label="文件路径" show-overflow-tooltip />
        <el-table-column prop="rejectReason" label="拒绝原因" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="提交时间" width="160">
          <template #default="{ row }">{{ formatTime(row.createdAt) }}</template>
        </el-table-column>
      </el-table>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { offerV2Api } from '../api'

const activeTab = ref('offers')

const loadingOffers = ref(false)
const loadingOnboarding = ref(false)
const loadingMaterials = ref(false)
const submitting = ref(false)

const offers = ref<any[]>([])
const onboardingList = ref<any[]>([])
const materials = ref<any[]>([])

const offerStatusFilter = ref('')
const onboardingStatusFilter = ref('')

const offerStatusOptions = [
  { label: '草稿', value: 'DRAFT' },
  { label: '审批中', value: 'APPROVING' },
  { label: '已审批', value: 'APPROVED' },
  { label: '已发送', value: 'SENT' },
  { label: '已接受', value: 'ACCEPTED' },
  { label: '已拒绝', value: 'DECLINED' },
  { label: '已驳回', value: 'REJECTED' },
  { label: '已过期', value: 'EXPIRED' }
]

const onboardingStatusOptions = [
  { label: '待开始', value: 'PENDING' },
  { label: '进行中', value: 'IN_PROGRESS' },
  { label: '已完成', value: 'COMPLETED' },
  { label: '未到岗', value: 'NO_SHOW' },
  { label: '已取消', value: 'CANCELLED' }
]

async function loadOffers() {
  loadingOffers.value = true
  try {
    const res = await offerV2Api.list({ status: offerStatusFilter.value || undefined })
    offers.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载Offer失败')
  } finally {
    loadingOffers.value = false
  }
}

async function loadOnboarding() {
  loadingOnboarding.value = true
  try {
    const res = await offerV2Api.listOnboarding(onboardingStatusFilter.value || undefined)
    onboardingList.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载入职列表失败')
  } finally {
    loadingOnboarding.value = false
  }
}

// 新建 Offer
const showCreateDialog = ref(false)
const createForm = reactive({
  candidatePositionId: undefined as number | undefined,
  positionName: '',
  salaryBase: 0,
  salaryMonthCount: 13,
  benefits: '',
  expectedEntryDate: '',
  probationMonths: 3,
  workLocation: '',
  employmentType: 'FULL_TIME'
})

function openCreateDialog() {
  Object.assign(createForm, {
    candidatePositionId: undefined,
    positionName: '',
    salaryBase: 0,
    salaryMonthCount: 13,
    benefits: '',
    expectedEntryDate: '',
    probationMonths: 3,
    workLocation: '',
    employmentType: 'FULL_TIME'
  })
  showCreateDialog.value = true
}

async function submitCreate() {
  const candidatePositionId = createForm.candidatePositionId
  if (!candidatePositionId || !createForm.positionName) {
    ElMessage.warning('请填写完整必填项')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.create({ ...createForm, candidatePositionId })
    ElMessage.success('Offer 已创建')
    showCreateDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '创建失败')
  } finally {
    submitting.value = false
  }
}

// 提交审批
const showSubmitApprovalDialog = ref(false)
const submitApprovalForm = reactive({ id: 0, payload: '' })

function openSubmitApproval(row: any) {
  submitApprovalForm.id = row.id
  submitApprovalForm.payload = ''
  showSubmitApprovalDialog.value = true
}

async function submitSubmitApproval() {
  if (!submitApprovalForm.payload) {
    ElMessage.warning('请填写审批载荷')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.submitApproval(submitApprovalForm.id, submitApprovalForm.payload)
    ElMessage.success('已提交审批')
    showSubmitApprovalDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

// 审批通过
const showApproveDialog = ref(false)
const approveForm = reactive({ id: 0, comment: '' })

function openApprove(row: any) {
  approveForm.id = row.id
  approveForm.comment = ''
  showApproveDialog.value = true
}

async function submitApprove() {
  submitting.value = true
  try {
    await offerV2Api.approve(approveForm.id, approveForm.comment)
    ElMessage.success('审批通过')
    showApproveDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 审批拒绝
const showRejectDialog = ref(false)
const rejectForm = reactive({ id: 0, reason: '' })

function openReject(row: any) {
  rejectForm.id = row.id
  rejectForm.reason = ''
  showRejectDialog.value = true
}

async function submitReject() {
  if (!rejectForm.reason) {
    ElMessage.warning('请填写拒绝原因')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.reject(rejectForm.id, rejectForm.reason)
    ElMessage.success('已拒绝')
    showRejectDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 生成文档
const showGenerateDocDialog = ref(false)
const generateDocForm = reactive({ id: 0, documentType: 'OFFER_LETTER', templateVersion: 'v1.0' })

function openGenerateDoc(row: any) {
  generateDocForm.id = row.id
  generateDocForm.documentType = 'OFFER_LETTER'
  generateDocForm.templateVersion = 'v1.0'
  showGenerateDocDialog.value = true
}

async function submitGenerateDoc() {
  submitting.value = true
  try {
    await offerV2Api.generateDocument(generateDocForm.id, {
      documentType: generateDocForm.documentType,
      templateVersion: generateDocForm.templateVersion
    })
    ElMessage.success('文档已生成')
    showGenerateDocDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '生成失败')
  } finally {
    submitting.value = false
  }
}

// 发送 Offer
const showSendDialog = ref(false)
const sendForm = reactive({ id: 0, channel: 'EMAIL', recipient: '', documentId: undefined as number | undefined })

function openSend(row: any) {
  sendForm.id = row.id
  sendForm.channel = 'EMAIL'
  sendForm.recipient = ''
  sendForm.documentId = undefined
  showSendDialog.value = true
}

async function submitSend() {
  const documentId = sendForm.documentId
  if (!sendForm.recipient || !documentId) {
    ElMessage.warning('请填写接收人并选择文档')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.send(sendForm.id, {
      channel: sendForm.channel,
      recipient: sendForm.recipient,
      documentId
    })
    ElMessage.success('Offer 已发送')
    showSendDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '发送失败')
  } finally {
    submitting.value = false
  }
}

// 接受
async function acceptOffer(row: any) {
  try {
    await ElMessageBox.confirm('确认接受此 Offer？', '提示', { type: 'success' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await offerV2Api.accept(row.id)
    ElMessage.success('已接受')
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 拒绝
const showDeclineDialog = ref(false)
const declineForm = reactive({ id: 0, reason: '' })

function openDecline(row: any) {
  declineForm.id = row.id
  declineForm.reason = ''
  showDeclineDialog.value = true
}

async function submitDecline() {
  if (!declineForm.reason) {
    ElMessage.warning('请填写拒绝原因')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.decline(declineForm.id, declineForm.reason)
    ElMessage.success('已拒绝')
    showDeclineDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 过期
const showExpireDialog = ref(false)
const expireForm = reactive({ id: 0, reason: '' })

function openExpire(row: any) {
  expireForm.id = row.id
  expireForm.reason = ''
  showExpireDialog.value = true
}

async function submitExpire() {
  if (!expireForm.reason) {
    ElMessage.warning('请填写过期原因')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.expire(expireForm.id, expireForm.reason)
    ElMessage.success('已标记过期')
    showExpireDialog.value = false
    await loadOffers()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 启动入职
async function startOnboarding(row: any) {
  try {
    await ElMessageBox.confirm('确认启动入职流程？', '提示', { type: 'info' })
  } catch {
    return
  }
  submitting.value = true
  try {
    await offerV2Api.startOnboarding(row.id)
    ElMessage.success('入职流程已启动')
    await loadOffers()
    activeTab.value = 'onboarding'
    await loadOnboarding()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '启动失败')
  } finally {
    submitting.value = false
  }
}

// 删除
async function deleteOffer(row: any) {
  try {
    await ElMessageBox.confirm('确认删除此 Offer？此操作不可恢复', '警告', { type: 'warning' })
  } catch {
    return
  }
  try {
    // 没有专门删除接口，调用更新将状态置为已驳回作为软删除
    ElMessage.info('暂无直接删除接口，请联系管理员或修改状态')
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '删除失败')
  }
}

// 入职管理操作
// 查看材料
const showMaterialsDrawer = ref(false)
let currentOnboardingId = 0

async function openMaterials(row: any) {
  currentOnboardingId = row.id
  showMaterialsDrawer.value = true
  loadingMaterials.value = true
  try {
    const res = await offerV2Api.listMaterials(row.id)
    materials.value = Array.isArray(res) ? res : (res?.data || [])
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '加载材料失败')
  } finally {
    loadingMaterials.value = false
  }
}

// 提交材料
const showSubmitMaterialDialog = ref(false)
const submitMaterialForm = reactive({
  materialType: 'ID_CARD',
  fileUrl: '',
  remark: ''
})

function openSubmitMaterial(row: any) {
  currentOnboardingId = row.id
  submitMaterialForm.materialType = 'ID_CARD'
  submitMaterialForm.fileUrl = ''
  submitMaterialForm.remark = ''
  showSubmitMaterialDialog.value = true
}

async function submitMaterial() {
  submitting.value = true
  try {
    await offerV2Api.submitMaterial(currentOnboardingId, {
      materialType: submitMaterialForm.materialType,
      fileName: submitMaterialForm.fileUrl.split('/').pop() || 'material',
      filePath: submitMaterialForm.fileUrl
    })
    ElMessage.success('材料已提交')
    showSubmitMaterialDialog.value = false
    if (showMaterialsDrawer.value) {
      const res = await offerV2Api.listMaterials(currentOnboardingId)
      materials.value = Array.isArray(res) ? res : (res?.data || [])
    }
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

// 验证材料
const showVerifyMaterialDialog = ref(false)
const verifyMaterialForm = reactive({
  materialId: undefined as number | undefined,
  verifyStatus: 'VERIFIED' as 'VERIFIED' | 'REJECTED',
  rejectReason: ''
})

function openVerifyMaterial(row: any) {
  currentOnboardingId = row.id
  verifyMaterialForm.materialId = undefined
  verifyMaterialForm.verifyStatus = 'VERIFIED'
  verifyMaterialForm.rejectReason = ''
  showVerifyMaterialDialog.value = true
}

async function submitVerifyMaterial() {
  if (!verifyMaterialForm.materialId) {
    ElMessage.warning('请填写材料ID')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.verifyMaterial(verifyMaterialForm.materialId, {
      verifyStatus: verifyMaterialForm.verifyStatus,
      rejectReason: verifyMaterialForm.verifyStatus === 'REJECTED'
        ? verifyMaterialForm.rejectReason
        : null
    })
    ElMessage.success('已验证')
    showVerifyMaterialDialog.value = false
    if (showMaterialsDrawer.value) {
      const res = await offerV2Api.listMaterials(currentOnboardingId)
      materials.value = Array.isArray(res) ? res : (res?.data || [])
    }
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '验证失败')
  } finally {
    submitting.value = false
  }
}

// 完成入职
const showCompleteDialog = ref(false)
const completeForm = reactive({
  onboardingId: 0,
  employeeId: undefined as number | undefined,
  employeeCode: '',
  actualEntryDate: ''
})

function openComplete(row: any) {
  completeForm.onboardingId = row.id
  completeForm.employeeId = undefined
  completeForm.employeeCode = ''
  completeForm.actualEntryDate = new Date().toISOString().slice(0, 10)
  showCompleteDialog.value = true
}

async function submitComplete() {
  if (!completeForm.employeeId || !completeForm.employeeCode || !completeForm.actualEntryDate) {
    ElMessage.warning('请填写完整')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.completeOnboarding(completeForm.onboardingId, {
      employeeId: completeForm.employeeId,
      employeeCode: completeForm.employeeCode,
      actualEntryDate: completeForm.actualEntryDate
    })
    ElMessage.success('入职已完成')
    showCompleteDialog.value = false
    await loadOnboarding()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 标记未到岗
const showMarkNoShowDialog = ref(false)
const markNoShowForm = reactive({
  onboardingId: 0,
  reason: ''
})

function openMarkNoShow(row: any) {
  markNoShowForm.onboardingId = row.id
  markNoShowForm.reason = ''
  showMarkNoShowDialog.value = true
}

async function submitMarkNoShow() {
  if (!markNoShowForm.reason) {
    ElMessage.warning('请填写原因')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.markNoShow(markNoShowForm.onboardingId, markNoShowForm.reason)
    ElMessage.success('已标记未到岗')
    showMarkNoShowDialog.value = false
    await loadOnboarding()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 取消入职
const showCancelOnboardingDialog = ref(false)
const cancelOnboardingForm = reactive({
  onboardingId: 0,
  reason: ''
})

function openCancelOnboarding(row: any) {
  cancelOnboardingForm.onboardingId = row.id
  cancelOnboardingForm.reason = ''
  showCancelOnboardingDialog.value = true
}

async function submitCancelOnboarding() {
  if (!cancelOnboardingForm.reason) {
    ElMessage.warning('请填写原因')
    return
  }
  submitting.value = true
  try {
    await offerV2Api.cancelOnboarding(cancelOnboardingForm.onboardingId, cancelOnboardingForm.reason)
    ElMessage.success('已取消入职')
    showCancelOnboardingDialog.value = false
    await loadOnboarding()
  } catch (err: any) {
    ElMessage.error(err.response?.data?.message || err.message || '操作失败')
  } finally {
    submitting.value = false
  }
}

// 工具
function formatTime(t: string) {
  if (!t) return '-'
  return new Date(t).toLocaleString('zh-CN')
}
function formatDate(t: string) {
  if (!t) return '-'
  return new Date(t).toLocaleDateString('zh-CN')
}
function offerStatusText(s: string) {
  const map: Record<string, string> = {
    DRAFT: '草稿',
    APPROVING: '审批中',
    APPROVED: '已审批',
    SENT: '已发送',
    ACCEPTED: '已接受',
    DECLINED: '已拒绝',
    REJECTED: '已驳回',
    EXPIRED: '已过期'
  }
  return map[s] || s
}
function offerStatusTag(s: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    DRAFT: 'info',
    APPROVING: 'warning',
    APPROVED: 'success',
    SENT: '',
    ACCEPTED: 'success',
    DECLINED: 'danger',
    REJECTED: 'danger',
    EXPIRED: 'info'
  }
  return map[s] || ''
}
function onboardingStatusText(s: string) {
  const map: Record<string, string> = {
    PENDING: '待开始',
    IN_PROGRESS: '进行中',
    COMPLETED: '已完成',
    NO_SHOW: '未到岗',
    CANCELLED: '已取消'
  }
  return map[s] || s
}
function onboardingStatusTag(s: string): '' | 'success' | 'info' | 'warning' | 'danger' {
  const map: Record<string, '' | 'success' | 'info' | 'warning' | 'danger'> = {
    PENDING: 'info',
    IN_PROGRESS: 'warning',
    COMPLETED: 'success',
    NO_SHOW: 'danger',
    CANCELLED: 'danger'
  }
  return map[s] || ''
}

onMounted(() => {
  loadOffers()
  loadOnboarding()
})
</script>

<style scoped>
.offers-page {
  padding: 0;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
