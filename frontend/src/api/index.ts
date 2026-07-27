import request from './request'

// TODO: L1 - 为所有 API 请求/响应补充 TypeScript 类型定义，
// 替换当前的 any 类型，提升类型安全与可维护性。

// ==================== 认证接口 ====================

export const authApi = {
  login: (data: { username: string; password: string }) =>
    request.post('/api/auth/login', data),
  
  register: (data: { username: string; password: string; realName?: string }) =>
    request.post('/api/auth/register', data),
  
  check: () => request.get('/api/auth/check'),
  
  logout: () => request.post('/api/auth/logout'),
  
  me: () => request.get('/api/auth/me')
}

// ==================== 简历接口 ====================

export const resumeApi = {
  upload: (files: File[], provider?: string) => {
    const formData = new FormData()
    files.forEach(file => formData.append('files', file))
    if (provider) formData.append('provider', provider)
    return request.post('/api/resumes/upload', formData, {
      headers: { 'Content-Type': 'multipart/form-data' }
    })
  },
  
  list: (params?: { education?: string; major?: string; status?: string; dedupStatus?: string; candidateName?: string; minWorkYears?: number }) =>
    request.get('/api/resumes', { params }),
  
  get: (id: number) => request.get(`/api/resumes/${id}`),

  delete: (id: number, reason?: string) => request.delete(`/api/resumes/${id}`, { params: { reason } }),

  trash: () => request.get('/api/resumes/trash'),

  restore: (id: number) => request.post(`/api/resumes/${id}/restore`),

  purge: (id: number) => request.delete(`/api/resumes/${id}/purge`)
}

// ==================== 岗位接口 ====================

export const jobApi = {
  list: (params?: { keyword?: string; department?: string; active?: boolean; jobType?: string; minEducation?: string }) =>
    request.get('/api/jobs', { params }),
  
  get: (id: number) => request.get(`/api/jobs/${id}`),
  
  create: (data: any) => request.post('/api/jobs', data),
  
  update: (id: number, data: any) => request.put(`/api/jobs/${id}`, data),
  
  delete: (id: number) => request.delete(`/api/jobs/${id}`),
  
  types: () => request.get('/api/jobs/types')
}

// ==================== 筛选接口 ====================

export const screeningApi = {
  screenAll: (provider?: string) =>
    request.post('/api/screen/all', null, {
      params: { provider }
    }),

  screenOneVsAllJobs: (resumeId: number, provider?: string) =>
    request.post(`/api/screen/${resumeId}/all-jobs`, null, {
      params: { provider }
    }),
  
  screenAllVsOneJob: (jobId: number, provider?: string) =>
    request.post(`/api/screen/job/${jobId}/all-resumes`, null, {
      params: { provider }
    }),
  
  screenOneVsOne: (resumeId: number, jobId: number, provider?: string) =>
    request.post(`/api/screen/${resumeId}/${jobId}`, null, {
      params: { provider }
    }),
  
  getResults: () => request.get('/api/results'),
  
  getResultsByResume: (resumeId: number) =>
    request.get(`/api/results/resume/${resumeId}`),
  
  getResultsByJob: (jobId: number) =>
    request.get(`/api/results/job/${jobId}`),
  
  getStats: () => request.get('/api/stats'),
  
  exportResults: () => request.get('/api/results/export', { responseType: 'blob' })
}

// ==================== 招聘接口 ====================

