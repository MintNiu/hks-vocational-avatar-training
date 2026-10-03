<script setup>
import { onMounted, ref } from 'vue'
import ChildLearningWorkbench from './ChildLearningWorkbench.vue'

const emit = defineEmits(['back-to-practice'])
const API_PREFIX = '/api/v1'
const loading = ref(true)
const errorMessage = ref('')
const dashboard = ref(null)
const scenarios = ref([])
const updatingScenarioId = ref(null)
const editorVisible = ref(false)
const editingScenarioId = ref(null)
const savingScenario = ref(false)
const editorForm = ref({ name: '', jobRole: '', objective: '', avatarName: '' })

async function request(path, options = {}) {
  const response = await fetch(API_PREFIX + path, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options
  })
  const payload = await response.json()
  if (!response.ok || !payload.success) {
    throw new Error(payload.message || '请求失败，请稍后重试')
  }
  return payload.data
}

async function loadWorkspace() {
  loading.value = true
  errorMessage.value = ''
  try {
    const [dashboardData, scenarioData] = await Promise.all([
      request('/teacher/dashboard'),
      request('/teacher/scenarios')
    ])
    dashboard.value = dashboardData
    scenarios.value = scenarioData
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    loading.value = false
  }
}

async function toggleScenario(scenario) {
  updatingScenarioId.value = scenario.id
  errorMessage.value = ''
  try {
    await request('/teacher/scenarios/' + scenario.id + '/enabled', {
      method: 'PATCH',
      body: JSON.stringify({ enabled: !scenario.enabled })
    })
    scenario.enabled = !scenario.enabled
    if (dashboard.value) {
      dashboard.value.activeScenarios += scenario.enabled ? 1 : -1
    }
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    updatingScenarioId.value = null
  }
}

function openCreateEditor() {
  editingScenarioId.value = null
  editorForm.value = { name: '', jobRole: '', objective: '', avatarName: '' }
  editorVisible.value = true
}

function openEditEditor(scenario) {
  editingScenarioId.value = scenario.id
  editorForm.value = {
    name: scenario.name,
    jobRole: scenario.jobRole,
    objective: scenario.objective,
    avatarName: scenario.avatarName
  }
  editorVisible.value = true
}

function closeEditor() {
  if (!savingScenario.value) editorVisible.value = false
}

