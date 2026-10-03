<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'

/**
 * 老师介入模式的本地媒体采集器。
 *
 * 这里只把姿态关键点和老师语音转写文本交给父组件：视频帧不上传，
 * 后续接入 WebRTC 时也可以把这个组件的媒体边界替换成房间发布器。
 */
const props = defineProps({
  enabled: { type: Boolean, default: false }
})

const emit = defineEmits(['pose-update', 'camera-state', 'motion-event', 'teacher-speech', 'speech-state'])

const videoRef = ref(null)
const previewVideoRef = ref(null)
const skeletonCanvasRef = ref(null)
const previewSkeletonCanvasRef = ref(null)
const previewPanelRef = ref(null)
const cameraState = ref('idle')
const cameraError = ref('')
const poseState = ref('idle')
const speechState = ref('idle')
const speechTranscript = ref('')
const motionEventText = ref('')
const speaking = ref(false)
const previewOpen = ref(false)
const previewPosition = ref({ left: 18, top: null })

const speechStateText = computed(() => ({
  idle: '未开启',
  listening: '麦克风采集中',
  denied: '麦克风未授权',
  unavailable: '浏览器不支持',
  error: '转写异常'
}[speechState.value] || '准备中'))

const previewStyle = computed(() => ({
  left: `${previewPosition.value.left}px`,
  ...(previewPosition.value.top === null
    ? { bottom: '18px' }
    : { top: `${previewPosition.value.top}px` })
}))

let stream = null
let pose = null
let poseFrame = null
let poseBusy = false
let lastPoseAt = 0
let speechRecognition = null
let lastMotionEventAt = 0
let cameraRequestId = 0
let latestPose = []
let stablePose = []
let stablePoseAt = 0
let dragState = null
// 姿态推理是最耗时的一步；把推理频率固定在约 20 FPS，交给数字人渲染器
// 在 60 FPS 画面中做短时插值，避免“追帧”造成卡顿和输入延迟。
const POSE_FRAME_INTERVAL = 50
// 摄像头帧偶尔会在 1~3 帧内丢失；短暂保留上一帧能避免数字人四肢瞬间回弹到默认姿态。
// 超过这个窗口仍会清空姿态，确保老师离开镜头后不会继续做动作。
const POSE_STALE_GRACE_MS = 180

// MediaPipe Pose 的 33 点骨架连接关系，只绘制识别结果，不保存或上传原始画面。
const SKELETON_EDGES = [
  [11, 12], [11, 13], [13, 15], [12, 14], [14, 16],
  [11, 23], [12, 24], [23, 24], [23, 25], [25, 27],
  [24, 26], [26, 28], [27, 29], [29, 31], [28, 30], [30, 32],
  [0, 11], [0, 12]
]

// MediaPipe 运行时优先从随前端发布的静态资源加载，路演时不依赖外网。
// CDN 只作为本地资源损坏或部署遗漏时的兜底，不改变姿态识别 API。
const POSE_LOCAL_SCRIPT_URL = '/vendor/mediapipe/pose/pose.js'
const POSE_LOCAL_ROOT = '/vendor/mediapipe/pose/'
const POSE_CDN_SCRIPT_URL = 'https://cdn.jsdelivr.net/npm/@mediapipe/pose@0.5.1675469404/pose.js'
const POSE_CDN_ROOT = 'https://cdn.jsdelivr.net/npm/@mediapipe/pose@0.5.1675469404/'
let poseAssetRoot = POSE_LOCAL_ROOT

function setCameraState(state) {
  cameraState.value = state
  emit('camera-state', state)
}

function emitMotionEvent(eventType, label) {
  const now = Date.now()
  if (now - lastMotionEventAt < 6000) return
  lastMotionEventAt = now
  motionEventText.value = label
  emit('motion-event', {
    eventType,
    label,
    occurredAt: new Date(now).toISOString()
  })
}

