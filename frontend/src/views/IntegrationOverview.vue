<template>
  <div class="integration-page">
    <div class="page-header">
      <div>
        <h2>外部集成中心</h2>
        <p>管理简道云、钉钉连接，查看同步任务并处理失败。</p>
      </div>
      <el-button :loading="loading" @click="loadAll">刷新</el-button>
    </div>

    <el-alert
      title="连接状态说明"
      type="info"
      :closable="false"
      show-icon
      description="已配置只表示参数已保存；只有真实连接测试成功才代表外部权限和目标资源可用。"
    />

    <el-row :gutter="16" class="connector-grid">
      <el-col v-for="connector in connectors" :key="connector.type" :xs="24" :lg="12">
        <el-card>
          <template #header>
            <div class="card-header">
              <strong>{{ connectorName(connector.type) }}</strong>
              <el-tag :type="connector.configured ? 'success' : 'info'">
                {{ connector.configured ? '已配置' : '未配置' }}
              </el-tag>
            </div>
          </template>

          <el-descriptions :column="1" border>
            <el-descriptions-item label="连接器标识">{{ connector.type }}</el-descriptions-item>
            <el-descriptions-item label="能力">
              <el-tag v-for="capability in connector.capabilities" :key="capability" size="small" class="capability">
                {{ capability }}
              </el-tag>
            </el-descriptions-item>
            <el-descriptions-item v-if="connector.type === 'JIANDAOYUN'" label="定时拉取">
              {{ connector.pullEnabled ? '已启用' : '未启用' }}
            </el-descriptions-item>
            <el-descriptions-item v-if="connector.type === 'DINGTALK'" label="远端验证">
              {{ connector.remoteVerified ? '已验证' : '未验证' }}
            </el-descriptions-item>
          </el-descriptions>

          <div class="actions">
            <el-button @click="openConfig(connector.type)">配置</el-button>
            <el-button :loading="testing === connector.type" @click="testConnector(connector.type)">测试连接</el-button>
            <el-button
              v-if="connector.capabilities.includes(defaultTask(connector.type))"
              type="primary"
              :loading="syncing === connector.type"
              @click="syncConnector(connector.type)"
            >立即同步</el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <el-card>
      <template #header>
        <div class="card-header">
          <strong>最近同步任务</strong>
          <span class="muted">手工触发、定时任务和重试共用同一任务记录</span>
        </div>
      </template>
      <el-table :data="tasks" empty-text="暂无同步任务">
        <el-table-column prop="id" label="任务ID" width="90" />
        <el-table-column prop="connectorType" label="连接器" width="130" />
        <el-table-column prop="taskType" label="任务类型" width="150" />
        <el-table-column prop="triggerType" label="触发方式" width="110" />
        <el-table-column label="状态" width="120">
          <template #default="scope">
            <el-tag :type="statusType(scope.row.status)">{{ scope.row.status }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="progress" label="进度" width="90" />
        <el-table-column label="执行次数" width="100">
          <template #default="scope">
            {{ scope.row.attemptCount ?? 0 }}/{{ scope.row.maxAttempts ?? 3 }}
          </template>
        </el-table-column>
        <el-table-column prop="errorMessage" label="错误" min-width="200" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="创建时间" width="180" />
        <el-table-column label="操作" width="100" fixed="right">
          <template #default="scope">
            <el-button
              v-if="['FAILED', 'DEAD_LETTER', 'CANCELLED'].includes(scope.row.status)"
              link type="primary" @click="retryTask(scope.row.id)"
            >重试</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="configVisible" :title="`${connectorName(editingType)}配置`" width="680px">
      <el-form label-width="170px">
        <template v-if="editingType === 'JIANDAOYUN'">
          <el-form-item label="AppId"><el-input v-model="form['jdy.app-id']" /></el-form-item>
          <el-form-item label="AppSecret"><el-input v-model="form['jdy.app-secret']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="Webhook Secret"><el-input v-model="form['jdy.webhook-secret']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="简历表单 EntryId"><el-input v-model="form['jdy.form.resume.entry-id']" /></el-form-item>
          <el-form-item label="字段映射 JSON"><el-input v-model="form['jdy.form.resume.field-mapping']" type="textarea" :rows="5" /></el-form-item>
          <el-form-item label="启用定时拉取"><el-switch v-model="jdyPullEnabled" /></el-form-item>
          <el-form-item label="拉取间隔（秒）"><el-input-number v-model="jdyPullInterval" :min="30" :max="86400" /></el-form-item>
          <el-form-item label="单批数量"><el-input-number v-model="jdyPullBatchSize" :min="1" :max="100" /></el-form-item>
        </template>
        <template v-else>
          <el-form-item label="CorpId"><el-input v-model="form['dingtalk.corp-id']" /></el-form-item>
          <el-form-item label="AgentId"><el-input v-model="form['dingtalk.agent-id']" /></el-form-item>
          <el-form-item label="AppKey"><el-input v-model="form['dingtalk.app-key']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="AppSecret"><el-input v-model="form['dingtalk.app-secret']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="回调 Token"><el-input v-model="form['dingtalk.callback-token']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="回调 AES Key"><el-input v-model="form['dingtalk.callback-aes-key']" show-password placeholder="留空保持原值" /></el-form-item>
          <el-form-item label="启用组织同步"><el-switch v-model="dingOrgEnabled" /></el-form-item>
          <el-form-item label="启用通知"><el-switch v-model="dingNotificationEnabled" /></el-form-item>
        </template>
      </el-form>
      <template #footer>
        <el-button @click="configVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveConfig">保存配置</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="testVisible" title="连接测试结果" width="560px">
      <el-result
        :status="testResult.success ? 'success' : 'error'"
        :title="testResult.success ? '验证成功' : '验证失败'"
        :sub-title="testResult.message"
      />
      <pre v-if="Object.keys(testResult.details || {}).length" class="details">{{ testResult.details }}</pre>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  connectorApi,
  integrationTaskApi,
  tenantConfigApi,
  type ConnectionTestResult,
  type ConnectorSummary,
  type IntegrationTask
} from '../api'

