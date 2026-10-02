<script setup>
import { computed, onMounted, ref, watch } from 'vue'

const API_PREFIX = '/api/v1'
const props = defineProps({
  /** all 展示班级管理；report 聚焦家长报告，但仍保留幼儿选择器。 */
  focus: { type: String, default: 'all' }
})
const classes = ref([])
const children = ref([])
const selectedClassId = ref(null)
const selectedChildId = ref(null)
const chatRecords = ref([])
const reports = ref([])
const loading = ref(false)
const loadingDetail = ref(false)
const savingClass = ref(false)
const savingChild = ref(false)
const errorMessage = ref('')
const detailError = ref('')
const classForm = ref({ name: '', teacherName: '', description: '' })
const childForm = ref({ name: '', guardianId: '', guardianName: '' })
const guardianId = ref('')

const selectedClass = computed(() => classes.value.find(item => item.id === selectedClassId.value) || null)
const selectedChild = computed(() => children.value.find(item => item.id === selectedChildId.value) || null)

function persistSelectedChild() {
  if (selectedChildId.value) localStorage.setItem('hks-selected-child-id', String(selectedChildId.value))
  else localStorage.removeItem('hks-selected-child-id')
}

async function request(path, options = {}) {
  const response = await fetch(API_PREFIX + path, {
    headers: { 'Content-Type': 'application/json', ...(options.headers || {}) },
    ...options
  })
  const raw = await response.text()
  let payload = {}
  try {
    payload = raw ? JSON.parse(raw) : {}
  } catch {
    throw new Error('幼教管理服务返回了无法识别的数据')
  }
  if (!response.ok || !payload.success) throw new Error(payload.message || '请求失败，请稍后重试')
  return payload.data
}

function listData(data) {
  if (Array.isArray(data)) return data
  return data?.items || data?.records || []
}

async function loadClasses(preferredId = null) {
  loading.value = true
  errorMessage.value = ''
  try {
    classes.value = listData(await request('/classes'))
    const nextId = preferredId || selectedClassId.value
    selectedClassId.value = classes.value.some(item => item.id === nextId)
      ? nextId
      : classes.value[0]?.id || null
  } catch (error) {
    errorMessage.value = error.message
    classes.value = []
    selectedClassId.value = null
  } finally {
    loading.value = false
  }
}

async function loadChildren() {
  children.value = []
  selectedChildId.value = null
  chatRecords.value = []
  reports.value = []
  detailError.value = ''
  if (!selectedClassId.value) return
  try {
    children.value = listData(await request(`/classes/${selectedClassId.value}/children`))
    selectedChildId.value = children.value[0]?.id || null
  } catch (error) {
    detailError.value = error.message
  }
}

async function loadChildDetail(childId = selectedChildId.value) {
  chatRecords.value = []
  reports.value = []
  detailError.value = ''
  if (!childId) return
  loadingDetail.value = true
  try {
    const query = guardianId.value.trim() ? `?guardianId=${encodeURIComponent(guardianId.value.trim())}` : ''
    const [chatData, reportData] = await Promise.all([
      request(`/children/${childId}/chat-records`),
      request(`/children/${childId}/reports${query}`)
    ])
    chatRecords.value = listData(chatData)
    reports.value = listData(reportData)
  } catch (error) {
    detailError.value = error.message
  } finally {
    loadingDetail.value = false
  }
}

async function saveClass() {
  if (!classForm.value.name.trim()) {
    errorMessage.value = '请先填写班级名称'
    return
  }
  savingClass.value = true
  errorMessage.value = ''
  try {
    const created = await request('/classes', {
      method: 'POST',
      body: JSON.stringify({
        name: classForm.value.name.trim(),
        teacherName: classForm.value.teacherName.trim(),
        description: classForm.value.description.trim()
      })
    })
    classForm.value = { name: '', teacherName: '', description: '' }
    await loadClasses(created?.id)
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    savingClass.value = false
  }
}

async function saveChild() {
  if (!selectedClassId.value) {
    errorMessage.value = '请先选择班级'
    return
  }
  if (!childForm.value.name.trim()) {
    errorMessage.value = '请先填写幼儿姓名'
    return
  }
  savingChild.value = true
  errorMessage.value = ''
  try {
    await request(`/classes/${selectedClassId.value}/children`, {
      method: 'POST',
      body: JSON.stringify({
        name: childForm.value.name.trim(),
        guardianId: childForm.value.guardianId.trim() ? Number(childForm.value.guardianId) : null,
        guardianName: childForm.value.guardianName.trim()
      })
    })
    childForm.value = { name: '', guardianId: '', guardianName: '' }
    await loadChildren()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    savingChild.value = false
  }
}

