<script setup>
import { onMounted, ref } from 'vue'

const emit = defineEmits(['back-to-practice'])
const API_PREFIX = '/api/v1'
const loading = ref(true)
const busy = ref(false)
const errorMessage = ref('')
const scenarios = ref([])
const overview = ref(null)
const asset = ref(null)
const distribution = ref(null)
const settlement = ref(null)
const form = ref({
  scenarioId: null,
  name: '',
  locale: 'zh-CN',
  channel: 'COURSE',
  deliveryMode: 'OFFLINE_CENTER'
})
const distributionForm = ref({ creatorName: '示范达人矩阵', channel: 'MCN', commissionRate: 10 })
const grossAmount = ref(100)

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
    const [overviewData, scenarioData] = await Promise.all([
      request('/ecosystem/overview'),
      request('/training-scenarios')
    ])
    overview.value = overviewData
    scenarios.value = scenarioData.items || []
    if (!form.value.scenarioId && scenarios.value.length) form.value.scenarioId = scenarios.value[0].id
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    loading.value = false
  }
}

async function generateAsset() {
  if (!form.value.scenarioId || busy.value) return
  busy.value = true
  errorMessage.value = ''
  distribution.value = null
  settlement.value = null
  try {
    asset.value = await request('/ecosystem/assets', {
      method: 'POST',
      body: JSON.stringify(form.value)
    })
    await loadWorkspace()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    busy.value = false
  }
}

async function registerCopyright() {
  if (!asset.value || busy.value) return
  busy.value = true
  errorMessage.value = ''
  try {
    asset.value = await request('/ecosystem/assets/' + asset.value.id + '/copyright', { method: 'PATCH' })
    await loadWorkspace()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    busy.value = false
  }
}

async function createDistribution() {
  if (!asset.value || busy.value) return
  busy.value = true
  errorMessage.value = ''
  try {
    distribution.value = await request('/ecosystem/assets/' + asset.value.id + '/distribution-links', {
      method: 'POST',
      body: JSON.stringify(distributionForm.value)
    })
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    busy.value = false
  }
}

async function settle() {
  if (!distribution.value || busy.value) return
  busy.value = true
  errorMessage.value = ''
  try {
    settlement.value = await request('/ecosystem/distribution-links/' + distribution.value.id + '/settlements', {
      method: 'POST',
      body: JSON.stringify({ grossAmount: Number(grossAmount.value) })
    })
    await loadWorkspace()
  } catch (error) {
    errorMessage.value = error.message
  } finally {
    busy.value = false
  }
}

