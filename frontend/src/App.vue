<script setup>
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import TeacherDashboard from './components/TeacherDashboard.vue'
import StudentProgress from './components/StudentProgress.vue'
import EcosystemWorkspace from './components/EcosystemWorkspace.vue'
import ChildLearningPage from './components/ChildLearningPage.vue'
import ParentReportPage from './components/ParentReportPage.vue'
import DigitalHumanAvatar from './components/DigitalHumanAvatar.vue'
import TeacherMotionCapture from './components/TeacherMotionCapture.vue'

const API_PREFIX = '/api/v1'
const fallbackScenario = {
  id: 1,
  title: '顾客投诉处理',
  role: '零售导购 / 客服',
  objective: '识别顾客核心诉求，完成解释、安抚和解决方案推荐',
  avatarName: '小安'
}
const scenarios = ref([])
const selectedScenarioId = ref(null)
const scenario = computed(() => {
  const selected = scenarios.value.find(item => item.id === selectedScenarioId.value)
  if (!selected) return fallbackScenario
  return {
    id: selected.id,
    title: selected.name,
    role: selected.jobRole,
    objective: selected.objective,
    avatarName: selected.avatarName
  }
})
const sessionId = ref(null)
const messages = ref([])
const input = ref('')
const loading = ref(false)
const booting = ref(true)
const evaluating = ref(false)
const errorMessage = ref('')
const serviceRetrying = ref(false)
const sessionStartFailed = ref(false)
const sessionScenarioId = ref(null)
// 错误提示独立于会话状态；自动收起不会让失败的会话看起来已恢复。
const ERROR_TOAST_DURATION = 7000
let errorToastTimer = null
let errorToastRemaining = ERROR_TOAST_DURATION
let errorToastStartedAt = 0
const errorToastPauseReasons = new Set()

function clearErrorToastTimer() {
  window.clearTimeout(errorToastTimer)
  errorToastTimer = null
}

function dismissErrorToast() {
  clearErrorToastTimer()
  errorMessage.value = ''
}

function resumeErrorToast(reason) {
  errorToastPauseReasons.delete(reason)
  if (!errorMessage.value || errorToastPauseReasons.size || errorToastTimer) return
  errorToastStartedAt = Date.now()
  errorToastTimer = window.setTimeout(dismissErrorToast, errorToastRemaining)
}

function pauseErrorToast(reason) {
  if (errorToastTimer) errorToastRemaining = Math.max(0, errorToastRemaining - (Date.now() - errorToastStartedAt))
  clearErrorToastTimer()
  errorToastPauseReasons.add(reason)
}

function onErrorToastFocusOut(event) {
  if (!event.currentTarget.contains(event.relatedTarget)) resumeErrorToast('focus')
}

watch(errorMessage, message => {
  clearErrorToastTimer()
  errorToastPauseReasons.clear()
  errorToastRemaining = ERROR_TOAST_DURATION
  if (message) resumeErrorToast()
})
const report = ref(null)
const chatPanel = ref(null)
const composerElement = ref(null)
const composerHeight = ref(150)
const activeView = ref('practice')
// 两个业务入口共用数字人组件，但只展示各自的场景目录。
const practiceScenarioId = ref(null)
const visibleScenarios = computed(() => scenarios.value.filter(item => activeView.value === 'remote' ? item.id === 5 : item.id !== 5))
const sessionBusy = computed(() => booting.value || loading.value || evaluating.value || ttsLoading.value || avatarSpeaking.value)
const workspaceTitle = computed(() => activeView.value === 'remote' ? '数字人远程教学' : '学员实训')
const inputType = ref('TEXT')
const listening = ref(false)
const speechRecognition = ref(null)
const voiceElapsed = ref(0)
const voiceTimer = ref(null)
const manualVoiceStop = ref(false)
const speechVoices = ref([])
const selectedVoiceName = ref(localStorage.getItem('hks-preferred-voice') || '')
const ttsVoices = ref([])
const selectedTtsVoiceId = ref(localStorage.getItem('hks-tts-voice') || '')
const ttsLoading = ref(false)
const ttsStatus = ref('')
const ttsAudio = ref(null)
const ttsAudioUrl = ref('')
const ttsNeedsPlay = ref(false)
// MiniMax 音频通过本地 Web Audio 分析能量，驱动三种数字人的口型。
const mouthLevel = ref(0)
let audioContext = null
let audioAnalyser = null
let audioSource = null
let mouthMeterFrame = null
const avatarSpeaking = ref(false)
let finishTtsPlayback = null
// 数字人实时状态由语音、AI 请求和真实音频事件驱动。
const avatarPhase = ref('idle')
const avatarPhaseText = computed(() => ({
  booting: '正在准备数字人',
  listening: '正在听你说',
  thinking: '正在理解回答',
  responding: '数字人正在回复',
  preparing: '正在准备播报',
  speaking: '正在播报',
  waitingPlay: '等待点击播放',
  error: '播报暂时不可用',
  idle: '等待你的回答'
}[avatarPhase.value] || '等待你的回答'))
// 幼儿场景只保留两种明确互动角色：AI 动作或老师介入。
const childInteractionMode = ref('AI')
const motionState = ref('idle')
const teacherPose = ref([])
// 幼儿课堂只记录动作异常，独立于企业实训的面部扣分事件。
const teacherMotionEvents = ref([])
let teacherSpeechQueue = Promise.resolve()
let teacherSpeechSessionToken = 0
const motionStateText = computed(() => ({
  idle: '未开启动作互动',
  requesting: '正在接入老师摄像头',
  loading: '正在加载本地姿态识别',
  ready: '老师动作已映射',
  noPerson: '请让老师全身进入画面',
  'no-body': '请让老师全身进入画面',
  tracking: '老师动作已映射',
  unavailable: '本机姿态识别不可用，已降级',
  unsupported: '本机不支持姿态识别，已降级',
  denied: '摄像头未授权',
  error: '动作识别暂不可用'
}[motionState.value] || '动作互动状态未知'))
const facialEvents = ref([])
const cameraState = ref('idle')
const cameraMonitorEnabled = ref(false)
const savedAvatarMode = localStorage.getItem('hks-avatar-mode') || '2D'
const avatarMode = ref(['2D', '3D', 'REAL'].includes(savedAvatarMode) ? savedAvatarMode : '2D')
const VOICE_MAX_SECONDS = 60
const voiceOptions = computed(() => {
  const chineseVoices = speechVoices.value.filter(voice => /^zh/i.test(voice.lang) || /中文|普通话|mandarin|ting-ting|xiaoxiao/i.test(voice.name))
  return chineseVoices.length ? chineseVoices : speechVoices.value
})