export const recruitmentApi = {
  // 人力编制
  listManpowerPlans: (params?: { year?: number }) =>
    request.get('/api/recruitment/manpower-plans', { params }),
  createManpowerPlan: (data: any) =>
    request.post('/api/recruitment/manpower-plans', data),
  updateManpowerPlan: (id: number, data: any) =>
    request.put(`/api/recruitment/manpower-plans/${id}`, data),
  approveManpowerPlan: (id: number) =>
    request.put(`/api/recruitment/manpower-plans/${id}/approve`),

  // 招聘计划
  listPlans: () => request.get('/api/recruitment/plans'),
  createPlan: (data: any) => request.post('/api/recruitment/plans', data),
  updatePlan: (id: number, data: any) => request.put(`/api/recruitment/plans/${id}`, data),
  approvePlan: (id: number) =>
    request.put(`/api/recruitment/plans/${id}/approve`),

  // 面试
  listInterviews: () => request.get('/api/recruitment/interviews'),
  createInterview: (data: any) =>
    request.post('/api/recruitment/interviews', data),
  updateInterview: (id: number, data: any) =>
    request.put(`/api/recruitment/interviews/${id}`, data),
  updateInterviewResult: (id: number, data: any) =>
    request.put(`/api/recruitment/interviews/${id}/result`, data),
  createInterviewFromResult: (resultId: number, data: any) =>
    request.post(`/api/recruitment/interviews/from-result/${resultId}`, data),

  // Offer
  listOffers: () => request.get('/api/recruitment/offers'),
  createOffer: (data: any) => request.post('/api/recruitment/offers', data),
  sendOffer: (id: number) =>
    request.put(`/api/recruitment/offers/${id}/send`),
  confirmOffer: (id: number) =>
    request.put(`/api/recruitment/offers/${id}/confirm`),
  rejectOffer: (id: number, data: any) =>
    request.put(`/api/recruitment/offers/${id}/reject`, data),
  createOfferFromInterview: (interviewId: number, data: any) =>
    request.post(`/api/recruitment/offers/from-interview/${interviewId}`, data),

  // 部门与统计
  listDepartments: () => request.get('/api/recruitment/departments'),
  getStats: () => request.get('/api/recruitment/stats')
}

// ==================== LLM接口 ====================

export const llmApi = {
  getProviders: () => request.get('/api/llm/providers'),
  saveProvider: (provider: string, data: Record<string, string>) =>
    request.put(`/api/llm/config/${provider}`, data),
  testProvider: (provider: string) => request.post(`/api/llm/test/${provider}`),
  setDefault: (provider: string) => request.put(`/api/llm/default/${provider}`)
}

// ==================== 邮件导入接口 ====================

export const mailApi = {
  getConfig: (): Promise<any> => request.get('/api/mail/config'),
  saveConfig: (data: Record<string, string>): Promise<any> => request.put('/api/mail/config', data),
  test: (): Promise<any> => request.post('/api/mail/test'),
  importNow: (provider?: string): Promise<any> =>
    request.post('/api/mail/import', null, { params: { provider } }),
  importStatus: (): Promise<any> => request.get('/api/mail/import-status'),
  logs: (): Promise<any> => request.get('/api/mail/logs'),
  reprocess: (logId: number): Promise<any> => request.post(`/api/mail/logs/${logId}/reprocess`)
}


// ==================== 外部集成接口 ====================

export interface ConnectorSummary {
  type: 'JIANDAOYUN' | 'DINGTALK' | string
  configured: boolean
  capabilities: string[]
  remoteVerified?: boolean
  pullEnabled?: boolean
  [key: string]: unknown
}

export interface ConnectionTestResult {
  success: boolean
  message: string
  details: Record<string, unknown>
}

export interface IntegrationTask {
  id: number
  connectorType: string
  taskType: string
  triggerType: string
  status: string
  progress: number
  attemptCount: number
  maxAttempts: number
  errorCode?: string
  errorMessage?: string
  traceId: string
  createdAt: string
}

export const connectorApi = {
  list: (): Promise<ConnectorSummary[]> => request.get('/api/connectors'),
  status: (type: string): Promise<ConnectorSummary> => request.get(`/api/connectors/${type}/status`),
  test: (type: string): Promise<ConnectionTestResult> => request.post(`/api/connectors/${type}/test`),
  sync: (type: string, taskType = 'PULL_RESUME'): Promise<{ taskId: number; status: string; traceId?: string }> =>
    request.post(`/api/connectors/${type}/sync`, { taskType })
}

