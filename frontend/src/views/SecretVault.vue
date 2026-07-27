<template>
  <div class="secret-vault-page">
    <el-card>
      <template #header>
        <div class="card-header">
          <span>密钥管理</span>
          <el-button @click="loadSecrets" :loading="loading">
            <el-icon><Refresh /></el-icon>
            刷新
          </el-button>
        </div>
      </template>

      <el-alert
        title="安全提示"
        type="warning"
        :closable="false"
        style="margin-bottom: 20px"
      >
        <template #default>
          <p>API Secret、Webhook Secret 和回调 AES Key 在此加密存储，<strong>查询接口永不返回原值</strong>。</p>
          <p>写入时仅显示脱敏占位符；如需验证密钥是否正确，请使用"验证"功能。</p>
          <p>所有读写操作均记录审计日志。</p>
        </template>
      </el-alert>

      <el-table :data="secrets" v-loading="loading" style="width: 100%">
        <el-table-column prop="key" label="密钥键" min-width="220" show-overflow-tooltip />
        <el-table-column label="脱敏值" width="160">
          <template #default="{ row }">
            <span :style="{ color: row.configured ? '#67c23a' : '#909399' }">
              {{ row.masked }}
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
        <el-table-column label="来源" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="getSourceType(row.source)">
              {{ row.source }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="180">
          <template #default="{ row }">
            {{ formatTime(row.updatedAt) }}
          </template>
        </el-table-column>
        <el-table-column label="操作" width="220" fixed="right">
          <template #default="{ row }">
            <el-button size="small" type="primary" @click="openStoreDialog(row)">更新</el-button>
            <el-button size="small" @click="openVerifyDialog(row)">验证</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 更新密钥对话框 -->
    <el-dialog v-model="storeDialogVisible" title="更新密钥" width="500">
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 16px"
        title="写入后不会回显原值，仅显示脱敏占位符"
      />
      <el-form :model="storeForm" label-width="100px">
        <el-form-item label="密钥键">
          <el-input :value="storeTarget?.key" disabled />
        </el-form-item>
        <el-form-item label="当前状态">
          <el-tag :type="storeTarget?.configured ? 'success' : 'info'">
            {{ storeTarget?.configured ? '已配置' : '未配置' }}
          </el-tag>
          <span style="margin-left: 12px; color: #909399">{{ storeTarget?.masked }}</span>
        </el-form-item>
        <el-form-item label="新密钥值" required>
          <el-input
            v-model="storeForm.value"
            type="password"
            show-password
            placeholder="输入新密钥值（不会回显）"
          />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="storeForm.description" placeholder="可选描述" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="storeDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="confirmStore">确认更新</el-button>
      </template>
    </el-dialog>

    <!-- 验证密钥对话框 -->
    <el-dialog v-model="verifyDialogVisible" title="验证密钥" width="500">
      <el-alert
        type="info"
        :closable="false"
        style="margin-bottom: 16px"
        title="输入待验证的密钥值，系统会与已存储的密钥比对，仅返回是否匹配，不返回原值"
      />
      <el-form :model="verifyForm" label-width="100px">
        <el-form-item label="密钥键">
          <el-input :value="verifyTarget?.key" disabled />
        </el-form-item>
        <el-form-item label="密钥值" required>
          <el-input
            v-model="verifyForm.value"
            type="password"
            show-password
            placeholder="输入待验证的密钥值"
          />
        </el-form-item>
        <el-form-item v-if="verifyResult !== null" label="验证结果">
          <el-tag :type="verifyResult ? 'success' : 'danger'">
            {{ verifyResult ? '匹配' : '不匹配' }}
          </el-tag>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="verifyDialogVisible = false">关闭</el-button>
        <el-button type="primary" :loading="submitting" @click="confirmVerify">验证</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { ElMessage } from 'element-plus'
import { Refresh } from '@element-plus/icons-vue'
import { secretApi } from '../api'

interface SecretView {
  key: string
  sensitive: boolean
  masked: string
  configured: boolean
  source: string
  updatedAt: string
}

const secrets = ref<SecretView[]>([])
const loading = ref(false)
const submitting = ref(false)

const storeDialogVisible = ref(false)
const storeTarget = ref<SecretView | null>(null)
const storeForm = ref({ value: '', description: '' })

const verifyDialogVisible = ref(false)
const verifyTarget = ref<SecretView | null>(null)
const verifyForm = ref({ value: '' })
const verifyResult = ref<boolean | null>(null)

async function loadSecrets() {
  loading.value = true
  try {
    const res = await secretApi.list()
    secrets.value = (res as any).data || []
  } catch (e: any) {
    ElMessage.error('加载密钥列表失败：' + (e?.message || ''))
  } finally {
    loading.value = false
  }
}

function openStoreDialog(row: SecretView) {
  storeTarget.value = row
  storeForm.value = { value: '', description: '' }
  storeDialogVisible.value = true
}

async function confirmStore() {
  if (!storeTarget.value) return
  if (!storeForm.value.value) {
    ElMessage.warning('请输入新密钥值')
    return
  }
  submitting.value = true
  try {
    await secretApi.store(storeTarget.value.key, storeForm.value.value, storeForm.value.description)
    ElMessage.success('密钥已更新（出于安全考虑，不回显原值）')
    storeDialogVisible.value = false
    await loadSecrets()
  } catch (e: any) {
    ElMessage.error('更新失败：' + (e?.message || ''))
  } finally {
    submitting.value = false
  }
}

function openVerifyDialog(row: SecretView) {
  verifyTarget.value = row
  verifyForm.value = { value: '' }
  verifyResult.value = null
  verifyDialogVisible.value = true
}

async function confirmVerify() {
  if (!verifyTarget.value) return
  if (!verifyForm.value.value) {
    ElMessage.warning('请输入待验证的密钥值')
    return
  }
  submitting.value = true
  try {
    const res = await secretApi.verify(verifyTarget.value.key, verifyForm.value.value)
    verifyResult.value = (res as any).data?.matches === true
  } catch (e: any) {
    ElMessage.error('验证失败：' + (e?.message || ''))
  } finally {
    submitting.value = false
  }
}

function getSourceType(source: string) {
  if (source === 'tenant') return 'success'
  if (source === 'global') return 'warning'
  return 'info'
}

function formatTime(t: string) {
  if (!t) return '-'
  return t.replace('T', ' ').substring(0, 19)
}

onMounted(() => {
  loadSecrets()
})
</script>

<style scoped>
.secret-vault-page {
  padding: 20px;
}
.card-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
</style>