const isActive = computed(() => Boolean(sessionId.value) && !report.value)
const progressLabel = computed(() => booting.value ? '正在准备'
  : !sessionId.value ? '等待连接'
  : report.value
  ? (isChildScenario.value ? '本次课堂已完成' : '本次实训已完成')
  : (isChildScenario.value ? '课堂进行中' : '实训进行中'))
const faceMonitoringActive = computed(() => cameraMonitorEnabled.value
  && isActive.value
  && (listening.value || input.value.trim().length > 0))
const faceMonitoringStatus = computed(() => {
  if (!cameraMonitorEnabled.value) return '未开启'
  if (cameraState.value === 'requesting') return '正在接入'
  if (cameraState.value === 'denied') return '等待授权'
  if (cameraState.value === 'unsupported') return '视频可用 / 识别不可用'
  return faceMonitoringActive.value ? '本地分析中' : '等待回答'
})
const isChildScenario = computed(() => scenario.value.id === 5)
const teacherInterventionActive = computed(() => isChildScenario.value && childInteractionMode.value === 'TEACHER')

function waitForRetry(delayMs) {
  return new Promise(resolve => window.setTimeout(resolve, delayMs))
}

// 统一处理后端返回，避免把接口细节散落在页面逻辑中。读请求允许短时重试，
// 创建会话等写请求不自动重放，避免网络抖动造成重复会话。
async function request(path, options = {}) {
  const method = String(options.method || 'GET').toUpperCase()
  const attempts = method === 'GET' ? 3 : 1
  for (let attempt = 0; attempt < attempts; attempt += 1) {
    let response
    try {
      response = await fetch(API_PREFIX + path, {
        ...options,
        headers: { 'Content-Type': 'application/json', ...(options.headers || {}) }
      })
    } catch (error) {
      // 只重试读取时的网络失败；写操作与业务错误均不得自动重放。
      if (error instanceof TypeError && attempt < attempts - 1) {
        await waitForRetry(260 * (attempt + 1))
        continue
      }
      throw new Error('实训服务暂时无法连接，请稍后重试')
    }
    if ([502, 503, 504].includes(response.status) && attempt < attempts - 1) {
      await waitForRetry(260 * (attempt + 1))
      continue
    }
    let payload
    try {
      payload = await response.json()
    } catch {
      throw new Error('实训服务暂时不可用，请稍后重试')
    }
    if (!response.ok || !payload.success) {
      throw new Error(payload.message || (response.status >= 500
        ? '实训服务暂时不可用，请稍后重试'
        : '请求未完成，请稍后重试'))
    }
    return payload.data
  }
}

// 拉取教师端启用的场景目录，学员端只展示允许使用的场景。
async function loadScenarios() {
  const result = await request('/training-scenarios')
  scenarios.value = result.items || []
  if (!selectedScenarioId.value) {
    selectedScenarioId.value = scenarios.value.find(item => item.id !== 5)?.id || null
  }
}

// 拉取服务端暴露的 MiniMax 系统音色，前端不直接保存或使用 API 密钥。
async function loadTtsVoices() {
  try {
    const result = await request('/tts/voices')
    ttsVoices.value = result.items || []
    const configuredVoice = ttsVoices.value.find(item => item.voiceId === selectedTtsVoiceId.value)
    if (!configuredVoice && ttsVoices.value.length) {
      selectedTtsVoiceId.value = ttsVoices.value[0].voiceId
      persistTtsVoice()
    }
  } catch {
    // 未启用 real-ai 时保留浏览器语音作为演示兜底，不阻断学员进入实训。
    ttsVoices.value = []
  }
}

// 创建新的实训会话并清空页面状态。
async function startSession() {
  if (loading.value || evaluating.value || ttsLoading.value || avatarSpeaking.value) return
  booting.value = true
  teacherSpeechSessionToken += 1
  const sessionToken = teacherSpeechSessionToken
  stopVoiceInput()
  releaseTtsAudio()
  window.speechSynthesis?.cancel()
  ttsNeedsPlay.value = false
  ttsStatus.value = ''
  avatarPhase.value = 'booting'
  errorMessage.value = ''
  if (scenario.value.id !== 5) childInteractionMode.value = 'AI'
  try {
    if (!selectedScenarioId.value) await loadScenarios()
    // 场景失效时停止创建，不能用兜底场景偷偷跨到另一条业务线。
    const selectedScenario = visibleScenarios.value.find(item => item.id === selectedScenarioId.value)
    if (!selectedScenario) throw new Error(`当前服务未启用${workspaceTitle.value}场景，请先在教师工作台启用。`)
    const currentScenario = scenario.value
    if (currentScenario.id !== 5) practiceScenarioId.value = currentScenario.id
    // 幼儿场景与企业学员真人监看职责隔离，切换场景时立即关闭并释放监看窗口。
    if (currentScenario.id === 5) cameraMonitorEnabled.value = false
    const selectedChildId = currentScenario.id === 5
      ? Number(localStorage.getItem('hks-selected-child-id')) || null
      : null
    const session = await request('/training-sessions', {
      method: 'POST',
      body: JSON.stringify({
        userId: 1,
        scenarioId: currentScenario.id,
        ...(selectedChildId ? { childId: selectedChildId } : {})
      })
    })
    if (sessionToken !== teacherSpeechSessionToken) return
    sessionId.value = session.id
    sessionScenarioId.value = currentScenario.id
    sessionStartFailed.value = false
    input.value = ''
    report.value = null
    messages.value = []
    facialEvents.value = []
    teacherPose.value = []
    teacherMotionEvents.value = []
    motionState.value = 'idle'
    messages.value.push({
      speaker: 'AVATAR',
      content: avatarGreeting(currentScenario)
    })
  } catch (error) {
    if (sessionToken === teacherSpeechSessionToken) {
      errorMessage.value = error.message
      sessionStartFailed.value = !sessionId.value
      // 重开或切换失败时仍保留原会话及输入，避免用户内容随重试丢失。
      if (sessionId.value && sessionScenarioId.value) {
        selectedScenarioId.value = sessionScenarioId.value
        activeView.value = sessionScenarioId.value === 5 ? 'remote' : 'practice'
      }
    }
  } finally {
    if (sessionToken === teacherSpeechSessionToken) {
      booting.value = false
      avatarPhase.value = 'idle'
    }
  }
}