export const integrationTaskApi = {
  list: (): Promise<IntegrationTask[]> => request.get('/api/integration/sync-tasks'),
  get: (id: number): Promise<IntegrationTask> => request.get(`/api/integration/sync-tasks/${id}`),
  retry: (id: number, reason: string): Promise<{ taskId: number; status: string }> =>
    request.post(`/api/integration/sync-tasks/${id}/retry`, { reason })
}

export const tenantConfigApi = {
  list: (): Promise<Array<{ key: string; value: string; configured: boolean; sensitive: boolean; source: string }>> =>
    request.get('/api/tenant/config'),
  update: (key: string, value: string): Promise<{ success: boolean; message: string }> =>
    request.put(`/api/tenant/config/${encodeURIComponent(key)}`, { value })
}

// ==================== 组织架构接口 ====================

export const organizationApi = {
  listCompanies: () => request.get('/api/hr/companies'),
  getCompany: (id: number) => request.get(`/api/hr/companies/${id}`),
  listDepartments: (companyId?: number) =>
    request.get('/api/hr/departments', { params: { companyId } }),
  listEmployees: (params?: { departmentId?: number; status?: string; keyword?: string }) =>
    request.get('/api/hr/employees', { params }),
  getEmployee: (id: number) => request.get(`/api/hr/employees/${id}`)
}

// ==================== 编制接口 ====================

export const manpowerApi = {
  listPlans: (params?: { year?: number; status?: string }) =>
    request.get('/api/hr/manpower-plans', { params }),
  getPlan: (id: number) => request.get(`/api/hr/manpower-plans/${id}`),
  createPlan: (data: any) => request.post('/api/hr/manpower-plans', data),
  updatePlan: (id: number, data: any) => request.put(`/api/hr/manpower-plans/${id}`, data),
  approvePlan: (id: number) => request.post(`/api/hr/manpower-plans/${id}/approve`),
  listLines: (planId: number) => request.get(`/api/hr/manpower-plans/${planId}/lines`),
  createLine: (planId: number, data: any) => request.post(`/api/hr/manpower-plans/${planId}/lines`, data),
  updateLine: (lineId: number, data: any) => request.put(`/api/hr/manpower-lines/${lineId}`, data),
  listPositions: () => request.get('/api/hr/positions')
}

// ==================== 招聘需求接口 ====================

export const recruitmentRequestApi = {
  list: (params?: { departmentId?: number; status?: string }) =>
    request.get('/api/hr/recruitment/requests', { params }),
  get: (id: number) => request.get(`/api/hr/recruitment/requests/${id}`),
  create: (data: any) => request.post('/api/hr/recruitment/requests', data),
  update: (id: number, data: any) => request.put(`/api/hr/recruitment/requests/${id}`, data),
  submit: (id: number) => request.post(`/api/hr/recruitment/requests/${id}/submit`),
  startApproval: (id: number, payload: string) =>
    request.post(`/api/hr/recruitment/requests/${id}/approval`, { payload }),
  cancel: (id: number, reason: string) =>
    request.post(`/api/hr/recruitment/requests/${id}/cancel`, { reason }),
  close: (id: number) => request.post(`/api/hr/recruitment/requests/${id}/close`),
  listChanges: (id: number) => request.get(`/api/hr/recruitment/requests/${id}/changes`),
  listApprovals: (id: number) => request.get(`/api/hr/recruitment/requests/${id}/approvals`),
  convert: (requestId: number, targetPlanId?: number) =>
    request.post(`/api/hr/recruitment/requests/${requestId}/convert`, null, { params: { targetPlanId } }),
  // 招聘计划
  listPlans: (status?: string) =>
    request.get('/api/hr/recruitment/plans', { params: { status } }),
  createPlan: (data: any) => request.post('/api/hr/recruitment/plans', data),
  activatePlan: (id: number) => request.post(`/api/hr/recruitment/plans/${id}/activate`),
  closePlan: (id: number) => request.post(`/api/hr/recruitment/plans/${id}/close`),
  listPlanRequests: (planId: number) => request.get(`/api/hr/recruitment/plans/${planId}/requests`),
  // 岗位发布
  listPostings: (status?: string) =>
    request.get('/api/hr/recruitment/postings', { params: { status } }),
  createPosting: (data: any) => request.post('/api/hr/recruitment/postings', data),
  publishPosting: (id: number) => request.post(`/api/hr/recruitment/postings/${id}/publish`),
  closePosting: (id: number) => request.post(`/api/hr/recruitment/postings/${id}/close`)
}