const connectors = ref<ConnectorSummary[]>([])
const tasks = ref<IntegrationTask[]>([])
const loading = ref(false)
const testing = ref('')
const syncing = ref('')
const saving = ref(false)
const configVisible = ref(false)
const testVisible = ref(false)
const editingType = ref('JIANDAOYUN')
const form = ref<Record<string, string>>({})
const testResult = ref<ConnectionTestResult>({ success: false, message: '', details: {} })
const jdyPullEnabled = ref(false)
const jdyPullInterval = ref(300)
const jdyPullBatchSize = ref(50)
const dingOrgEnabled = ref(false)
const dingNotificationEnabled = ref(false)

function connectorName(type: string) {
  return type === 'JIANDAOYUN' ? '简道云' : type === 'DINGTALK' ? '钉钉' : type
}

function defaultTask(type: string) {
  return type === 'DINGTALK' ? 'ORG_SYNC' : 'PULL_RESUME'
}

function statusType(status: string) {
  if (status === 'SUCCEEDED') return 'success'
  if (['FAILED', 'DEAD_LETTER'].includes(status)) return 'danger'
  if (status === 'RUNNING') return 'warning'
  return 'info'
}

async function loadAll() {
  loading.value = true
  try {
    const [connectorData, taskData] = await Promise.all([connectorApi.list(), integrationTaskApi.list()])
    connectors.value = connectorData
    tasks.value = taskData
  } catch (error: any) {
    ElMessage.error(error.message || '加载集成信息失败')
  } finally {
    loading.value = false
  }
}