async function saveScenario() {
  if (!editorForm.value.name.trim() || !editorForm.value.jobRole.trim() || !editorForm.value.objective.trim() || !editorForm.value.avatarName.trim()) {
    errorMessage.value = '请完整填写场景名称、岗位方向、训练目标和数字人名称。'
    return
  }
  savingScenario.value = true
  errorMessage.value = ''
  try {
    const path = editingScenarioId.value
      ? '/teacher/scenarios/' + editingScenarioId.value
      : '/teacher/scenarios'
    await request(path, {
      method: editingScenarioId.value ? 'PUT' : 'POST',
      body: JSON.stringify(editorForm.value)
    })
    editorVisible.value = false
    await loadWorkspace()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    savingScenario.value = false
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

onMounted(loadWorkspace)
</script>

<template>
  <div class="teacher-page roadshow-page">
    <header class="teacher-topbar">
      <div>
        <div class="breadcrumb">教师中心 <span>/</span> 训练工作台</div>
        <h1>训练工作台</h1>
      </div>
      <div class="top-actions">
        <span class="status-pill"><b></b>数据实时同步</span>
        <button class="outline-button" @click="emit('back-to-practice')">返回学员实训</button>
      </div>
    </header>

    <div v-if="loading" class="teacher-loading">
      <span class="loader"></span>
      正在加载训练数据…
    </div>

    <template v-else>
      <section class="teacher-content">
        <div v-if="errorMessage" class="error-text">{{ errorMessage }}</div>

        <div v-if="dashboard" class="metric-grid">
          <div class="metric-card">
            <span>累计实训</span>
            <strong>{{ dashboard.totalSessions }}</strong>
            <small>全部学员会话</small>
          </div>
          <div class="metric-card green">
            <span>完成实训</span>
            <strong>{{ dashboard.completedSessions }}</strong>
            <small>已生成评估报告</small>
          </div>
          <div class="metric-card purple">
            <span>平均得分</span>
            <strong>{{ dashboard.averageScore }}</strong>
            <small>基于已完成报告</small>
          </div>
          <div class="metric-card orange">
            <span>启用场景</span>
            <strong>{{ dashboard.activeScenarios }}</strong>
            <small>学员可直接使用</small>
          </div>
        </div>

        <div class="teacher-grid">
          <section class="teacher-panel recent-panel">
            <div class="teacher-panel-heading">
              <div>
                <span class="eyebrow">RECENT TRAINING</span>
                <h2>近期实训</h2>
              </div>
              <button class="text-button" @click="loadWorkspace">刷新</button>
            </div>
            <div v-if="dashboard && dashboard.recentSessions.length" class="session-table-wrap">
              <table class="session-table">
                <thead>
                  <tr><th>学员</th><th>训练场景</th><th>状态</th><th>得分</th><th>开始时间</th></tr>
                </thead>
                <tbody>
                  <tr v-for="item in dashboard.recentSessions" :key="item.sessionId">
                    <td><strong>{{ item.learnerName }}</strong></td>
                    <td>{{ item.scenarioName }}</td>
                    <td><span class="table-status" :class="item.status === 'COMPLETED' ? 'done' : 'active'">{{ item.status === 'COMPLETED' ? '已完成' : '进行中' }}</span></td>
                    <td><b class="table-score">{{ item.totalScore ?? (item.scenarioName === '幼儿陪伴聊天' ? '仅记录' : '--') }}</b></td>
                    <td class="table-date">{{ formatDate(item.startedAt) }}</td>
                  </tr>
                </tbody>
              </table>
            </div>
            <div v-else class="teacher-empty">还没有实训记录，完成一次练习后这里会显示数据。</div>
          </section>

          <section class="teacher-panel scenario-panel">
            <div class="teacher-panel-heading">
              <div>
                <span class="eyebrow">SCENARIO CATALOG</span>
                <h2>场景目录</h2>
              </div>
              <div class="catalog-actions">
                <span class="catalog-count">{{ scenarios.length }} 个</span>
                <button class="add-scenario-button" @click="openCreateEditor">新建场景</button>
              </div>
            </div>
            <div class="scenario-list">
              <div v-for="scenario in scenarios" :key="scenario.id" class="scenario-item">
                <div class="scenario-item-icon">{{ scenario.avatarName }}</div>
                <div class="scenario-item-copy">
                  <strong>{{ scenario.name }}</strong>
                  <span>{{ scenario.jobRole }}</span>
                </div>
                <button class="edit-scenario-button" @click="openEditEditor(scenario)">编辑</button>
                <button
                  class="switch"
                  :class="{ on: scenario.enabled }"
                  :disabled="updatingScenarioId === scenario.id"
                  :aria-label="scenario.enabled ? '停用场景' : '启用场景'"
                  @click="toggleScenario(scenario)"
                ><i></i></button>
              </div>
            </div>
          </section>
        </div>
        <ChildLearningWorkbench />
      </section>
    </template>

    <div v-if="editorVisible" class="editor-overlay" @click.self="closeEditor">
      <section class="scenario-editor">
        <div class="editor-heading">
          <div>
            <span class="eyebrow">SCENARIO EDITOR</span>
            <h2>{{ editingScenarioId ? '编辑训练场景' : '新建训练场景' }}</h2>
          </div>
          <button class="editor-close" @click="closeEditor">×</button>
        </div>
        <div class="editor-form">
          <label>场景名称<input v-model="editorForm.name" maxlength="120" placeholder="例如：高价值客户接待" /></label>
          <label>岗位方向<input v-model="editorForm.jobRole" maxlength="80" placeholder="例如：门店店长" /></label>
          <label>数字人名称<input v-model="editorForm.avatarName" maxlength="80" placeholder="例如：小禾" /></label>
          <label>训练目标<textarea v-model="editorForm.objective" maxlength="1000" placeholder="描述学员需要完成的关键训练目标"></textarea></label>
        </div>
        <div class="editor-actions">
          <button class="outline-button" :disabled="savingScenario" @click="closeEditor">取消</button>
          <button class="send-button" :disabled="savingScenario" @click="saveScenario">{{ savingScenario ? '保存中…' : '保存场景' }}</button>
        </div>
      </section>
    </div>
  </div>
</template>