// ==================== 候选人接口 ====================

export const candidateApi = {
  list: (params?: { keyword?: string; blacklisted?: boolean }) =>
    request.get('/api/hr/candidates', { params }),
  get: (id: number) => request.get(`/api/hr/candidates/${id}`),
  create: (data: any) => request.post('/api/hr/candidates', data),
  update: (id: number, data: any) => request.put(`/api/hr/candidates/${id}`, data),
  blacklist: (id: number, reason: string) =>
    request.post(`/api/hr/candidates/${id}/blacklist`, { reason }),
  unblacklist: (id: number) => request.post(`/api/hr/candidates/${id}/unblacklist`),
  // 简历 V2
  listResumes: () => request.get('/api/hr/resumes-v2'),
  uploadResume: (data: any) => request.post('/api/hr/resumes-v2', data),
  markResumeParsed: (id: number, data: any) => request.post(`/api/hr/resumes-v2/${id}/parsed`, data),
  markResumeParseFailed: (id: number, reason: string) =>
    request.post(`/api/hr/resumes-v2/${id}/parse-failed`, { reason }),
  markResumeDuplicate: (id: number, duplicateOfId: number) =>
    request.post(`/api/hr/resumes-v2/${id}/duplicate`, { duplicateOfId }),
  listResumeAttachments: (resumeId: number) =>
    request.get(`/api/hr/resumes-v2/${resumeId}/attachments`),
  uploadAttachment: (resumeId: number, data: any) =>
    request.post(`/api/hr/resumes-v2/${resumeId}/attachments`, data),
  listEducations: (resumeId: number) => request.get(`/api/hr/resumes-v2/${resumeId}/educations`),
  addEducation: (resumeId: number, data: any) =>
    request.post(`/api/hr/resumes-v2/${resumeId}/educations`, data),
  listWorkExperiences: (resumeId: number) =>
    request.get(`/api/hr/resumes-v2/${resumeId}/work-experiences`),
  addWorkExperience: (resumeId: number, data: any) =>
    request.post(`/api/hr/resumes-v2/${resumeId}/work-experiences`, data),
  // 候选人岗位流程
  listCandidatePositions: (params?: { candidateId?: number; requestId?: number; postingId?: number; stage?: string }) =>
    request.get('/api/hr/candidate-positions', { params }),
  getCandidatePosition: (id: number) => request.get(`/api/hr/candidate-positions/${id}`),
  createCandidatePosition: (data: any) => request.post('/api/hr/candidate-positions', data),
  transitionStage: (id: number, targetStage: string, reason?: string) =>
    request.post(`/api/hr/candidate-positions/${id}/transition`, { targetStage, reason }),
  reject: (id: number, reason: string) => request.post(`/api/hr/candidate-positions/${id}/reject`, { reason }),
  reopen: (id: number) => request.post(`/api/hr/candidate-positions/${id}/reopen`),
  listLogs: (id: number) => request.get(`/api/hr/candidate-positions/${id}/logs`)
}

// ==================== 智能筛选 V2 接口 ====================

export const screeningV2Api = {
  screen: (resumeV2Id: number, positionId: number, provider?: string) =>
    request.post('/api/hr/screening-v2/screen', null, { params: { resumeV2Id, positionId, provider } }),
  screenForCandidatePosition: (cpId: number, provider?: string) =>
    request.post(`/api/hr/screening-v2/screen/candidate-position/${cpId}`, null, { params: { provider } }),
  shortlist: (positionId: number) => request.get(`/api/hr/screening-v2/shortlist/${positionId}`),
  byResume: (resumeV2Id: number) => request.get(`/api/hr/screening-v2/by-resume/${resumeV2Id}`),
  byPosition: (positionId: number) => request.get(`/api/hr/screening-v2/by-position/${positionId}`),
  get: (id: number) => request.get(`/api/hr/screening-v2/${id}`),
  review: (id: number, data: any) => request.post(`/api/hr/screening-v2/${id}/review`, data),
  listReviews: (id: number) => request.get(`/api/hr/screening-v2/${id}/reviews`)
}