function formatDate(value) {
  if (!value) return '--'
  return new Date(value).toLocaleString('zh-CN', { month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit' })
}

async function copyText(value) {
  try {
    await navigator.clipboard.writeText(value)
  } catch {
    errorMessage.value = '当前浏览器不允许自动复制，请手动选择内容。'
  }
}

onMounted(loadWorkspace)
</script>

<template>
  <div class="ecosystem-page roadshow-page">
    <header class="teacher-topbar">
      <div>
        <div class="breadcrumb">生态中心 <span>/</span> P6 能力工作台</div>
        <h1>内容生态工作台</h1>
      </div>
      <div class="top-actions">
        <span class="status-pill"><b></b>六项标准可演示</span>
        <button class="outline-button" @click="emit('back-to-practice')">返回学员实训</button>
      </div>
    </header>

    <div v-if="loading" class="teacher-loading"><span class="loader"></span>正在加载生态数据…</div>
    <template v-else>
      <section class="teacher-content ecosystem-content">
        <div v-if="errorMessage" class="error-text">{{ errorMessage }}</div>

        <div class="metric-grid">
          <div class="metric-card"><span>数字人内容资产</span><strong>{{ overview?.contentAssetCount || 0 }}</strong><small>自动讲解与售卖脚本</small></div>
          <div class="metric-card green"><span>已完成版权确权</span><strong>{{ overview?.registeredCopyrightCount || 0 }}</strong><small>哈希存证可追溯</small></div>
          <div class="metric-card purple"><span>MCN 分发链接</span><strong>{{ overview?.distributionLinkCount || 0 }}</strong><small>达人矩阵可复制</small></div>
          <div class="metric-card orange"><span>已结算达人权益</span><strong>¥{{ overview?.settledCreatorAmount || '0.00' }}</strong><small>演示结算台账</small></div>
        </div>

        <div class="ecosystem-grid">
          <section class="teacher-panel">
            <div class="teacher-panel-heading">
              <div><span class="eyebrow">CONTENT FACTORY</span><h2>生成数字人讲解内容</h2></div>
              <span class="ecosystem-badge">01 自动讲解 / 售卖</span>
            </div>
            <div class="ecosystem-form">
              <label>训练场景<select v-model="form.scenarioId"><option v-for="item in scenarios" :key="item.id" :value="item.id">{{ item.name }}</option></select></label>
              <label>内容名称<input v-model="form.name" maxlength="160" placeholder="留空则按场景自动命名" /></label>
              <label>传播语言<select v-model="form.locale"><option value="zh-CN">中文（简体）</option><option value="en-US">English</option><option value="ja-JP">日本語</option><option value="es-ES">Español</option></select></label>
              <label>传播渠道<select v-model="form.channel"><option value="COURSE">AI 课程</option><option value="SHORT_VIDEO">短视频</option><option value="LIVE_COMMERCE">直播带货</option></select></label>
              <label>交付场景<select v-model="form.deliveryMode"><option value="OFFLINE_CENTER">线下教培网点</option><option value="ONLINE">线上学习</option><option value="MCN_MATRIX">MCN 达人矩阵</option></select></label>
            </div>
            <button class="send-button ecosystem-primary" :disabled="busy || !form.scenarioId" @click="generateAsset">{{ busy ? 'AI 生成中…' : '生成讲解脚本' }} <span>→</span></button>
            <p class="ecosystem-tip">生成后可一键确权、创建达人分发码，并登记平台权益结算。</p>
          </section>

          <section class="teacher-panel asset-preview-panel">
            <div class="teacher-panel-heading">
              <div><span class="eyebrow">ASSET LIFECYCLE</span><h2>资产流转</h2></div>
              <span v-if="asset" class="asset-status" :class="asset.copyrightStatus === 'REGISTERED' ? 'registered' : ''">{{ asset.copyrightStatus === 'REGISTERED' ? '已确权' : '待确权' }}</span>
            </div>
            <div v-if="asset" class="asset-preview">
              <div class="asset-title"><strong>{{ asset.name }}</strong><span>{{ asset.locale }} · {{ asset.channel }} · {{ asset.deliveryMode }}</span></div>
              <p>{{ asset.scriptText }}</p>
              <div class="hash-line"><span>SHA-256</span><code>{{ asset.contentHash }}</code><button class="text-button" @click="copyText(asset.contentHash)">复制</button></div>
              <div class="asset-actions">
                <button class="outline-button" :disabled="busy || asset.copyrightStatus === 'REGISTERED'" @click="registerCopyright">{{ asset.copyrightStatus === 'REGISTERED' ? '已完成一键确权' : '一键版权确权' }}</button>
                <span v-if="asset.copyrightTxId" class="tx-text">{{ asset.copyrightTxId }}</span>
              </div>
            </div>
            <div v-else class="teacher-empty">选择场景并生成一段脚本，开始演示内容资产闭环。</div>
          </section>
        </div>

        <div class="ecosystem-grid bottom-grid">
          <section class="teacher-panel">
            <div class="teacher-panel-heading"><div><span class="eyebrow">MCN DISTRIBUTION</span><h2>达人矩阵分发</h2></div><span class="ecosystem-badge">02 复制即用</span></div>
            <div v-if="!asset || asset.copyrightStatus !== 'REGISTERED'" class="ecosystem-disabled">完成内容生成和版权确权后，才可创建分发链接。</div>
            <template v-else>
              <div class="ecosystem-form compact-form"><label>达人/账号<input v-model="distributionForm.creatorName" maxlength="80" /></label><label>佣金比例<input v-model.number="distributionForm.commissionRate" type="number" min="0" max="100" step="0.5" /></label></div>
              <button class="send-button ecosystem-primary" :disabled="busy" @click="createDistribution">创建 MCN 分发码</button>
              <div v-if="distribution" class="distribution-result"><span>分发码</span><code>{{ distribution.distributionCode }}</code><button class="text-button" @click="copyText(distribution.distributionCode)">复制</button></div>
            </template>
          </section>

          <section class="teacher-panel">
            <div class="teacher-panel-heading"><div><span class="eyebrow">RIGHTS SETTLEMENT</span><h2>平台权益结算</h2></div><span class="ecosystem-badge">03 可审计</span></div>
            <div v-if="!distribution" class="ecosystem-disabled">创建 MCN 分发码后，可登记一笔演示订单进行结算。</div>
            <template v-else>
              <label class="settlement-input">订单金额<input v-model.number="grossAmount" type="number" min="0.01" step="0.01" /></label>
              <button class="send-button ecosystem-primary" :disabled="busy" @click="settle">登记订单并结算</button>
              <div v-if="settlement" class="settlement-result"><span>达人到账 ¥{{ settlement.creatorAmount }}</span><span>平台权益 {{ settlement.platformPoints }} 积分</span><b>READY</b></div>
            </template>
          </section>
        </div>

        <section class="teacher-panel ecosystem-evidence-panel">
          <div class="teacher-panel-heading"><div><span class="eyebrow">P6 ACCEPTANCE EVIDENCE</span><h2>六项通用标准验收</h2></div></div>
          <div class="standard-grid">
            <div><b>01</b><strong>数字人自动讲解售卖</strong><span>AI 生成可口播脚本，适配课程、短视频和直播。</span></div>
            <div><b>02</b><strong>线下教培网点</strong><span>内容资产标记交付场景，可现场启动实训。</span></div>
            <div><b>03</b><strong>MCN 达人矩阵分销</strong><span>一键生成达人分发码和佣金比例。</span></div>
            <div><b>04</b><strong>版权一键确权</strong><span>内容哈希生成可追溯模拟链上交易号。</span></div>
            <div><b>05</b><strong>平台权益结算</strong><span>按分发佣金登记达人金额和平台积分。</span></div>
            <div><b>06</b><strong>多语言全球传播</strong><span>支持中文、英语、日语和西班牙语脚本生成。</span></div>
          </div>
        </section>

        <section class="teacher-panel recent-assets-panel">
          <div class="teacher-panel-heading"><div><span class="eyebrow">RECENT ASSETS</span><h2>最近内容资产</h2></div><button class="text-button" @click="loadWorkspace">刷新</button></div>
          <div v-if="overview?.recentAssets?.length" class="session-table-wrap"><table class="session-table"><thead><tr><th>内容名称</th><th>语言</th><th>渠道</th><th>确权状态</th><th>创建时间</th></tr></thead><tbody><tr v-for="item in overview.recentAssets" :key="item.id"><td><strong>{{ item.name }}</strong></td><td>{{ item.locale }}</td><td>{{ item.channel }}</td><td><span class="asset-status" :class="item.copyrightStatus === 'REGISTERED' ? 'registered' : ''">{{ item.copyrightStatus === 'REGISTERED' ? '已确权' : '待确权' }}</span></td><td class="table-date">{{ formatDate(item.createdAt) }}</td></tr></tbody></table></div>
          <div v-else class="teacher-empty">还没有内容资产。</div>
        </section>
      </section>
    </template>
  </div>
</template>
