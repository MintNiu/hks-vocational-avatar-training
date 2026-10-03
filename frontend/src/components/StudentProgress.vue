<script setup>
import { computed, onMounted, ref } from 'vue'

const emit = defineEmits(['back-to-practice'])
const API_PREFIX = '/api/v1'
const loading = ref(true)
const errorMessage = ref('')
const history = ref([])
const selectedReport = ref(null)
const reportLoading = ref(false)

const completedItems = computed(() => history.value.filter(item => item.status === 'COMPLETED'))
const scoredItems = computed(() => completedItems.value.filter(item => item.totalScore !== null && item.totalScore !== undefined))
const averageScore = computed(() => {
  if (!scoredItems.value.length) return '--'
  const total = scoredItems.value.reduce((sum, item) => sum + Number(item.totalScore), 0)
  return (total / scoredItems.value.length).toFixed(2)
})

async function request(path) {
  const response = await fetch(API_PREFIX + path)
  const payload = await response.json()
  if (!response.ok || !payload.success) {
    throw new Error(payload.message || '请求失败，请稍后重试')
  }
  return payload.data
}

async function loadHistory() {
  loading.value = true
  errorMessage.value = ''
  try {
    const result = await request('/users/1/training-history')
    history.value = result.items || []
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    loading.value = false
  }
}

async function viewReport(item) {
  if (!item.totalScore) return
  reportLoading.value = true
  errorMessage.value = ''
  try {
    selectedReport.value = await request('/training-sessions/' + item.sessionId + '/report')
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    reportLoading.value = false
  }
}

function formatDate(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit'
  })
}

onMounted(loadHistory)
</script>

<template>
  <div class="progress-page roadshow-page">
    <header class="teacher-topbar">
      <div>
        <div class="breadcrumb">学习中心 <span>/</span> 我的档案</div>
        <h1>我的学习档案</h1>
      </div>
      <div class="top-actions">
        <span class="status-pill"><b></b>持续成长中</span>
        <button class="outline-button" @click="emit('back-to-practice')">返回学员实训</button>
      </div>
    </header>

    <div v-if="loading" class="teacher-loading">
      <span class="loader"></span>
      正在加载学习档案…
    </div>

    <template v-else>
      <section class="teacher-content">
        <div v-if="errorMessage" class="error-text">{{ errorMessage }}</div>

        <div class="metric-grid">
          <div class="metric-card">
            <span>累计实训</span>
            <strong>{{ history.length }}</strong>
            <small>每一次练习都会被记录</small>
          </div>
          <div class="metric-card green">
            <span>已完成</span>
            <strong>{{ completedItems.length }}</strong>
            <small>企业实训已生成报告</small>
          </div>
          <div class="metric-card purple">
            <span>平均得分</span>
            <strong>{{ averageScore }}</strong>
            <small>仅统计企业实训评分</small>
          </div>
          <div class="metric-card orange">
            <span>最近训练</span>
            <strong>{{ history.length ? formatDate(history[0].startedAt).slice(0, 5) : '--' }}</strong>
            <small>继续保持练习节奏</small>
          </div>
        </div>

        <section class="teacher-panel progress-history-panel">
          <div class="teacher-panel-heading">
            <div>
              <span class="eyebrow">TRAINING HISTORY</span>
              <h2>实训记录</h2>
            </div>
            <button class="text-button" @click="loadHistory">刷新</button>
          </div>
          <div v-if="history.length" class="session-table-wrap">
            <table class="session-table">
              <thead>
                <tr><th>训练场景</th><th>岗位方向</th><th>状态</th><th>得分</th><th>时间</th><th></th></tr>
              </thead>
              <tbody>
                <tr v-for="item in history" :key="item.sessionId">
                  <td><strong>{{ item.scenarioName }}</strong></td>
                  <td>{{ item.jobRole }}</td>
                  <td><span class="table-status" :class="item.status === 'COMPLETED' ? 'done' : 'active'">{{ item.status === 'COMPLETED' ? '已完成' : '进行中' }}</span></td>
                  <td><b class="table-score">{{ item.totalScore ?? (item.scenarioName === '幼儿陪伴聊天' ? '仅记录' : '--') }}</b></td>
                  <td class="table-date">{{ formatDate(item.startedAt) }}</td>
                  <td><button class="report-button" :disabled="!item.totalScore || reportLoading" @click="viewReport(item)">{{ reportLoading ? '加载中' : '查看报告' }}</button></td>
                </tr>
              </tbody>
            </table>
          </div>
          <div v-else class="teacher-empty">完成一次实训后，这里会生成你的学习记录。</div>
        </section>

        <section v-if="selectedReport" class="teacher-panel report-detail-panel">
          <div class="teacher-panel-heading">
            <div>
              <span class="eyebrow">REPORT DETAIL</span>
              <h2>能力报告</h2>
            </div>
            <button class="text-button" @click="selectedReport = null">收起</button>
          </div>
          <div class="report-detail-grid">
            <div><span>需求理解</span><strong>{{ selectedReport.requirementUnderstanding }}</strong></div>
            <div><span>沟通表达</span><strong>{{ selectedReport.communication }}</strong></div>
            <div><span>服务态度</span><strong>{{ selectedReport.serviceAttitude }}</strong></div>
            <div><span>成交能力</span><strong>{{ selectedReport.conversionAbility }}</strong></div>
          </div>
          <ul class="report-feedback-list">
            <li v-for="(item, index) in selectedReport.feedback" :key="index">{{ item }}</li>
          </ul>
        </section>
      </section>
    </template>
  </div>
</template>