// ==================== 面试 V2 接口 ====================

export const interviewV2Api = {
  schedule: (data: any) => request.post('/api/hr/interviews', data),
  reschedule: (id: number, data: any) => request.put(`/api/hr/interviews/${id}/reschedule`, data),
  cancel: (id: number, data: any) => request.put(`/api/hr/interviews/${id}/cancel`, data),
  submitEvaluation: (id: number, data: any) => request.post(`/api/hr/interviews/${id}/evaluations`, data),
  decide: (id: number, data: any) => request.post(`/api/hr/interviews/${id}/decide`, data),
  listParticipants: (id: number) => request.get(`/api/hr/interviews/${id}/participants`),
  listEvaluations: (id: number) => request.get(`/api/hr/interviews/${id}/evaluations`),
  listChangeLogs: (id: number) => request.get(`/api/hr/interviews/${id}/change-logs`),
  byCandidatePosition: (cpId: number) => request.get(`/api/hr/interviews/by-candidate-position/${cpId}`),
  forInterviewer: (id: number, interviewerId: number) =>
    request.get(`/api/hr/interviews/${id}/for-interviewer/${interviewerId}`)
}

// ==================== Offer V2 接口 ====================

export interface CreateOfferRequest {
  candidatePositionId: number
  positionName: string
  salaryBase: number
  salaryMonthCount: number
  benefits?: string
  expectedEntryDate: string
  probationMonths?: number
  workLocation?: string
  employmentType?: string
}

export interface GenerateOfferDocumentRequest {
  documentType: string
  templateVersion: string
}

export interface SendOfferRequest {
  channel: string
  recipient: string
  documentId: number
}

export interface SubmitMaterialRequest {
  materialType: string
  fileName: string
  filePath: string
  fileHash?: string
  fileSize?: number
  mimeType?: string
}

export interface VerifyMaterialRequest {
  verifyStatus: 'VERIFIED' | 'REJECTED'
  rejectReason: string | null
}

export interface CompleteOnboardingRequest {
  employeeId: number
  employeeCode: string
  actualEntryDate: string
}

export const offerV2Api = {
  list: (params?: { status?: string; candidatePositionId?: number }) =>
    request.get('/api/hr/offers-v2', { params }),
  get: (id: number) => request.get(`/api/hr/offers-v2/${id}`),
  create: (data: CreateOfferRequest) => request.post('/api/hr/offers-v2', data),
  submitApproval: (id: number, payload: string) =>
    request.post(`/api/hr/offers-v2/${id}/submit-approval`, { payload }),
  approve: (id: number, comment?: string) =>
    request.post(`/api/hr/offers-v2/${id}/approve`, { comment }),
  reject: (id: number, reason: string) =>
    request.post(`/api/hr/offers-v2/${id}/reject`, { reason }),
  generateDocument: (id: number, data: GenerateOfferDocumentRequest) =>
    request.post(`/api/hr/offers-v2/${id}/generate-document`, data),
  send: (id: number, data: SendOfferRequest) => request.post(`/api/hr/offers-v2/${id}/send`, data),
  accept: (id: number) => request.post(`/api/hr/offers-v2/${id}/accept`),
  decline: (id: number, reason: string) =>
    request.post(`/api/hr/offers-v2/${id}/decline`, { reason }),
  expire: (id: number, reason: string) =>
    request.post(`/api/hr/offers-v2/${id}/expire`, { reason }),
  listDocuments: (id: number) => request.get(`/api/hr/offers-v2/${id}/documents`),
  listDeliveries: (id: number) => request.get(`/api/hr/offers-v2/${id}/deliveries`),
  // 入职
  startOnboarding: (offerId: number) =>
    request.post(`/api/hr/offers-v2/${offerId}/onboarding`),
  getOnboarding: (onboardingId: number) => request.get(`/api/hr/offers-v2/onboarding/${onboardingId}`),
  listOnboarding: (status?: string) =>
    request.get('/api/hr/offers-v2/onboarding', { params: { status } }),
  submitMaterial: (onboardingId: number, data: SubmitMaterialRequest) =>
    request.post(`/api/hr/offers-v2/onboarding/${onboardingId}/materials`, data),
  verifyMaterial: (materialId: number, data: VerifyMaterialRequest) =>
    request.post(`/api/hr/offers-v2/onboarding/materials/${materialId}/verify`, data),
  completeOnboarding: (onboardingId: number, data: CompleteOnboardingRequest) =>
    request.post(`/api/hr/offers-v2/onboarding/${onboardingId}/complete`, data),
  markNoShow: (onboardingId: number, reason: string) =>
    request.post(`/api/hr/offers-v2/onboarding/${onboardingId}/no-show`, { reason }),
  cancelOnboarding: (onboardingId: number, reason: string) =>
    request.post(`/api/hr/offers-v2/onboarding/${onboardingId}/cancel`, { reason }),
  listMaterials: (onboardingId: number) =>
    request.get(`/api/hr/offers-v2/onboarding/${onboardingId}/materials`)
}