// 发送学员回答，随后把真实数字人回复追加到对话中。
async function sendMessage() {
  const content = input.value.trim()
  if (!content || !sessionId.value || sessionBusy.value || report.value) return
  const sessionToken = teacherSpeechSessionToken
  if (listening.value) stopVoiceInput()
  input.value = ''
  errorMessage.value = ''
  messages.value.push({ speaker: 'USER', content })
  avatarPhase.value = 'thinking'
  loading.value = true
  await scrollToBottom()
  try {
    const message = await request('/training-sessions/' + sessionId.value + '/messages', {
      method: 'POST',
      body: JSON.stringify({ content, inputType: inputType.value })
    })
    if (sessionToken !== teacherSpeechSessionToken) return
    messages.value.push({
      speaker: message.speaker,
      content: message.content
    })
    avatarPhase.value = 'responding'
    await speak(message.content)
  } catch (error) {
    if (sessionToken === teacherSpeechSessionToken) {
      errorMessage.value = error.message
      avatarPhase.value = 'error'
    }
  } finally {
    if (sessionToken === teacherSpeechSessionToken) {
      loading.value = false
      inputType.value = 'TEXT'
      await scrollToBottom()
    }
  }
}

// 清理语音计时器，确保结束录音后按钮状态和时间显示立即复位。
function clearVoiceTimer() {
  if (voiceTimer.value) {
    window.clearInterval(voiceTimer.value)
    voiceTimer.value = null
  }
}

// 明确结束语音输入：用户点击按钮或达到 60 秒上限时调用。
function stopVoiceInput() {
  manualVoiceStop.value = true
  speechRecognition.value?.stop()
  listening.value = false
  clearVoiceTimer()
  if (!loading.value && avatarPhase.value === 'listening') avatarPhase.value = 'idle'
}

function preferredVoice() {
  return voiceOptions.value.find(voice => voice.name === selectedVoiceName.value)
    || voiceOptions.value.find(voice => /晓晓|小嫒|ting-ting|普通话|mandarin|xiaoxiao/i.test(voice.name))
    || voiceOptions.value[0]
}

function loadSpeechVoices() {
  speechVoices.value = window.speechSynthesis?.getVoices?.() || []
  const preferred = preferredVoice()
  if (!selectedVoiceName.value && preferred) {
    selectedVoiceName.value = preferred.name
    localStorage.setItem('hks-preferred-voice', preferred.name)
  }
}

function persistVoice() {
  localStorage.setItem('hks-preferred-voice', selectedVoiceName.value)
}

function persistTtsVoice() {
  localStorage.setItem('hks-tts-voice', selectedTtsVoiceId.value)
}

// 不同业务场景使用不同的开场白，幼儿聊天场景保持轻量、开放和有安全边界。
function avatarGreeting(currentScenario) {
  if (currentScenario.id === 5) {
    return `你好，我是${currentScenario.avatarName}。今天我们聊聊你喜欢的动物、玩具和故事，你可以慢慢告诉我你的想法。`
  }
  return `你好，我是${currentScenario.avatarName}。今天我们练习${currentScenario.title}，请先听清楚顾客的诉求，再给出解决方案。`
}

// 记住路演时选中的数字人形态，刷新页面后仍保持当前展示方式。
function setAvatarMode(mode) {
  avatarMode.value = mode
  localStorage.setItem('hks-avatar-mode', mode)
}

// 统一所有菜单和“返回实训”入口，防止只改菜单高亮却仍沿用幼儿会话。
// 已在当前业务会话时保留聊天记录，重复点击入口不会创建多余会话。
async function openSessionView(view) {
  if (sessionBusy.value) return
  try {
    if (!scenarios.value.length) await loadScenarios()
    const targetScenario = view === 'remote'
      ? scenarios.value.find(item => item.id === 5)
      : scenarios.value.find(item => item.id === practiceScenarioId.value && item.id !== 5)
        || scenarios.value.find(item => item.id !== 5)
    activeView.value = view
    if (!targetScenario) {
      sessionStartFailed.value = !sessionId.value
      errorMessage.value = `当前服务未启用${workspaceTitle.value}场景，请先在教师工作台启用。`
      return
    }
    if (selectedScenarioId.value === targetScenario.id && sessionId.value) return
    selectedScenarioId.value = targetScenario.id
    await startSession()
  } catch (error) {
    errorMessage.value = error.message
  }
}

function openPractice() {
  return openSessionView('practice')
}

function openRemoteTeaching() {
  return openSessionView('remote')
}

// 学员真人监看是独立窗口，点击后才申请摄像头权限。
function toggleCameraMonitor() {
  if (isChildScenario.value) return
  cameraMonitorEnabled.value = !cameraMonitorEnabled.value
}

// 只保存可解释的本地监测事件，不上传摄像头视频或原始帧。
function recordFacialEvent(event) {
  if (!isActive.value || report.value || !event?.eventType) return
  facialEvents.value.push({
    eventType: event.eventType,
    label: event.label,
    // 幼儿场景只记录异常行为，前端也不展示扣分，避免和企业实训规则混淆。
    penalty: isChildScenario.value ? 0 : Number(event.penalty || 0),
    occurredAt: event.occurredAt || new Date().toISOString()
  })
}

function updateCameraState(state) {
  cameraState.value = state
}

