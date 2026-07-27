<template>
  <div class="llm-config-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>AI模型配置</span>
          <el-button @click="loadProviders">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </template>

      <el-alert
        title="配置说明"
        type="info"
        :closable="false"
        style="margin-bottom: 20px"
      >
        <template #default>
          <p>配置会按当前租户持久化保存并立即生效；API Key 只显示脱敏预览。</p>
          <p>可自由修改兼容接口地址、模型名称、温度和最大 Token，并指定默认模型。</p>
        </template>
      </el-alert>

      <el-table :data="providers" style="width: 100%">
        <el-table-column prop="name" label="模型名称" width="150" />
        <el-table-column prop="model" label="模型" min-width="160" />
        <el-table-column prop="apiUrl" label="API 地址" min-width="240" show-overflow-tooltip />
        <el-table-column label="API Key" width="200">
          <template #default="{ row }">
            <span :style="{ color: row.configured ? '#67c23a' : '#909399' }">
              {{ row.apiKeyPreview }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100">
          <template #default="{ row }">
            <el-tag :type="row.configured ? 'success' : 'info'">
              {{ row.configured ? '已配置' : '未配置' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right">
          <template #default="{ row }">
            <el-button size="small" @click="showConfigDialog(row)">配置</el-button>
            <el-button 
              size="small" 
              type="success" 
              :loading="testingProvider === row.code"
              :disabled="!row.configured"
              @click="testProvider(row)"
            >
              测试
            </el-button>
            <el-button
              size="small"
              type="primary"
              plain
              :disabled="row.isDefault || !row.configured"
              @click="setDefaultProvider(row)"
            >
              {{ row.isDefault ? '默认模型' : '设为默认' }}
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 配置对话框 -->
    <el-dialog v-model="showDialog" :title="`配置 ${currentProvider?.name}`" width="500">
      <el-form :model="configForm" label-width="100px">
        <el-form-item label="提供商">
          <el-input :value="currentProvider?.name" disabled />
        </el-form-item>
        <el-form-item label="API地址">
          <el-input v-model="configForm.apiUrl" placeholder="OpenAI 兼容的 chat/completions 地址" />
        </el-form-item>
        <el-form-item label="模型名称">
          <el-input v-model="configForm.model" placeholder="如 deepseek-chat" />
        </el-form-item>
        <el-form-item label="API Key">
          <el-input 
            v-model="configForm.apiKey" 
            :placeholder="currentProvider?.configured ? '已配置，留空则保持不变' : '请输入 API Key'"
            show-password
          />
        </el-form-item>
        <el-form-item v-if="currentProvider?.code === 'wenxin'" label="Secret Key">
          <el-input v-model="configForm.secretKey" placeholder="留空则保持不变" show-password />
        </el-form-item>
        <el-form-item label="温度">
          <el-slider v-model="configForm.temperature" :min="0" :max="2" :step="0.1" show-input />
        </el-form-item>
        <el-form-item label="最大 Token">
          <el-input-number v-model="configForm.maxTokens" :min="256" :max="131072" :step="256" />
        </el-form-item>
      </el-form>
      
      <template #footer>
        <el-button @click="showDialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="saveConfig">保存</el-button>
      </template>
    </el-dialog>

    <!-- 测试结果对话框 -->
    <el-dialog v-model="showTestResult" title="测试结果" width="500">
      <el-result
        :status="testResult.success ? 'success' : 'error'"
        :title="testResult.success ? '测试成功' : '测试失败'"
        :sub-title="testResult.message"
      >
        <template #extra v-if="testResult.success">
          <el-card>
            <template #header>模型响应</template>
            <p>{{ testResult.response }}</p>
          </el-card>
        </template>
      </el-result>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { llmApi } from '../api'

const providers = ref<any[]>([])
const showDialog = ref(false)
const showTestResult = ref(false)
const currentProvider = ref<any>(null)
const configForm = ref({
  apiKey: '',
  secretKey: '',
  apiUrl: '',
  model: '',
  temperature: 0.1,
  maxTokens: 4096
})
const saving = ref(false)
const testingProvider = ref('')
const testResult = ref<any>({})

async function loadProviders() {
  try {
    providers.value = await llmApi.getProviders() as any
  } catch (e) {
    ElMessage.error('加载失败')
  }
}

function showConfigDialog(provider: any) {
  currentProvider.value = provider
  configForm.value = {
    apiKey: '',
    secretKey: '',
    apiUrl: provider.apiUrl || '',
    model: provider.model || '',
    temperature: Number(provider.temperature ?? 0.1),
    maxTokens: Number(provider.maxTokens ?? 4096)
  }
  showDialog.value = true
}

async function saveConfig() {
  if (!currentProvider.value.configured && !configForm.value.apiKey) {
    ElMessage.warning('首次配置请输入 API Key')
    return
  }
  if (!configForm.value.apiUrl || !configForm.value.model) {
    ElMessage.warning('API 地址和模型名称不能为空')
    return
  }

  saving.value = true
  try {
    const payload: Record<string, string> = {
      apiUrl: configForm.value.apiUrl,
      model: configForm.value.model,
      temperature: String(configForm.value.temperature),
      maxTokens: String(configForm.value.maxTokens)
    }
    if (configForm.value.apiKey) payload.apiKey = configForm.value.apiKey
    if (configForm.value.secretKey) payload.secretKey = configForm.value.secretKey
    const res: any = await llmApi.saveProvider(currentProvider.value.code, payload)
    
    if (res.success) {
      ElMessage.success('配置成功')
      showDialog.value = false
      loadProviders()
    } else {
      ElMessage.error(res.message || '配置失败')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '配置失败')
  } finally {
    saving.value = false
  }
}

async function testProvider(provider: any) {
  testingProvider.value = provider.code
  try {
    testResult.value = await llmApi.testProvider(provider.code)
    showTestResult.value = true
  } catch (e: any) {
    testResult.value = {
      success: false,
      message: e.message || '测试失败'
    }
    showTestResult.value = true
  } finally {
    testingProvider.value = ''
  }
}

async function setDefaultProvider(provider: any) {
  try {
    const res: any = await llmApi.setDefault(provider.code)
    if (res.success) {
      ElMessage.success(res.message)
      await loadProviders()
    } else {
      ElMessage.error(res.message || '设置失败')
    }
  } catch (e: any) {
    ElMessage.error(e.message || '设置失败')
  }
}

onMounted(() => {
  loadProviders()
})
</script>

<style scoped>
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