// ==================== 字段中心接口 ====================

export const metadataApi = {
  // 字段定义
  listDefinitions: (params?: { objectType?: string; status?: string }) =>
    request.get('/api/metadata/definitions', { params }),
  getDefinition: (id: number) => request.get(`/api/metadata/definitions/${id}`),
  createDefinition: (data: any) => request.post('/api/metadata/definitions', data),
  updateDefinition: (id: number, data: any) => request.put(`/api/metadata/definitions/${id}`, data),
  deleteDefinition: (id: number) => request.delete(`/api/metadata/definitions/${id}`),
  deprecate: (id: number) => request.post(`/api/metadata/definitions/${id}/deprecate`),
  // 版本
  listVersions: (id: number) => request.get(`/api/metadata/definitions/${id}/versions`),
  getCurrentVersion: (id: number) => request.get(`/api/metadata/definitions/${id}/versions/current`),
  publishVersion: (id: number, data: any) => request.post(`/api/metadata/definitions/${id}/versions`, data),
  // 选项
  listOptions: (id: number, onlyActive = false) =>
    request.get(`/api/metadata/definitions/${id}/options`, { params: { onlyActive } }),
  addOption: (id: number, data: any) => request.post(`/api/metadata/definitions/${id}/options`, data),
  toggleOption: (optionId: number, active: boolean) =>
    request.post(`/api/metadata/options/${optionId}/toggle`, null, { params: { active } }),
  // 权限
  listPermissions: (fieldId: number) => request.get(`/api/metadata/fields/${fieldId}/permissions`),
  listByRole: (roleCode: string) =>
    request.get('/api/metadata/permissions/by-role', { params: { roleCode } }),
  grantPermission: (fieldId: number, data: any) =>
    request.post(`/api/metadata/fields/${fieldId}/permissions`, data),
  updatePermission: (id: number, data: any) => request.put(`/api/metadata/permissions/${id}`, data),
  revokePermission: (id: number) => request.delete(`/api/metadata/permissions/${id}`),
  decide: (fieldId: number, data: any) => request.post(`/api/metadata/fields/${fieldId}/decide`, data),
  // 映射
  listMappings: (fieldId: number) => request.get(`/api/metadata/fields/${fieldId}/mappings`),
  // 动态表单 Schema
  getSchema: (objectType: string) => request.get(`/api/metadata/schemas/${objectType}`),
  // 变更审计
  listChangeLogs: (params?: { fieldId?: number; objectType?: string }) =>
    request.get('/api/metadata/change-logs', { params })
}

// ==================== 驾驶舱接口 ====================