/**
 * 将 MediaPipe 的归一化坐标投影到 video 元素真正绘制的矩形。
 * 小预览使用 cover，大预览使用 contain；直接把 x/y 乘容器宽高会
 * 在裁剪或留黑边时造成骨架与人物错位。
 */
function drawSkeleton(canvas, landmarks, mirror = true) {
  if (!canvas) return
  const container = canvas.parentElement
  const width = container?.clientWidth || 1
  const height = container?.clientHeight || 1
  const ratio = Math.min(window.devicePixelRatio || 1, 2)
  const pixelWidth = Math.max(1, Math.round(width * ratio))
  const pixelHeight = Math.max(1, Math.round(height * ratio))
  if (canvas.width !== pixelWidth || canvas.height !== pixelHeight) {
    canvas.width = pixelWidth
    canvas.height = pixelHeight
  }
  const context = canvas.getContext('2d')
  if (!context) return
  context.setTransform(ratio, 0, 0, ratio, 0, 0)
  context.clearRect(0, 0, width, height)
  if (!landmarks?.length) return
  const video = container?.querySelector('video')
  const sourceWidth = video?.videoWidth || 16
  const sourceHeight = video?.videoHeight || 9
  const fit = video && getComputedStyle(video).objectFit === 'cover' ? 'cover' : 'contain'
  const scale = fit === 'cover'
    ? Math.max(width / sourceWidth, height / sourceHeight)
    : Math.min(width / sourceWidth, height / sourceHeight)
  const renderedWidth = sourceWidth * scale
  const renderedHeight = sourceHeight * scale
  const offsetX = (width - renderedWidth) / 2
  const offsetY = (height - renderedHeight) / 2
  const point = index => {
    const item = landmarks[index]
    if (!item || item.visibility < .38) return null
    const sourceX = clamp(finite(item.x), 0, 1) * sourceWidth
    const sourceY = clamp(finite(item.y), 0, 1) * sourceHeight
    let x = offsetX + sourceX * scale
    const y = offsetY + sourceY * scale
    if (mirror) x = width - x
    return { x, y }
  }
  context.lineWidth = Math.max(1.2, width / 95)
  context.lineCap = 'round'
  context.strokeStyle = 'rgba(102,239,230,.92)'
  SKELETON_EDGES.forEach(([fromIndex, toIndex]) => {
    const from = point(fromIndex)
    const to = point(toIndex)
    if (!from || !to) return
    context.beginPath()
    context.moveTo(from.x, from.y)
    context.lineTo(to.x, to.y)
    context.stroke()
  })
  context.fillStyle = '#c6fffb'
  landmarks.forEach((_, index) => {
    const item = point(index)
    if (!item) return
    context.beginPath()
    context.arc(item.x, item.y, Math.max(1.7, width / 150), 0, Math.PI * 2)
    context.fill()
  })
}

function refreshSkeleton(landmarks) {
  drawSkeleton(skeletonCanvasRef.value, landmarks)
  drawSkeleton(previewSkeletonCanvasRef.value, landmarks)
}

function clamp(value, min, max) {
  return Math.min(max, Math.max(min, value))
}

function finite(value, fallback = 0) {
  const number = Number(value)
  return Number.isFinite(number) ? number : fallback
}

/**
 * 把 MediaPipe 输出收敛为数字人共用的姿态契约。
 *
 * 坐标保持 MediaPipe 的 image-normalized 约定（x 从左到右、y 从上到下），
 * 不在采集端做镜像或单位换算。3D 全息和真人数字人可以据此各自处理
 * 左右骨骼与坐标轴，避免预览画面镜像后造成左右肢体错配。
 * 置信度高的点响应更快，置信度低的点适当平滑，兼顾动作跟手和稳定性。
 */