async function openConfig(type: string) {
  editingType.value = type
  try {
    const configs = await tenantConfigApi.list()
    form.value = Object.fromEntries(configs.map(item => [item.key, item.sensitive ? '' : item.value || '']))
    jdyPullEnabled.value = valueBoolean(configs, 'jdy.pull.enabled')
    jdyPullInterval.value = Number(valueOf(configs, 'jdy.pull.interval-seconds') || 300)
    jdyPullBatchSize.value = Number(valueOf(configs, 'jdy.pull.batch-size') || 50)
    dingOrgEnabled.value = valueBoolean(configs, 'dingtalk.org-sync.enabled')
    dingNotificationEnabled.value = valueBoolean(configs, 'dingtalk.notification.enabled')
    configVisible.value = true
  } catch (error: any) {
    ElMessage.error(error.message || '加载配置失败')
  }
}

function valueOf(configs: Array<{ key: string; value: string }>, key: string) {
  return configs.find(item => item.key === key)?.value || ''
}

function valueBoolean(configs: Array<{ key: string; value: string }>, key: string) {
  return ['true', '1'].includes(valueOf(configs, key).toLowerCase())
}

async function saveConfig() {
  saving.value = true
  try {
    const prefix = editingType.value === 'JIANDAOYUN' ? 'jdy.' : 'dingtalk.'
    const controlledKeys = editingType.value === 'JIANDAOYUN'
      ? ['jdy.pull.enabled', 'jdy.pull.interval-seconds', 'jdy.pull.batch-size']
      : ['dingtalk.org-sync.enabled', 'dingtalk.notification.enabled']
    const updates = Object.entries(form.value)
      .filter(([key, value]) => key.startsWith(prefix) && value !== '' && !controlledKeys.includes(key))
      .map(([key, value]) => tenantConfigApi.update(key, value))
    if (editingType.value === 'JIANDAOYUN') {
      updates.push(tenantConfigApi.update('jdy.pull.enabled', String(jdyPullEnabled.value)))
      updates.push(tenantConfigApi.update('jdy.pull.interval-seconds', String(jdyPullInterval.value)))
      updates.push(tenantConfigApi.update('jdy.pull.batch-size', String(jdyPullBatchSize.value)))
    } else {
      updates.push(tenantConfigApi.update('dingtalk.org-sync.enabled', String(dingOrgEnabled.value)))
      updates.push(tenantConfigApi.update('dingtalk.notification.enabled', String(dingNotificationEnabled.value)))
    }
    await Promise.all(updates)
    ElMessage.success('配置已保存；请继续执行真实连接测试')
    configVisible.value = false
    await loadAll()
  } catch (error: any) {
    ElMessage.error(error.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function testConnector(type: string) {
  testing.value = type
  try {
    testResult.value = await connectorApi.test(type)
  } catch (error: any) {
    testResult.value = error.response?.data || { success: false, message: error.message || '测试失败', details: {} }
  } finally {
    testing.value = ''
    testVisible.value = true
  }
}

async function syncConnector(type: string) {
  syncing.value = type
  try {
    const result = await connectorApi.sync(type, defaultTask(type))
    ElMessage.success(`同步任务 #${result.taskId} 已进入队列`)
    await loadAll()
  } catch (error: any) {
    ElMessage.error(error.message || '创建同步任务失败')
  } finally {
    syncing.value = ''
  }
}

async function retryTask(id: number) {
  const { value } = await ElMessageBox.prompt('请输入本次重试原因', '重试同步任务', {
    inputValue: '配置或外部服务已恢复'
  })
  await integrationTaskApi.retry(id, value)
  ElMessage.success('重试任务已创建')
  await loadAll()
}

onMounted(loadAll)
</script>

<style scoped>
.integration-page { display: flex; flex-direction: column; gap: 16px; }
.page-header, .card-header, .actions { display: flex; align-items: center; justify-content: space-between; gap: 12px; }
.page-header h2 { margin: 0 0 6px; }
.page-header p, .muted { margin: 0; color: #909399; font-size: 13px; }
.connector-grid { margin-top: 0; }
.actions { justify-content: flex-end; margin-top: 16px; }
.capability { margin: 2px 6px 2px 0; }
.form-help { margin-left: 12px; }
.details { padding: 12px; background: #f5f7fa; border-radius: 4px; white-space: pre-wrap; word-break: break-all; }
</style>
