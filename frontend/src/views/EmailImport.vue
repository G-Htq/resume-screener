<template>
  <div class="mail-import-page">
    <!-- 邮箱配置 -->
    <el-card style="margin-bottom: 20px">
      <template #header>
        <div class="card-header">
          <span>邮箱导入配置（IMAP）</span>
          <el-button @click="loadConfig">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </template>

      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 16px"
        title="支持 IMAP SSL + 授权码接入（163/QQ/腾讯企业邮/阿里云邮等）。授权码在邮箱后台生成，非登录密码。"
      />

      <el-form :model="configForm" label-width="180px">
        <el-form-item label="IMAP 服务器地址">
          <el-input v-model="configForm['mail.imap.host']" placeholder="如 imap.qq.com" />
        </el-form-item>
        <el-form-item label="端口">
          <el-input-number v-model="portNum" :min="1" :max="65535" controls-position="right" />
        </el-form-item>
        <el-form-item label="邮箱账号">
          <el-input v-model="configForm['mail.imap.username']" placeholder="hr@company.com" />
        </el-form-item>
        <el-form-item label="授权码/密码">
          <el-input v-model="configForm['mail.imap.password']" placeholder="留空则不修改" show-password />
        </el-form-item>
        <el-form-item label="收件文件夹">
          <el-input v-model="configForm['mail.imap.folder']" placeholder="INBOX" />
        </el-form-item>
        <el-form-item label="SSL严格校验">
          <el-switch v-model="sslStrict" />
          <span class="hint">正式证书开启；企业自签证书关闭（默认）</span>
        </el-form-item>
        <el-form-item label="主题过滤词">
          <el-input v-model="configForm['mail.import.subject-filter']" placeholder="可选，仅导入主题含该词的邮件" />
        </el-form-item>
        <el-form-item label="解析后自动筛选">
          <el-switch v-model="autoScreen" />
          <span class="hint">非重复简历自动跑「×全部启用岗位」筛选</span>
        </el-form-item>
        <el-form-item label="参与定时轮询">
          <el-switch v-model="pollEnabled" />
          <span class="hint">开启后由后台定时拉取（需服务端启用 app.mail-poll-enabled）</span>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" :loading="saving" @click="saveConfig">保存配置</el-button>
          <el-button :loading="testing" @click="testConnection">测试连接</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <!-- 立即拉取 -->
    <el-card style="margin-bottom: 20px">
      <template #header>
        <div class="card-header">
          <span>立即拉取邮件</span>
        </div>
      </template>
      <div class="import-bar">
        <el-select v-model="selectedProvider" placeholder="解析/筛选模型" style="width: 220px">
          <el-option label="默认模型" value="" />
          <el-option
            v-for="p in providers"
            :key="p.code"
            :label="p.name + (p.available === 'true' ? ' ✓' : ' (未配置)')"
            :value="p.code"
          />
        </el-select>
        <el-button type="primary" :loading="importing" @click="importNow">
          <el-icon><Download /></el-icon>
          立即拉取未读邮件
        </el-button>
        <span class="hint">选择"默认模型"使用第一个可用模型；解析与自动筛选使用同一模型</span>
      </div>
      <el-alert
        v-if="importResult"
        :type="importResult.success ? 'success' : 'error'"
        :title="importResult.message"
        :closable="false"
        style="margin-top: 16px"
      />
      <el-button
        v-if="importResult?.imported > 0"
        type="success"
        style="margin-top: 12px"
        @click="openImportedResumes"
      >
        查看本次导入的 {{ importResult.imported }} 份简历
      </el-button>
    </el-card>

    <!-- 导入历史 -->
    <el-card>
      <template #header>
        <div class="card-header">
          <span>导入历史（最新 100 条）</span>
          <el-button size="small" @click="loadLogs">刷新</el-button>
        </div>
      </template>
      <el-table :data="logs" style="width: 100%" empty-text="暂无导入记录">
        <el-table-column prop="importedAt" label="导入时间" width="170">
          <template #default="{ row }">{{ formatTime(row.importedAt) }}</template>
        </el-table-column>
        <el-table-column prop="sender" label="发件人" width="200" show-overflow-tooltip />
        <el-table-column prop="messageSubject" label="主题" min-width="180" show-overflow-tooltip />
        <el-table-column prop="attachmentName" label="附件" min-width="160" show-overflow-tooltip />
        <el-table-column label="状态" width="150">
          <template #default="{ row }">
            <el-tag :type="statusType(row.importStatus)">{{ statusText(row.importStatus) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="failReason" label="说明" min-width="160" show-overflow-tooltip />
        <el-table-column label="简历" width="90">
          <template #default="{ row }">
            <el-button v-if="row.resumeId" link type="primary" @click="openImportedResumes">
              #{{ row.resumeId }}
            </el-button>
            <span v-else>-</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="110" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="canReprocess(row.importStatus)"
              size="small"
              type="primary"
              link
              :loading="reprocessingId === row.id"
              @click="reprocess(row)"
            >
              重新处理
            </el-button>
            <span v-else>-</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { ref, computed, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { Refresh, Download } from '@element-plus/icons-vue'
import { mailApi, llmApi } from '../api'

interface ConfigItem {
  key: string
  label: string
  value: string
  configured: boolean
  sensitive: boolean
  inputType: string
}

const configForm = ref<Record<string, string>>({})
const router = useRouter()
const portNum = ref(993)
const autoScreen = ref(false)
const pollEnabled = ref(false)
const sslStrict = ref(false)
const saving = ref(false)
const testing = ref(false)
const importing = ref(false)
const importResult = ref<any>(null)
const logs = ref<any[]>([])
const reprocessingId = ref<number | null>(null)
let importPollTimer: ReturnType<typeof setInterval> | null = null

const providers = ref<any[]>([])
const selectedProvider = ref('')

const configItems = ref<ConfigItem[]>([])

async function loadProviders() {
  try {
    providers.value = await llmApi.getProviders() as any
  } catch (e) {
    // ignore
  }
}

async function loadConfig() {
  try {
    configItems.value = await mailApi.getConfig()
    const form: Record<string, string> = {}
    for (const item of configItems.value) {
      // 敏感字段不回显真实值，表单留空（保存时空值跳过，不覆盖）
      form[item.key] = item.sensitive ? '' : item.value
    }
    configForm.value = form
    const portStr = configForm.value['mail.imap.port']
    portNum.value = portStr ? parseInt(portStr) || 993 : 993
    autoScreen.value = configForm.value['mail.import.auto-screen'] === 'true'
    pollEnabled.value = configForm.value['mail.import.enabled'] === 'true'
    sslStrict.value = configForm.value['mail.imap.ssl-strict'] === 'true'
  } catch (e) {
    ElMessage.error('加载配置失败')
  }
}

async function saveConfig() {
  const data: Record<string, string> = {
    ...configForm.value,
    'mail.imap.port': String(portNum.value),
    'mail.import.auto-screen': String(autoScreen.value),
    'mail.import.enabled': String(pollEnabled.value),
    'mail.imap.ssl-strict': String(sslStrict.value)
  }
  saving.value = true
  try {
    const res: any = await mailApi.saveConfig(data)
    if (res.success) {
      ElMessage.success(res.message)
      loadConfig()
    } else {
      ElMessage.error(res.message || '保存失败')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function testConnection() {
  testing.value = true
  try {
    const res: any = await mailApi.test()
    if (res.success) {
      ElMessage.success(`连接成功，文件夹 ${res.folder}：共 ${res.totalMessages} 封，未读 ${res.unreadMessages} 封`)
    } else {
      ElMessage.error(res.message || '连接失败')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '连接失败')
  } finally {
    testing.value = false
  }
}

async function importNow() {
  importing.value = true
  importResult.value = null
  try {
    const res: any = await mailApi.importNow(selectedProvider.value)
    importResult.value = res
    if (res.success) {
      ElMessage.success(res.message)
      loadLogs()
      startImportPolling()
    } else {
      ElMessage.error(res.message)
    }
  } catch (e: any) {
    importResult.value = { success: false, message: e.message || '拉取失败' }
    ElMessage.error(e.message || '拉取失败')
  } finally {
    importing.value = false
  }
}

function startImportPolling() {
  if (importPollTimer) return
  importPollTimer = setInterval(async () => {
    await loadLogs()
    try {
      const state: any = await mailApi.importStatus()
      // 收集器结束且解析队列为空时停止轮询
      const collectorDone = !state.running
      const parseDone = !state.hasParseJobs
      if (collectorDone && parseDone && importPollTimer) {
        clearInterval(importPollTimer)
        importPollTimer = null
      }
      // 如果收集器已完成但 importResult 仍是旧的 202 响应，用 lastResult 替换
      if (collectorDone && state.lastResult && importResult.value && !importResult.value.imported) {
        importResult.value = { ...importResult.value, ...state.lastResult }
      }
    } catch {
      // Keep the last visible history; the next manual refresh can retry.
    }
  }, 2000)
}

async function loadLogs() {
  try {
    logs.value = await mailApi.logs()
  } catch (e) {
    ElMessage.error('加载历史失败')
  }
}

function canReprocess(status: string) {
  return ['MANUAL_REVIEW', 'SKIPPED_NON_RESUME', 'FAILED', 'COMPLETED'].includes(status)
}

async function reprocess(row: any) {
  reprocessingId.value = row.id
  try {
    const res: any = await mailApi.reprocess(row.id)
    if (res.success) {
      ElMessage.success(res.message || '已重新入队')
      await loadLogs()
      startImportPolling()
    } else {
      ElMessage.error(res.message || '重新处理失败')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '重新处理失败')
  } finally {
    reprocessingId.value = null
  }
}

function openImportedResumes() {
  router.push('/resumes')
}

function statusText(s: string) {
  return {
    CHECKING: '附件检查中',
    QUEUED: '排队解析',
    PROCESSING: '正在解析',
    COMPLETED: '解析完成',
    IMPORTED: '已导入（旧记录）',
    MANUAL_REVIEW: '待人工复核',
    SKIPPED_NON_RESUME: '已跳过（旧非简历记录）',
    SKIPPED_SUBJECT: '已跳过（主题不匹配）',
    SKIPPED_UNSUPPORTED: '已跳过（附件类型）',
    SKIPPED_NO_ATTACHMENT: '跳过(无附件)',
    FAILED: '失败'
  }[s] || s
}

function statusType(s: string) {
  return {
    CHECKING: 'warning',
    QUEUED: 'warning',
    PROCESSING: 'warning',
    COMPLETED: 'success',
    IMPORTED: 'success',
    MANUAL_REVIEW: 'warning',
    SKIPPED_NON_RESUME: 'info',
    SKIPPED_SUBJECT: 'info',
    SKIPPED_UNSUPPORTED: 'info',
    SKIPPED_NO_ATTACHMENT: 'info',
    FAILED: 'danger'
  }[s] || 'info'
}

function formatTime(t: string) {
  if (!t) return ''
  return t.replace('T', ' ').substring(0, 19)
}

onMounted(() => {
  loadConfig()
  loadLogs()
  loadProviders()
})

onUnmounted(() => {
  if (importPollTimer) clearInterval(importPollTimer)
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.import-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
}
.hint {
  margin-left: 10px;
  color: #909399;
  font-size: 13px;
}
</style>