function normalizePose(landmarks, worldLandmarks = []) {
  return landmarks.map((point, index) => {
    const previous = stablePose[index]
    const visibility = clamp(
      Math.min(finite(point?.visibility, 1), finite(point?.presence, 1)),
      0,
      1
    )
    const source = {
      x: clamp(finite(point?.x), 0, 1),
      y: clamp(finite(point?.y), 0, 1),
      z: finite(point?.z),
      visibility,
      // 保留采集画面的宽高比，数字人侧可据此修正横纵尺度。
      aspect: videoRef.value?.videoWidth && videoRef.value?.videoHeight
        ? videoRef.value.videoWidth / videoRef.value.videoHeight
        : 16 / 9,
      // worldLandmarks 使用 hip-centered meter 坐标；没有该字段时保持 null，
      // 以便下游区分“没有深度数据”和 z=0。
      world: worldLandmarks[index]
        ? {
            x: finite(worldLandmarks[index].x),
            y: finite(worldLandmarks[index].y),
            z: finite(worldLandmarks[index].z),
            visibility: clamp(finite(worldLandmarks[index].visibility, visibility), 0, 1)
          }
        : null
    }
    if (!previous) return source

    // 低置信度时降低滤波增益来压住抖动；高置信度仍保持较快响应。
    const alpha = 0.42 + visibility * 0.3
    return {
      x: previous.x + (source.x - previous.x) * alpha,
      y: previous.y + (source.y - previous.y) * alpha,
      z: previous.z + (source.z - previous.z) * alpha,
      visibility: previous.visibility + (source.visibility - previous.visibility) * 0.65,
      aspect: source.aspect,
      world: source.world
        ? {
            x: finite(previous.world?.x, source.world.x) + (source.world.x - finite(previous.world?.x, source.world.x)) * alpha,
            y: finite(previous.world?.y, source.world.y) + (source.world.y - finite(previous.world?.y, source.world.y)) * alpha,
            z: finite(previous.world?.z, source.world.z) + (source.world.z - finite(previous.world?.z, source.world.z)) * alpha,
            visibility: source.world.visibility
          }
        : null
    }
  })
}

async function togglePreview() {
  previewOpen.value = !previewOpen.value
  if (!previewOpen.value) {
    if (previewVideoRef.value) previewVideoRef.value.srcObject = null
    return
  }
  await nextTick()
  if (previewVideoRef.value && stream) {
    previewVideoRef.value.srcObject = stream
    await previewVideoRef.value.play().catch(() => {})
  }
  refreshSkeleton(latestPose)
}

function stopPreviewDrag() {
  if (!dragState) return
  window.removeEventListener('pointermove', movePreview)
  window.removeEventListener('pointerup', stopPreviewDrag)
  dragState = null
}

function movePreview(event) {
  if (!dragState || !previewPanelRef.value) return
  const panel = previewPanelRef.value
  const maxLeft = Math.max(8, window.innerWidth - panel.offsetWidth - 8)
  const maxTop = Math.max(8, window.innerHeight - panel.offsetHeight - 8)
  previewPosition.value = {
    left: Math.min(maxLeft, Math.max(8, dragState.left + event.clientX - dragState.x)),
    top: Math.min(maxTop, Math.max(8, dragState.top + event.clientY - dragState.y))
  }
}

function startPreviewDrag(event) {
  if (event.button !== 0 || event.target?.closest?.('button') || !previewPanelRef.value) return
  const rect = previewPanelRef.value.getBoundingClientRect()
  previewPosition.value = { left: rect.left, top: rect.top }
  dragState = { x: event.clientX, y: event.clientY, left: rect.left, top: rect.top }
  window.addEventListener('pointermove', movePreview)
  window.addEventListener('pointerup', stopPreviewDrag, { once: true })
}