function formatDate(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

function speakerLabel(value) {
  return value === 'AVATAR' ? '数字人' : value === 'TEACHER' ? '老师' : '幼儿'
}

watch(selectedClassId, loadChildren)
watch(selectedChildId, value => {
  persistSelectedChild()
  loadChildDetail(value)
})

onMounted(loadClasses)
</script>

<template>
  <section class="teacher-panel child-learning-workbench">
    <div class="teacher-panel-heading">
      <div>
        <span class="eyebrow">EARLY LEARNING</span>
        <h2>{{ props.focus === 'report' ? '家长查看报告' : '幼儿教学管理' }}</h2>
      </div>
      <span class="child-workbench-badge">演示扩展 · 无权限校验</span>
    </div>

    <div v-if="errorMessage" class="child-workbench-error">{{ errorMessage }}</div>

    <div v-if="props.focus !== 'report'" class="child-workbench-grid">
      <div class="child-workbench-column">
        <div class="child-subheading"><strong>班级列表</strong><span>{{ classes.length }} 个班级</span></div>
        <div v-if="loading" class="child-workbench-empty">正在加载班级...</div>
        <div v-else-if="!classes.length" class="child-workbench-empty">还没有班级，请在下方创建第一个班级。</div>
        <div v-else class="child-class-list">
          <button v-for="item in classes" :key="item.id" type="button" class="child-class-item" :class="{ active: item.id === selectedClassId }" @click="selectedClassId = item.id">
            <span class="child-class-icon">{{ item.name.slice(0, 1) }}</span>
            <span><strong>{{ item.name }}</strong><small>{{ item.teacherName || '未填写教师' }}</small></span>
            <b>›</b>
          </button>
        </div>
        <div class="child-inline-form">
          <input v-model="classForm.name" placeholder="新班级名称" maxlength="80" />
          <input v-model="classForm.teacherName" placeholder="授课老师（可选）" maxlength="80" />
          <button type="button" class="add-scenario-button" :disabled="savingClass" @click="saveClass">{{ savingClass ? '创建中...' : '新建班级' }}</button>
        </div>
      </div>

      <div class="child-workbench-column">
        <div class="child-subheading"><strong>{{ selectedClass?.name || '班级幼儿' }}</strong><span>{{ children.length }} 位幼儿</span></div>
        <div v-if="!selectedClassId" class="child-workbench-empty">选择班级后查看幼儿档案。</div>
        <div v-else-if="!children.length" class="child-workbench-empty">该班级还没有幼儿，请在下方添加。</div>
        <div v-else class="child-profile-list">
          <button v-for="item in children" :key="item.id" type="button" class="child-profile-item" :class="{ active: item.id === selectedChildId }" @click="selectedChildId = item.id">
            <span class="child-profile-avatar">{{ item.name.slice(0, 1) }}</span>
            <span><strong>{{ item.name }}</strong><small>{{ item.guardianName || '家长信息待补充' }}</small></span>
            <b>查看</b>
          </button>
        </div>
        <div class="child-inline-form child-inline-form-three">
          <input v-model="childForm.name" placeholder="幼儿姓名" maxlength="40" :disabled="!selectedClassId" />
          <input v-model="childForm.guardianName" placeholder="家长姓名（可选）" maxlength="40" :disabled="!selectedClassId" />
          <input v-model="childForm.guardianId" placeholder="家长编号（可选）" inputmode="numeric" :disabled="!selectedClassId" />
          <button type="button" class="add-scenario-button" :disabled="savingChild || !selectedClassId" @click="saveChild">{{ savingChild ? '添加中...' : '添加幼儿' }}</button>
        </div>
      </div>
    </div>

    <div class="child-detail-toolbar">
      <div><span class="eyebrow">CHILD PROFILE</span><strong>{{ selectedChild?.name || '请选择幼儿' }}</strong></div>
      <template v-if="props.focus === 'report'">
        <label>班级
          <select v-model="selectedClassId">
            <option v-for="item in classes" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </label>
        <label>幼儿
          <select v-model="selectedChildId" :disabled="!children.length">
            <option v-for="item in children" :key="item.id" :value="item.id">{{ item.name }}</option>
          </select>
        </label>
      </template>
      <label>家长编号 <input v-model="guardianId" placeholder="可选，用于报告关联校验" @keyup.enter="loadChildDetail" /></label>
      <button type="button" class="text-button" :disabled="!selectedChildId || loadingDetail" @click="loadChildDetail">刷新详情</button>
    </div>
    <div v-if="detailError" class="child-workbench-error">{{ detailError }}</div>
    <div v-if="loadingDetail" class="child-workbench-empty">正在读取聊天记录和家长报告...</div>
    <div v-else class="child-detail-grid">
      <div class="child-detail-card">
        <div class="child-subheading"><strong>幼儿聊天记录</strong><span>{{ chatRecords.length }} 条</span></div>
        <div v-if="!chatRecords.length" class="child-workbench-empty">暂无聊天记录。</div>
        <div v-else class="child-chat-list">
          <div v-for="(record, index) in chatRecords.slice(-8).reverse()" :key="record.messageId || index" class="child-chat-item">
            <span class="child-chat-speaker">{{ speakerLabel(record.speaker) }}</span>
            <p>{{ record.content }}</p>
            <time>{{ formatDate(record.createdAt) }}</time>
          </div>
        </div>
      </div>
      <div class="child-detail-card">
        <div class="child-subheading"><strong>家长查看报告</strong><span>{{ reports.length }} 份</span></div>
        <div v-if="!reports.length" class="child-workbench-empty">完成一次幼儿实训后，报告会出现在这里。</div>
        <div v-else class="child-report-list">
          <article v-for="(report, index) in reports" :key="`${report.sessionId || index}-${report.createdAt || ''}`" class="child-report-item">
            <div><strong>{{ report.scenarioName || '幼儿互动课堂' }}</strong><time>{{ formatDate(report.createdAt) }}</time></div>
            <b>{{ report.totalScore ?? '--' }}<small>分</small></b>
            <p>{{ (report.feedback || []).slice(0, 2).join('；') || '暂无教练建议' }}</p>
          </article>
        </div>
      </div>
    </div>
  </section>
</template>