// 使用浏览器 Web Speech API 将语音转换为文本。持续监听直到用户再次点击按钮，最长 60 秒。
function toggleVoiceInput() {
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!Recognition) {
    errorMessage.value = '当前浏览器不支持语音输入，请使用 Chrome 或 Edge。'
    return
  }
  if (listening.value) {
    stopVoiceInput()
    return
  }
  errorMessage.value = ''
  manualVoiceStop.value = false
  voiceElapsed.value = 0
  const recognition = new Recognition()
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = true
  recognition.maxAlternatives = 1
  recognition.onstart = () => {
    listening.value = true
    avatarPhase.value = 'listening'
  }
  recognition.onresult = event => {
    let finalTranscript = ''
    let interimTranscript = ''
    for (let index = event.resultIndex; index < event.results.length; index += 1) {
      const transcript = event.results[index]?.[0]?.transcript || ''
      if (event.results[index].isFinal) finalTranscript += transcript
      else interimTranscript += transcript
    }
    const transcript = (finalTranscript + interimTranscript).trim()
    if (transcript) {
      input.value = transcript
      inputType.value = 'VOICE'
    }
  }
  recognition.onerror = event => {
    errorMessage.value = event.error === 'not-allowed'
      ? '浏览器未授权麦克风，请允许当前页面使用麦克风后重试。'
      : '语音识别失败，请重试或改用文字输入。'
    stopVoiceInput()
  }
  recognition.onend = () => {
    if (listening.value && !manualVoiceStop.value) {
      window.setTimeout(() => {
        if (listening.value && !manualVoiceStop.value) recognition.start()
      }, 120)
      return
    }
    listening.value = false
    clearVoiceTimer()
    if (!loading.value && avatarPhase.value === 'listening') avatarPhase.value = 'idle'
  }
  speechRecognition.value = recognition
  recognition.start()
  voiceTimer.value = window.setInterval(() => {
    voiceElapsed.value += 1
    if (voiceElapsed.value >= VOICE_MAX_SECONDS) stopVoiceInput()
  }, 1000)
}

// 完成实训并展示四项能力评分。
async function finishSession() {
  if (!sessionId.value || sessionBusy.value || report.value) return
  const sessionToken = teacherSpeechSessionToken
  evaluating.value = true
  errorMessage.value = ''
  try {
    const result = await request('/training-sessions/' + sessionId.value + '/evaluate', {
      method: 'POST',
      body: JSON.stringify({ monitoringEvents: facialEvents.value })
    })
    if (sessionToken === teacherSpeechSessionToken) report.value = result
  } catch (error) {
    if (sessionToken === teacherSpeechSessionToken) errorMessage.value = error.message
  } finally {
    if (sessionToken === teacherSpeechSessionToken) evaluating.value = false
  }
}

// 释放上一次 MiniMax 音频 URL，避免连续对话造成浏览器对象 URL 泄漏。
function releaseTtsAudio() {
  stopMouthMeter()
  finishTtsPlayback?.()
  finishTtsPlayback = null
  avatarSpeaking.value = false
  if (ttsAudio.value) {
    ttsAudio.value.pause()
    ttsAudio.value.onended = null
    ttsAudio.value.onplaying = null
    ttsAudio.value.onerror = null
    ttsAudio.value = null
  }
  if (ttsAudioUrl.value) {
    URL.revokeObjectURL(ttsAudioUrl.value)
    ttsAudioUrl.value = ''
  }
}

/**
 * 停止当前音频能量采样并释放 MediaElement 连接。
 * 音频只在浏览器本地分析，后端不会接收原始音频或频谱数据。
 */
function stopMouthMeter() {
  if (mouthMeterFrame) {
    window.cancelAnimationFrame(mouthMeterFrame)
    mouthMeterFrame = null
  }
  audioSource?.disconnect()
  audioAnalyser?.disconnect()
  audioSource = null
  audioAnalyser = null
  mouthLevel.value = 0
}

/**
 * 用 RMS 音量计算 0~1 的口型强度，供 2D、VRM 和真人模式共用。
 * 每段音频只创建一个 MediaElementSource，避免重复连接同一个元素。
 */
function startMouthMeter(audio) {
  stopMouthMeter()
  try {
    const AudioContextClass = window.AudioContext || window.webkitAudioContext
    if (!AudioContextClass) return
    audioContext ||= new AudioContextClass()
    audioContext.resume?.()
    audioAnalyser = audioContext.createAnalyser()
    audioAnalyser.fftSize = 256
    audioSource = audioContext.createMediaElementSource(audio)
    audioSource.connect(audioAnalyser)
    audioAnalyser.connect(audioContext.destination)
    const samples = new Uint8Array(audioAnalyser.fftSize)
    const sample = () => {
      if (!audioAnalyser) return
      audioAnalyser.getByteTimeDomainData(samples)
      let squared = 0
      for (const value of samples) {
        const normalized = (value - 128) / 128
        squared += normalized * normalized
      }
      const rms = Math.sqrt(squared / samples.length)
      mouthLevel.value = Math.min(1, Math.max(0, rms * 3.6))
      mouthMeterFrame = window.requestAnimationFrame(sample)
    }
    sample()
  } catch {
    // 某些浏览器禁用 Web Audio 时仍保留数字人的节奏口型动画。
    stopMouthMeter()
  }
}

function speakWithBrowser(content) {
  stopMouthMeter()
  if (!window.speechSynthesis) {
    avatarSpeaking.value = false
    avatarPhase.value = 'error'
    return Promise.resolve()
  }
  window.speechSynthesis.cancel()
  avatarPhase.value = 'preparing'
  return new Promise(resolve => {
    const utterance = new SpeechSynthesisUtterance(content)
    const voice = preferredVoice()
    utterance.lang = voice?.lang || 'zh-CN'
    utterance.voice = voice || null
    utterance.rate = 0.98
    utterance.pitch = 1.02
    utterance.volume = 0.95
    utterance.onstart = () => {
      avatarSpeaking.value = true
      avatarPhase.value = 'speaking'
    }
    utterance.onend = () => {
      avatarSpeaking.value = false
      avatarPhase.value = 'idle'
      resolve()
    }
    utterance.onerror = () => {
      avatarSpeaking.value = false
      avatarPhase.value = 'error'
      resolve()
    }
    window.speechSynthesis.speak(utterance)
  })
}