function loadScript(src) {
  const existing = document.querySelector(`script[data-hks-pose][src="${src}"]`)
  if (existing) {
    return new Promise((resolve, reject) => {
      existing.addEventListener('load', resolve, { once: true })
      existing.addEventListener('error', reject, { once: true })
    })
  }
  return new Promise((resolve, reject) => {
    const script = document.createElement('script')
    script.src = src
    script.async = true
    script.dataset.hksPose = 'true'
    script.onload = resolve
    script.onerror = () => {
      script.remove()
      reject(new Error(`MediaPipe Pose 脚本加载失败：${src}`))
    }
    document.head.appendChild(script)
  })
}

async function loadPoseScript() {
  if (window.Pose) return
  try {
    poseAssetRoot = POSE_LOCAL_ROOT
    await loadScript(POSE_LOCAL_SCRIPT_URL)
    if (window.Pose) return
  } catch {
    // 本地静态资源不可用时再尝试 CDN，保证已有部署仍可运行。
  }
  poseAssetRoot = POSE_CDN_ROOT
  await loadScript(POSE_CDN_SCRIPT_URL)
}

function handlePoseResult(results) {
  const landmarks = results?.poseLandmarks || []
  if (!landmarks.length) {
    poseState.value = 'no-body'
    const now = performance.now()
    // 短暂丢帧时继续输出上一帧，避免模型在“有/无姿态”之间来回切换。
    // 这里不伪造新位置；超过宽限期后才真正清空姿态。
    if (stablePose.length && now - stablePoseAt <= POSE_STALE_GRACE_MS) {
      latestPose = stablePose.map(point => ({ ...point }))
      refreshSkeleton(latestPose)
      emit('pose-update', latestPose)
      emitMotionEvent('BODY_NOT_DETECTED', '姿态短暂丢失，正在保持上一帧动作')
      return
    }
    latestPose = []
    stablePose = []
    refreshSkeleton(latestPose)
    emitMotionEvent('BODY_NOT_DETECTED', '未检测到老师全身，请退后并保持在镜头内')
    emit('pose-update', [])
    return
  }
  poseState.value = 'tracking'
  motionEventText.value = ''
  latestPose = normalizePose(landmarks, results?.poseWorldLandmarks || [])
  stablePose = latestPose.map(point => ({ ...point }))
  stablePoseAt = performance.now()
  refreshSkeleton(latestPose)
  emit('pose-update', latestPose)
}

async function poseLoop() {
  if (!props.enabled || cameraState.value !== 'ready' || !pose || !videoRef.value) return
  poseFrame = window.requestAnimationFrame(poseLoop)
  const now = performance.now()
  if (poseBusy || now - lastPoseAt < POSE_FRAME_INTERVAL || videoRef.value.readyState < 2) return
  poseBusy = true
  lastPoseAt = now
  try {
    await pose.send({ image: videoRef.value })
  } catch {
    poseState.value = 'error'
    emitMotionEvent('POSE_ERROR', '姿态帧识别失败，正在等待下一帧')
  } finally {
    poseBusy = false
  }
}

async function startPose() {
  try {
    await loadPoseScript()
    if (!window.Pose) throw new Error('姿态模型不可用')
    pose = new window.Pose({ locateFile: file => poseAssetRoot + file })
    pose.setOptions({
      modelComplexity: 0,
      // MediaPipe 自带平滑会增加一层时间延迟；数字人侧使用更短的
      // 渲染插值，响应老师动作更快，也能在丢帧时保持连续。
      smoothLandmarks: false,
      enableSegmentation: false,
      minDetectionConfidence: 0.55,
      minTrackingConfidence: 0.55
    })
    pose.onResults(handlePoseResult)
    poseState.value = 'loading'
    poseFrame = window.requestAnimationFrame(poseLoop)
  } catch {
    poseState.value = 'unavailable'
    emitMotionEvent('POSE_UNAVAILABLE', '姿态模型暂不可用，摄像头仍可继续使用')
  }
}

