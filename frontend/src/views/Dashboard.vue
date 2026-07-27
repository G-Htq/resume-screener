<template>
  <div class="dashboard">
    <h2>仪表盘</h2>
    
    <!-- 统计卡片 -->
    <el-row :gutter="20" class="stat-cards">
      <el-col :xs="24" :sm="12" :md="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" style="background: #409eff">
            <el-icon size="28"><Document /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.totalResumes || 0 }}</div>
            <div class="stat-label">简历总数</div>
          </div>
        </el-card>
      </el-col>
      
      <el-col :xs="24" :sm="12" :md="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" style="background: #67c23a">
            <el-icon size="28"><CircleCheck /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.parsedResumes || 0 }}</div>
            <div class="stat-label">已解析</div>
          </div>
        </el-card>
      </el-col>
      
      <el-col :xs="24" :sm="12" :md="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" style="background: #e6a23c">
            <el-icon size="28"><Search /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.totalScreenings || 0 }}</div>
            <div class="stat-label">筛选次数</div>
          </div>
        </el-card>
      </el-col>
      
      <el-col :xs="24" :sm="12" :md="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" style="background: #f56c6c">
            <el-icon size="28"><Star /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ stats.strongRecommend || 0 }}</div>
            <div class="stat-label">强烈推荐</div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- M19: 平均关键词匹配度卡片 -->
    <el-row :gutter="20" style="margin-top: 20px">
      <el-col :xs="24" :sm="12" :md="8">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-icon" style="background: #909399">
            <el-icon size="28"><Aim /></el-icon>
          </div>
          <div class="stat-info">
            <div class="stat-value">{{ formatPercent(stats.avgKeywordScore) }}</div>
            <div class="stat-label">平均关键词匹配度</div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 推荐分布 -->
    <el-row :gutter="20" style="margin-top: 20px">
      <el-col :span="12">
        <el-card>
          <template #header>
            <span>推荐等级分布</span>
          </template>
          <div class="recommend-stats">
            <div class="recommend-item">
              <span class="label">强烈推荐</span>
              <el-progress :percentage="getPercent('strongRecommend')" color="#f56c6c" />
            </div>
            <div class="recommend-item">
              <span class="label">推荐</span>
              <el-progress :percentage="getPercent('recommend')" color="#e6a23c" />
            </div>
            <div class="recommend-item">
              <span class="label">待定</span>
              <el-progress :percentage="getPercent('pending')" color="#409eff" />
            </div>
            <div class="recommend-item">
              <span class="label">不推荐</span>
              <el-progress :percentage="getPercent('notRecommend')" color="#909399" />
            </div>
          </div>
        </el-card>
      </el-col>
      
      <el-col :span="12">
        <el-card>
          <template #header>
            <span>快捷操作</span>
          </template>
          <div class="quick-actions">
            <el-button type="primary" size="large" @click="$router.push('/resumes')">
              <el-icon><Upload /></el-icon>
              上传简历
            </el-button>
            <el-button type="success" size="large" @click="$router.push('/screening')">
              <el-icon><Search /></el-icon>
              开始筛选
            </el-button>
            <el-button type="warning" size="large" @click="$router.push('/jobs')">
              <el-icon><Briefcase /></el-icon>
              管理岗位
            </el-button>
          </div>
        </el-card>
      </el-col>
    </el-row>
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { screeningApi } from '../api'
import { Document, CircleCheck, Search, Star, Upload, Briefcase, Aim } from '@element-plus/icons-vue'

const stats = ref<any>({})

async function loadStats() {
  try {
    stats.value = await screeningApi.getStats()
  } catch (e) {
    // ignore
  }
}

function getPercent(key: string): number {
  const total = stats.value.totalScreenings || 1
  return Math.round((stats.value[key] || 0) / total * 100)
}

// M19: 将关键词匹配度数值格式化为百分比显示
function formatPercent(value: any): string {
  if (value == null || isNaN(value)) return '0%'
  return Math.round(Number(value)) + '%'
}

onMounted(() => {
  loadStats()
})
</script>

<style scoped>
.dashboard h2 {
  margin-bottom: 20px;
  color: #303133;
}

.stat-cards {
  margin-bottom: 20px;
}

.stat-card {
  display: flex;
  align-items: center;
  padding: 20px;
}

.stat-card :deep(.el-card__body) {
  display: flex;
  align-items: center;
  width: 100%;
}

.stat-icon {
  width: 56px;
  height: 56px;
  border-radius: 12px;
  display: flex;
  align-items: center;
  justify-content: center;
  color: #fff;
  margin-right: 16px;
}

.stat-info {
  flex: 1;
}

.stat-value {
  font-size: 28px;
  font-weight: bold;
  color: #303133;
}

.stat-label {
  font-size: 14px;
  color: #909399;
  margin-top: 4px;
}

.recommend-stats {
  padding: 10px 0;
}

.recommend-item {
  margin-bottom: 16px;
}

.recommend-item .label {
  display: block;
  margin-bottom: 8px;
  color: #606266;
}

.quick-actions {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 20px 0;
}

.quick-actions .el-button {
  width: 100%;
}
</style>