// 通过后端调用 MiniMax TTS，浏览器只接收音频二进制，不接触供应商密钥。
async function speak(content) {
  if (!content) return
  if (!selectedTtsVoiceId.value || !ttsVoices.value.length) {
    return speakWithBrowser(content)
  }
  if (window.speechSynthesis) window.speechSynthesis.cancel()
  ttsLoading.value = true
  avatarPhase.value = 'preparing'
  ttsStatus.value = ''
  ttsNeedsPlay.value = false
  try {
    const response = await fetch(API_PREFIX + '/tts/synthesize', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        text: content,
        locale: 'zh-CN',
        voiceId: selectedTtsVoiceId.value
      })
    })
    if (!response.ok) throw new Error('MiniMax TTS 请求失败')
    const blob = await response.blob()
    if (!blob.size) throw new Error('MiniMax TTS 返回空音频')
    releaseTtsAudio()
    ttsAudioUrl.value = URL.createObjectURL(blob)
    const audio = new Audio(ttsAudioUrl.value)
    ttsAudio.value = audio
    startMouthMeter(audio)
    let playbackResolver
    const playbackDone = new Promise(resolve => { playbackResolver = resolve })
    const cleanAudio = () => {
      stopMouthMeter()
      avatarSpeaking.value = false
      ttsNeedsPlay.value = false
      if (ttsAudioUrl.value) {
        URL.revokeObjectURL(ttsAudioUrl.value)
        ttsAudioUrl.value = ''
      }
      if (finishTtsPlayback === playbackResolver) finishTtsPlayback = null
      // 只有 onended/onerror 或下一段音频替换时才结束当前播报 promise。
      playbackResolver?.()
    }
    // Keep a resolver that releaseTtsAudio can invoke when a new response replaces it.
    finishTtsPlayback = playbackResolver
    audio.onplaying = () => {
      avatarSpeaking.value = true
      avatarPhase.value = 'speaking'
    }
    audio.onended = cleanAudio
    audio.onerror = () => {
      avatarPhase.value = 'error'
      cleanAudio()
    }
    try {
      await audio.play()
      await playbackDone
      if (avatarPhase.value !== 'error') avatarPhase.value = 'idle'
    } catch {
      // 部分浏览器会阻止异步网络请求后的自动播放，保留显式播放按钮。
      avatarSpeaking.value = false
      ttsNeedsPlay.value = true
      avatarPhase.value = 'waitingPlay'
      ttsStatus.value = '语音已生成，点击“播放语音”开始播放'
    }
  } catch {
    // TTS 服务短暂不可用时仍可完成实训，回退为用户设备的中文语音。
    ttsStatus.value = 'MiniMax TTS 暂不可用，已切换浏览器语音'
    await speakWithBrowser(content)
  } finally {
    ttsLoading.value = false
  }
}

async function playLatestTts() {
  if (!ttsAudio.value) return
  try {
    audioContext?.resume?.()
    avatarPhase.value = 'preparing'
    await ttsAudio.value.play()
    ttsNeedsPlay.value = false
    ttsStatus.value = ''
    avatarPhase.value = 'speaking'
  } catch {
    avatarSpeaking.value = false
    avatarPhase.value = 'error'
    ttsStatus.value = '浏览器仍未允许播放，请检查页面音频权限'
  }
}

// 幼儿场景只允许两种明确角色，切换到老师介入后才申请动作摄像头权限。
function setChildInteractionMode(mode) {
  if (!isChildScenario.value) return
  childInteractionMode.value = mode === 'TEACHER' ? 'TEACHER' : 'AI'
  if (childInteractionMode.value === 'AI') {
    motionState.value = 'idle'
    teacherPose.value = []
  }
}

function updateMotionState(state) {
  motionState.value = state
}

function updateTeacherPose(pose) {
  teacherPose.value = Array.isArray(pose) ? pose : []
  if (teacherPose.value.length) motionState.value = 'tracking'
}

function updateTeacherCameraState(state) {
  motionState.value = state === 'ready' ? (teacherPose.value.length ? 'tracking' : 'ready') : state
}

function updateTeacherSpeechState(state) {
  if (!teacherInterventionActive.value) return
  if (state === 'listening') avatarPhase.value = 'listening'
  if (state === 'idle' && !avatarSpeaking.value && !ttsLoading.value) avatarPhase.value = 'idle'
}

function handleTeacherMotionEvent(event) {
  if (event?.eventType) {
    teacherMotionEvents.value.push({
      eventType: event.eventType,
      label: event.label || '课堂动作异常已记录',
      occurredAt: event.occurredAt || new Date().toISOString()
    })
    // 页面只保留最近 20 条事件，避免长时间授课导致内存持续增长。
    if (teacherMotionEvents.value.length > 20) teacherMotionEvents.value.shift()
  }
  if (event?.eventType === 'POSE_UNAVAILABLE') motionState.value = 'unavailable'
  if (event?.eventType === 'BODY_NOT_DETECTED') motionState.value = 'no-body'
}

// 老师介入时不再请求企业训练 LLM：老师话术先转写，再由 MiniMax TTS
// 用数字人的声音播报，保证“老师窗口”和“数字人窗口”职责清晰。
async function handleTeacherSpeech(text) {
  if (!teacherInterventionActive.value || !text?.trim() || loading.value || !isActive.value) return
  const content = text.trim()
  const sessionToken = teacherSpeechSessionToken
  teacherSpeechQueue = teacherSpeechQueue
    .catch(() => {})
    .then(async () => {
      if (sessionToken !== teacherSpeechSessionToken || !teacherInterventionActive.value || !isActive.value) return
      messages.value.push({ speaker: 'TEACHER', content })
      avatarPhase.value = 'preparing'
      await scrollToBottom()
      await speak(content)
      await scrollToBottom()
    })
  await teacherSpeechQueue
}

function formatVoiceElapsed() {
  const minutes = String(Math.floor(voiceElapsed.value / 60)).padStart(2, '0')
  const seconds = String(voiceElapsed.value % 60).padStart(2, '0')
  return `${minutes}:${seconds}`
}

// 让学员在正式对话前试听当前选中的播报音色，减少依赖一次完整实训来判断音色。
function previewVoice() {
  speak(`你好，我是${scenario.value.avatarName}。这是当前数字人播报音色的试听。`)
}

async function scrollToBottom() {
  await nextTick()
  const rows = chatPanel.value?.querySelectorAll('.message-row')
  const latest = rows?.[rows.length - 1]
  latest?.scrollIntoView({ behavior: 'smooth', block: 'nearest' })
}

// 悬浮输入框的高度会因窄屏换行、试听按钮和语音状态变化，实时同步给 sticky 偏移量。
let composerResizeObserver = null
function observeComposerHeight() {
  composerResizeObserver?.disconnect()
  composerResizeObserver = null
  if (!composerElement.value || typeof ResizeObserver === 'undefined') return
  composerResizeObserver = new ResizeObserver(([entry]) => {
    const borderBox = Array.isArray(entry.borderBoxSize) ? entry.borderBoxSize[0] : entry.borderBoxSize
    composerHeight.value = Math.ceil(borderBox?.blockSize || entry.contentRect.height)
  })
  composerResizeObserver.observe(composerElement.value)
}