async function startCamera() {
  if (!props.enabled) return
  if (!navigator.mediaDevices?.getUserMedia) {
    cameraError.value = '当前浏览器不支持摄像头访问'
    setCameraState('denied')
    return
  }
  stopCamera()
  const requestId = ++cameraRequestId
  cameraError.value = ''
  setCameraState('requesting')
  try {
    const nextStream = await navigator.mediaDevices.getUserMedia({
      // Lite 模型在 640×360 下足够支撑全身关键点，降低输入像素能显著
      // 缩短 WASM/GPU 推理时间；最终画面仍由右侧数字人以高帧率渲染。
      video: { width: { ideal: 640, max: 640 }, height: { ideal: 360, max: 360 }, facingMode: 'user' },
      audio: false
    })
    if (!props.enabled || requestId !== cameraRequestId) {
      nextStream.getTracks().forEach(track => track.stop())
      return
    }
    stream = nextStream
    setCameraState('ready')
    await nextTick()
    if (videoRef.value) {
      videoRef.value.srcObject = stream
      await videoRef.value.play().catch(() => {})
    }
    if (previewOpen.value) {
      await nextTick()
      if (previewVideoRef.value) {
        previewVideoRef.value.srcObject = stream
        await previewVideoRef.value.play().catch(() => {})
      }
    }
    await startPose()
  } catch (error) {
    if (!props.enabled || requestId !== cameraRequestId) return
    cameraError.value = error?.name === 'NotAllowedError'
      ? '请允许摄像头后再开始老师介入'
      : '摄像头暂时不可用，可先使用 AI 教学'
    setCameraState('denied')
  }
}

function stopSpeech() {
  speechRecognition?.stop()
  speechRecognition = null
  speaking.value = false
  speechState.value = 'idle'
  emit('speech-state', 'idle')
}

function toggleSpeech() {
  const Recognition = window.SpeechRecognition || window.webkitSpeechRecognition
  if (!Recognition) {
    speechState.value = 'unavailable'
    emitMotionEvent('SPEECH_UNAVAILABLE', '当前浏览器不支持老师语音转写')
    return
  }
  if (speechRecognition) {
    stopSpeech()
    return
  }
  const recognition = new Recognition()
  recognition.lang = 'zh-CN'
  recognition.continuous = true
  recognition.interimResults = true
  recognition.maxAlternatives = 1
  recognition.onstart = () => {
    speaking.value = true
    speechState.value = 'listening'
    emit('speech-state', 'listening')
  }
  recognition.onresult = event => {
    let finalText = ''
    let interimText = ''
    for (let index = event.resultIndex; index < event.results.length; index += 1) {
      const text = event.results[index]?.[0]?.transcript || ''
      if (event.results[index].isFinal) finalText += text
      else interimText += text
    }
    const text = (finalText || interimText).trim()
    if (text) speechTranscript.value = text
    if (finalText.trim()) emit('teacher-speech', finalText.trim())
  }
  recognition.onerror = event => {
    speechState.value = event.error === 'not-allowed' ? 'denied' : 'error'
    emitMotionEvent('SPEECH_ERROR', '老师语音转写暂不可用，可继续使用动作映射')
    stopSpeech()
  }
  recognition.onend = () => {
    if (speechRecognition === recognition && speaking.value) {
      window.setTimeout(() => {
        if (speechRecognition === recognition && speaking.value) recognition.start()
      }, 120)
    }
  }
  speechRecognition = recognition
  recognition.start()
}

function stopCamera() {
  cameraRequestId += 1
  if (poseFrame) window.cancelAnimationFrame(poseFrame)
  poseFrame = null
  pose?.close?.()
  pose = null
  poseState.value = 'idle'
  stream?.getTracks().forEach(track => track.stop())
  stream = null
  if (videoRef.value) videoRef.value.srcObject = null
  if (previewVideoRef.value) previewVideoRef.value.srcObject = null
  latestPose = []
  stablePose = []
  stablePoseAt = 0
  refreshSkeleton(latestPose)
  previewOpen.value = false
  stopSpeech()
  emit('pose-update', [])
  if (cameraState.value !== 'idle') setCameraState('idle')
}