export const analyticsApi = {
  dashboard: () => request.get('/api/analytics/dashboard'),
  funnel: () => request.get('/api/analytics/funnel'),
  fullFunnel: () => request.get('/api/analytics/funnel/full'),
  efficiency: () => request.get('/api/analytics/efficiency'),
  manpower: () => request.get('/api/analytics/manpower'),
  requests: () => request.get('/api/analytics/requests'),
  offers: () => request.get('/api/analytics/offers'),
  onboarding: () => request.get('/api/analytics/onboarding'),
  syncHealth: (recentDays = 7) => request.get('/api/analytics/sync-health', { params: { recentDays } }),
  syncHealthDetail: (connectorType?: string, limit = 50) =>
    request.get('/api/analytics/sync-health/detail', { params: { connectorType, limit } }),
  // 事件
  events: (params: { eventType?: string; metricCode?: string; start?: string; end?: string }) =>
    request.get('/api/analytics/events', { params }),
  // 快照
  generateDaily: (date: string) => request.post('/api/analytics/snapshots/daily', null, { params: { date } }),
  generateWeekly: (date: string) => request.post('/api/analytics/snapshots/weekly', null, { params: { date } }),
  generateMonthly: (date: string) => request.post('/api/analytics/snapshots/monthly', null, { params: { date } }),
  backfill: (start: string, end: string) =>
    request.post('/api/analytics/snapshots/backfill', null, { params: { start, end } }),
  trend: (metricCode: string, periodType = 'DAILY', dimensionKey?: string) =>
    request.get('/api/analytics/snapshots/trend', { params: { metricCode, periodType, dimensionKey } }),
  dailyAt: (date: string) => request.get('/api/analytics/snapshots/daily', { params: { date } }),
  dailyBetween: (start: string, end: string) =>
    request.get('/api/analytics/snapshots/daily/between', { params: { start, end } }),
  compare: (metricCodes: string, periodType = 'DAILY', dimensionKey?: string) =>
    request.get('/api/analytics/snapshots/compare', { params: { metricCodes, periodType, dimensionKey } })
}

// ==================== 密钥管理接口（文档第 8 节：API Secret/Webhook Secret/回调 AES Key 进入密钥管理，不返回原值） ====================

export const secretApi = {
  /** 列出所有密钥（脱敏视图，永不返回原值） */
  list: () => request.get('/api/hr/secrets'),
  /** 查询单个密钥（脱敏视图） */
  get: (key: string) => request.get(`/api/hr/secrets/${encodeURIComponent(key)}`),
  /** 检查密钥是否已配置 */
  isConfigured: (key: string) => request.get(`/api/hr/secrets/${encodeURIComponent(key)}/configured`),
  /** 写入租户密钥（不回显原值） */
  store: (key: string, value: string, description?: string) =>
    request.post(`/api/hr/secrets/${encodeURIComponent(key)}`, { value, description }),
  /** 校验密钥是否匹配（不返回原值，仅返回布尔） */
  verify: (key: string, value: string) =>
    request.post(`/api/hr/secrets/${encodeURIComponent(key)}/verify`, { value })
}

// ==================== 审计日志接口（文档第 8 节：下载/导出/解密/批量查询/状态纠错/同步重放全部审计） ====================

export const auditApi = {
  /** 分页查询审计日志 */
  list: (params?: { operation?: string; operatorId?: number; page?: number; size?: number }) =>
    request.get('/api/hr/audit-logs', { params }),
  /** 查询某目标对象的操作时间线 */
  listByTarget: (targetType: string, targetId: number) =>
    request.get(`/api/hr/audit-logs/targets/${targetType}/${targetId}`),
  /** 查询某业务对象的所有操作记录 */
  listByBusiness: (businessType: string, businessId: number) =>
    request.get(`/api/hr/audit-logs/business/${businessType}/${businessId}`),
  /** 统计最近时间窗口内某操作的次数 */
  countRecent: (operation: string, windowSeconds = 3600) =>
    request.get('/api/hr/audit-logs/stats/recent', { params: { operation, windowSeconds } })
}