async function bootPractice() {
  try {
    await Promise.all([loadScenarios(), loadTtsVoices()])
    await startSession()
  } catch (error) {
    errorMessage.value = error.message
    sessionStartFailed.value = true
    booting.value = false
  }
}

// 此入口只负责未创建成功的会话，消息/评分错误由原操作恢复，不能新建会话。
async function retryService() {
  if (serviceRetrying.value || sessionId.value || !sessionStartFailed.value || sessionBusy.value) return
  serviceRetrying.value = true
  try {
    await startSession()
  } finally {
    serviceRetrying.value = false
  }
}

onMounted(bootPractice)
onMounted(() => {
  loadSpeechVoices()
  if (window.speechSynthesis) window.speechSynthesis.onvoiceschanged = loadSpeechVoices
})
onMounted(observeComposerHeight)
watch(activeView, async () => {
  await nextTick()
  observeComposerHeight()
})
onUnmounted(() => {
  clearErrorToastTimer()
  stopVoiceInput()
  releaseTtsAudio()
  composerResizeObserver?.disconnect()
  if (window.speechSynthesis) window.speechSynthesis.onvoiceschanged = null
})
</script>

<template>
  <a class="skip-link" href="#main-content">跳到主要内容</a>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="brand">
        <div class="brand-mark">训</div>
        <div>
          <strong>职训镜</strong>
          <span>职业数字人实训</span>
        </div>
      </div>

      <div class="sidebar-context"><i></i><span>演示现场</span><b>LIVE</b></div>
      <div class="nav-label">核心训练</div>
      <button class="workspace-nav" :class="{ active: activeView === 'practice' }" @click="openPractice" :disabled="sessionBusy">
        <span class="nav-icon">练</span>
        <span><strong>学员实训</strong><small>进入数字人对话</small></span>
      </button>
      <button class="workspace-nav" :class="{ active: activeView === 'remote' }" @click="openRemoteTeaching" :disabled="sessionBusy">
        <span class="nav-icon remote">远</span>
        <span><strong>数字人远程教学</strong><small>AI 动作 / 老师介入</small></span>
      </button>
      <div class="nav-label nav-label-secondary">教学协同</div>
      <button class="workspace-nav" :class="{ active: activeView === 'child-learning' }" @click="activeView = 'child-learning'">
        <span class="nav-icon child">幼</span>
        <span><strong>幼儿教学管理</strong><small>班级与幼儿记录</small></span>
      </button>
      <button class="workspace-nav" :class="{ active: activeView === 'parent-report' }" @click="activeView = 'parent-report'">
        <span class="nav-icon parent">报</span>
        <span><strong>家长查看报告</strong><small>聊天摘要与成长报告</small></span>
      </button>
      <div class="nav-label nav-label-secondary">数据与扩展</div>
      <button class="workspace-nav" :class="{ active: activeView === 'teacher' }" @click="activeView = 'teacher'">
        <span class="nav-icon teacher">管</span>
        <span><strong>教师工作台</strong><small>查看训练数据</small></span>
      </button>
      <button class="workspace-nav" :class="{ active: activeView === 'progress' }" @click="activeView = 'progress'">
        <span class="nav-icon progress">档</span>
        <span><strong>我的学习档案</strong><small>回看训练报告</small></span>
      </button>
      <button class="workspace-nav" :class="{ active: activeView === 'ecosystem' }" @click="activeView = 'ecosystem'">
        <span class="nav-icon ecosystem">链</span>
        <span><strong>生态工作台</strong><small>演示扩展 · 内容分发</small></span>
      </button>

      <div v-if="activeView === 'practice' || activeView === 'remote'" class="nav-label course-label">当前课程</div>
      <div v-if="activeView === 'practice' || activeView === 'remote'" class="course-card active">
        <div class="course-icon">导</div>
        <div>
          <strong>{{ scenario.title }}</strong>
          <span>{{ scenario.role }}</span>
        </div>
        <i>进行中</i>
      </div>

      <div class="nav-label">今日进度</div>
      <div class="progress-card">
        <div class="progress-row">
          <span>实训完成度</span>
          <strong>{{ report ? '100%' : '60%' }}</strong>
        </div>
        <div class="progress-track">
          <div class="progress-bar" :style="{ width: report ? '100%' : '60%' }"></div>
        </div>
        <span class="muted">完成一次对话即可生成报告</span>
      </div>

      <div class="sidebar-foot">
        <div class="user-chip">
          <div class="user-avatar">演</div>
          <div>
            <strong>演示学员</strong>
            <span>学习者</span>
          </div>
        </div>
      </div>
    </aside>

    <main id="main-content" class="main-content">
      <ChildLearningPage v-if="activeView === 'child-learning'" @back-to-practice="openPractice" />
      <ParentReportPage v-else-if="activeView === 'parent-report'" @back-to-practice="openPractice" />
      <TeacherDashboard v-else-if="activeView === 'teacher'" @back-to-practice="openPractice" />
      <StudentProgress v-else-if="activeView === 'progress'" @back-to-practice="openPractice" />
      <EcosystemWorkspace v-else-if="activeView === 'ecosystem'" @back-to-practice="openPractice" />
      <template v-else-if="activeView === 'practice' || activeView === 'remote'">
      <header class="topbar">
        <div>
          <div class="breadcrumb">实训中心 <span>/</span> {{ scenario.title }}</div>
          <h1>{{ scenario.title }}</h1>
        </div>
        <div class="top-actions">
          <span class="status-pill" :class="{ 'is-unavailable': sessionStartFailed && !sessionId }"><b></b>{{ progressLabel }}</span>
          <button v-if="sessionStartFailed && !sessionId" type="button" class="session-retry-button" :disabled="booting || serviceRetrying" @click="retryService">{{ serviceRetrying ? '连接中…' : '重试连接' }}</button>
          <button class="outline-button" :disabled="sessionBusy" @click="startSession">重新开始</button>
        </div>
      </header>

      <div class="roadshow-statusbar" aria-label="路演演示状态">
        <div class="roadshow-context">
          <span class="eyebrow">LIVE DEMO / {{ isChildScenario ? 'REMOTE CLASSROOM' : 'VOCATIONAL TRAINING' }}</span>
          <strong>{{ isChildScenario ? '幼儿对话与动作映射' : '数字人实训闭环' }}</strong>
        </div>
        <div class="roadshow-signals" aria-label="系统能力状态">
          <span class="signal-chip" :class="{ active: ttsVoices.length && !ttsStatus.includes('切换浏览器') }"><i></i><b>MiniMax TTS</b><em>{{ ttsStatus.includes('切换浏览器') ? '浏览器兜底' : ttsVoices.length ? '音色就绪' : booting ? '加载中' : '未就绪' }}</em></span>
          <span class="signal-chip"><i></i><b>{{ isChildScenario ? '动作映射' : 'AI 评估' }}</b><em>本地实时</em></span>
          <span class="signal-chip"><i></i><b>{{ isChildScenario ? '异常记录' : '真人监看' }}</b><em>{{ isChildScenario ? '不扣分' : '可选开启' }}</em></span>
        </div>
      </div>

      <section class="workspace">
        <div class="chat-column">
          <div class="scenario-banner">
            <div class="banner-avatar">{{ scenario.avatarName }}</div>
            <div>
              <strong>{{ scenario.avatarName }} · {{ scenario.role }}</strong>
              <span>{{ scenario.objective }}</span>
            </div>
            <div class="banner-controls">
              <select v-model="selectedScenarioId" class="scenario-select" :disabled="sessionBusy" @change="startSession">
                <option v-for="item in visibleScenarios" :key="item.id" :value="item.id">切换：{{ item.name }}</option>
              </select>
              <div class="banner-tag">AI 场景教练</div>
            </div>
          </div>

          <div ref="chatPanel" class="chat-panel">
            <div v-if="booting" class="loading-state">
              <span class="loader"></span>
              正在准备实训场景…
            </div>
            <template v-else>
              <div class="time-label">今天 {{ new Date().toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' }) }}</div>
              <div
                v-for="(message, index) in messages"
                :key="index"
                class="message-row"
                :class="message.speaker === 'USER' ? 'from-user' : message.speaker === 'TEACHER' ? 'from-teacher' : 'from-avatar'"
              >
                <div v-if="message.speaker !== 'USER'" class="message-avatar" :class="{ teacher: message.speaker === 'TEACHER' }" aria-hidden="true">{{ message.speaker === 'TEACHER' ? '师' : scenario.avatarName.slice(0, 1) }}</div>
                <div class="message-bubble">
                  <span>{{ message.content }}</span>
                </div>
                <div v-if="message.speaker === 'USER'" class="message-avatar user">我</div>
              </div>
              <div v-if="loading" class="message-row from-avatar">
                <div class="message-avatar" aria-hidden="true">{{ scenario.avatarName.slice(0, 1) }}</div>
                <div class="message-bubble typing"><i></i><i></i><i></i></div>
              </div>
            </template>
          </div>

          <div ref="composerElement" class="composer" :style="{ '--composer-height': `${composerHeight}px` }">
            <textarea
              v-model="input"
              :disabled="!isActive || loading"
              placeholder="输入你对顾客的回应…"
              aria-label="输入回应内容"
              @input="inputType = 'TEXT'"
              @keydown.enter.exact.prevent="sendMessage"
            ></textarea>
            <div class="composer-foot">
              <span>按 Enter 发送 · 语音再次点击结束（最长 60 秒）</span>
              <select v-if="ttsVoices.length" v-model="selectedTtsVoiceId" class="voice-select" aria-label="MiniMax 数字人播报音色" @change="persistTtsVoice">
                <option v-for="voice in ttsVoices" :key="voice.voiceId" :value="voice.voiceId">MiniMax：{{ voice.name }}</option>
              </select>
              <select v-else-if="voiceOptions.length" v-model="selectedVoiceName" class="voice-select" aria-label="浏览器数字人播报音色" @change="persistVoice">
                <option v-for="voice in voiceOptions" :key="voice.name" :value="voice.name">浏览器：{{ voice.name }}</option>
              </select>
              <button class="voice-preview-button" :disabled="ttsLoading || (!ttsVoices.length && !voiceOptions.length)" @click="previewVoice">
                {{ ttsLoading ? '生成中…' : '试听' }}
              </button>
              <button v-if="ttsNeedsPlay" class="voice-preview-button" @click="playLatestTts">播放语音</button>
              <button class="voice-button" :class="{ listening }" :disabled="!isActive || loading" :aria-pressed="listening" @click="toggleVoiceInput">
                {{ listening ? `结束录音 ${formatVoiceElapsed()}` : '开始录音' }}
              </button>
              <button class="send-button" :disabled="!input.trim() || loading || !isActive" @click="sendMessage">
                {{ loading ? avatarPhaseText : '发送回应' }} <span>→</span>
              </button>
            </div>
          </div>
          <div v-if="ttsStatus" class="tts-status" aria-live="polite">{{ ttsStatus }}</div>

        </div>

        <aside class="insight-column">
          <div class="panel-card avatar-card">
            <div class="panel-heading">
              <div class="panel-title-group"><span class="eyebrow">AVATAR STAGE</span><strong>数字人教练</strong></div>
              <span class="live-dot">LIVE</span>
            </div>
            <div class="avatar-stage">
              <div class="avatar-glow"></div>
              <div class="avatar-mode-switch" role="group" aria-label="数字人模式">
                <button type="button" :class="{ active: avatarMode === '2D' }" @click="setAvatarMode('2D')">2D Vtuber</button>
                <button type="button" :class="{ active: avatarMode === '3D' }" @click="setAvatarMode('3D')">3D 全息</button>
                <button type="button" :class="{ active: avatarMode === 'REAL' }" @click="setAvatarMode('REAL')">真人数字人</button>
              </div>
              <div v-if="isChildScenario" class="child-interaction-switch" role="group" aria-label="幼儿互动方式">
                <button type="button" :class="{ active: childInteractionMode === 'AI' }" @click="setChildInteractionMode('AI')">
                  <span>✦</span> AI 动作
                </button>
                <button type="button" :class="{ active: childInteractionMode === 'TEACHER' }" @click="setChildInteractionMode('TEACHER')">
                  <span>◉</span> 老师介入
                </button>
              </div>
              <DigitalHumanAvatar
                :mode="avatarMode"
                :speaking="avatarSpeaking"
                :mouth-level="mouthLevel"
                :status="avatarPhase"
                :status-text="avatarPhaseText"
                :pose="teacherPose"
                :motion-active="teacherInterventionActive"
                :name="scenario.avatarName"
              />
              <div v-if="isChildScenario" class="child-interaction-status" :class="{ active: teacherInterventionActive }">
                <span class="status-pulse"></span>
                {{ teacherInterventionActive ? `老师介入 · ${motionStateText}` : 'AI 动作 · 回复语音驱动数字人' }}
              </div>
              <div class="stage-telemetry" aria-live="polite">
                <span><i></i>{{ avatarPhaseText }}</span>
                <span>{{ teacherInterventionActive ? '教师动作通道' : avatarMode + ' 渲染通道' }}</span>
              </div>
            </div>
            <p>{{ teacherInterventionActive ? '老师声音先转写为文本，再由 MiniMax TTS 播报；老师动作仅在本机映射到数字人。' : avatarMode === 'REAL' ? '真人模式使用独立的 Three.js 人形模型，和播报内容同步呈现眨眼、口型、手势与步态。' : '我会根据你的回应，评估服务沟通和解决问题的能力。' }}</p>
            <TeacherMotionCapture
              v-if="isChildScenario"
              :enabled="teacherInterventionActive"
              @pose-update="updateTeacherPose"
              @camera-state="updateTeacherCameraState"
              @motion-event="handleTeacherMotionEvent"
              @teacher-speech="handleTeacherSpeech"
              @speech-state="updateTeacherSpeechState"
            />
            <div v-if="teacherMotionEvents.length" class="teacher-anomaly-log">
              <div class="teacher-anomaly-heading"><span>课堂异常记录</span><b>仅记录 · 不扣分</b></div>
              <div v-for="(event, index) in teacherMotionEvents.slice(-3).reverse()" :key="`${event.occurredAt}-${index}`" class="teacher-anomaly-item">
                <span>{{ event.label }}</span><time>{{ new Date(event.occurredAt).toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' }) }}</time>
              </div>
            </div>
          </div>

          <div v-if="!isChildScenario" class="panel-card face-monitor-card">
            <div class="panel-heading">
              <span>学员真人监看</span>
              <span class="monitor-scope">本地处理</span>
            </div>
            <button class="monitor-toggle-button" :class="{ active: cameraMonitorEnabled }" type="button" @click="toggleCameraMonitor">
              <span class="monitor-toggle-dot"></span>
              {{ cameraMonitorEnabled ? '关闭真人监看' : '开启真人监看' }}
            </button>
            <div v-if="cameraMonitorEnabled" class="face-monitor-stage">
              <DigitalHumanAvatar
                mode="CAMERA"
                :monitoring="faceMonitoringActive"
                :speaking="false"
                name="学员真人监看"
                @facial-event="recordFacialEvent"
                @camera-state="updateCameraState"
              />
            </div>
            <div class="face-monitor-panel">
              <div class="face-monitor-heading"><span>面部状态监测</span><b>{{ faceMonitoringStatus }}</b></div>
              <small>回答阶段本机分析面部位置与可见度，不上传原始画面</small>
              <div v-if="facialEvents.length" class="face-monitor-events">
                <div v-for="(event, index) in facialEvents.slice(-3).reverse()" :key="`${event.occurredAt}-${index}`">
                  <span>{{ event.label }}</span><b>-{{ event.penalty }}</b>
                </div>
              </div>
              <div v-else class="face-monitor-empty">回答时将显示状态事件</div>
            </div>
          </div>

          <div class="panel-card score-card">
            <div class="panel-heading">
              <span>{{ isChildScenario ? '课堂记录' : '能力雷达' }}</span>
              <span class="score-caption">{{ report ? (isChildScenario ? '仅记录，不评分' : '本次得分') : '完成后生成' }}</span>
            </div>
            <div v-if="report && !isChildScenario" class="score-list">
              <div><span>需求理解</span><b>{{ report.requirementUnderstanding }}</b><em><i :style="{ width: report.requirementUnderstanding + '%' }"></i></em></div>
              <div><span>沟通表达</span><b>{{ report.communication }}</b><em><i :style="{ width: report.communication + '%' }"></i></em></div>
              <div><span>服务态度</span><b>{{ report.serviceAttitude }}</b><em><i :style="{ width: report.serviceAttitude + '%' }"></i></em></div>
              <div><span>成交能力</span><b>{{ report.conversionAbility }}</b><em><i :style="{ width: report.conversionAbility + '%' }"></i></em></div>
            </div>
            <div v-else class="empty-score" :class="{ 'child-record-only': isChildScenario }">
              <div class="score-ring">{{ isChildScenario ? '记' : '--' }}</div>
              <span v-if="isChildScenario">{{ report ? '课堂反馈已记录' : '完成课堂后查看记录' }}<br />幼儿场景只记录异常，不参与能力评分</span>
              <span v-else>完成本次实训后<br />查看能力分析</span>
            </div>
            <div v-if="report && !isChildScenario" class="total-score">
              <span>综合得分</span>
              <strong>{{ report.totalScore }}</strong>
            </div>
          </div>

          <div v-if="report" class="panel-card feedback-card">
            <div class="panel-heading"><span>{{ isChildScenario ? '课堂反馈记录' : '教练建议' }}</span></div>
            <ul>
              <li v-for="(item, index) in report.feedback" :key="index">{{ item }}</li>
            </ul>
          </div>

          <button v-if="!report" class="finish-button" :disabled="evaluating || !sessionId" @click="finishSession">
            {{ evaluating ? '正在生成报告…' : '结束实训并查看报告' }}
          </button>
          <button v-else class="finish-button secondary" @click="startSession">再练一次</button>
        </aside>
      </section>
      </template>
    </main>
  </div>
  <Teleport to="body">
    <Transition name="service-toast">
      <div v-if="errorMessage" class="service-toast" role="alert" aria-atomic="true"
        @mouseenter="pauseErrorToast('hover')" @mouseleave="resumeErrorToast('hover')"
        @focusin="pauseErrorToast('focus')" @focusout="onErrorToastFocusOut">
        <span class="service-toast-icon" aria-hidden="true">!</span>
        <div class="service-toast-copy">
          <strong>{{ errorMessage }}</strong>
          <small>{{ sessionStartFailed && !sessionId ? '可在页面顶部重试连接。' : '当前对话已保留，请稍后继续。' }}</small>
        </div>
        <button type="button" class="service-toast-dismiss" aria-label="关闭错误提示" @click="dismissErrorToast">×</button>
      </div>
    </Transition>
  </Teleport>
</template>