watch(() => props.enabled, enabled => {
  if (enabled) startCamera()
  else stopCamera()
}, { immediate: true })

onBeforeUnmount(() => {
  stopPreviewDrag()
  stopCamera()
})
</script>

<template>
  <section class="teacher-motion-capture" :class="{ active: enabled }" aria-label="老师远程教学动作采集">
    <div class="teacher-motion-heading">
      <div>
        <span class="eyebrow">REMOTE TEACHING</span>
        <strong>老师介入 · 动作映射</strong>
      </div>
      <span class="teacher-motion-state" :class="poseState">
        {{ poseState === 'tracking' ? '动作同步中' : poseState === 'loading' ? '姿态模型加载中' : poseState === 'unavailable' ? '动作模型不可用' : '等待老师入镜' }}
      </span>
    </div>
    <div class="teacher-motion-body">
      <div class="teacher-camera-stage">
        <video ref="videoRef" autoplay muted playsinline></video>
        <canvas ref="skeletonCanvasRef" class="teacher-skeleton-canvas" aria-hidden="true"></canvas>
        <div v-if="cameraState !== 'ready'" class="teacher-camera-placeholder">
          <span class="camera-fallback-orbit"></span>
          <strong>{{ cameraState === 'requesting' ? '正在接入老师摄像头' : '老师摄像头待开启' }}</strong>
          <small>{{ cameraError || '动作只在本机处理，视频不会上传' }}</small>
        </div>
        <div v-else class="teacher-camera-badge"><i></i> 本地视频 · {{ poseState === 'tracking' ? '全身识别' : '视频已连接' }}</div>
        <button v-if="cameraState === 'ready'" type="button" class="teacher-preview-button" @click="togglePreview">放大预览</button>
      </div>
      <div class="teacher-motion-actions">
        <div class="teacher-motion-copy">
          <span>老师动作会驱动右侧数字人</span>
          <small>麦克风：{{ speechStateText }}</small>
          <small>{{ motionEventText || '请保持全身在镜头内，动作会实时映射。' }}</small>
        </div>
        <button type="button" class="teacher-speech-button" :class="{ active: speaking }" @click="toggleSpeech">
          <span>{{ speaking ? '结束讲解' : '开始讲解' }}</span>
          <small>{{ speaking ? '语音转写后进入 MiniMax TTS' : '老师讲解将由数字人播报' }}</small>
        </button>
        <div v-if="speechTranscript" class="teacher-speech-transcript">{{ speechTranscript }}</div>
      </div>
    </div>
    <Teleport to="body">
      <div v-if="previewOpen" class="teacher-preview-modal" :style="previewStyle" role="dialog" aria-modal="false" aria-label="老师摄像头放大预览">
        <div class="teacher-preview-backdrop" @click="togglePreview"></div>
        <div ref="previewPanelRef" class="teacher-preview-panel">
          <div class="teacher-preview-heading" @pointerdown="startPreviewDrag">
            <div><span class="eyebrow">TEACHER CAMERA</span><strong>老师动作骨架预览</strong></div>
            <button type="button" class="teacher-preview-close" aria-label="关闭预览" @click="togglePreview">×</button>
          </div>
          <div class="teacher-preview-stage">
            <video ref="previewVideoRef" autoplay muted playsinline></video>
            <canvas ref="previewSkeletonCanvasRef" class="teacher-skeleton-canvas" aria-hidden="true"></canvas>
            <span class="teacher-preview-badge"><i></i> 本地处理 · 不上传视频</span>
          </div>
          <div class="teacher-preview-help">青色骨架表示已识别的 33 个关键点；拖动标题栏移动，拖动右下角调整大小。</div>
        </div>
      </div>
    </Teleport>
  </section>
</template>
