<script setup>
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import TwoDVtuber from './TwoDVtuber.vue'
import RealDigitalHuman from './RealDigitalHuman.vue'
import VrmDigitalHuman from './VrmDigitalHuman.vue'

const props = defineProps({
  /** 展示形态：2D Vtuber、3D 全息、真人数字人或独立真人监看。 */
  mode: { type: String, default: '2D' },
  /** 仅在真人监看窗口的回答阶段开启本地采样。 */
  monitoring: { type: Boolean, default: false },
  /** 数字人是否正在播报。 */
  speaking: { type: Boolean, default: false },
  /** 当前音频的本地能量值，用于驱动口型。 */
  mouthLevel: { type: Number, default: 0 },
  /** 当前实时状态，用于在数字人旁边展示听取/思考/播报阶段。 */
  status: { type: String, default: 'idle' },
  statusText: { type: String, default: '' },
  /** 老师介入时的姿态关键点，来源于本地动作采集器。 */
  pose: { type: Array, default: () => [] },
  /** 是否将姿态关键点映射到 VRM 骨骼。 */
  motionActive: { type: Boolean, default: false },
  /** 辅助功能标签中的角色名称。 */
  name: { type: String, default: '数字人教练' }
})

const emit = defineEmits(['facial-event', 'camera-state', 'motion-state', 'motion-pose'])
const videoRef = ref(null)
const cameraStream = ref(null)
const cameraState = ref('idle')
const cameraError = ref('')
const monitorTimer = ref(null)
const monitorInFlight = ref(false)
const detectorUnsupportedReported = ref(false)
const lastEventAt = new Map()
let faceDetector = null
let cameraRequestId = 0

const modeLabel = computed(() => ({
  '2D': '2D Vtuber',
  '3D': '3D 全息',
  REAL: '真人数字人',
  CAMERA: '真人监看'
}[props.mode] || '2D Vtuber'))
const stateText = computed(() => {
  if (props.mode === 'CAMERA' && cameraState.value === 'requesting') return '正在接入摄像头'
  if (props.mode === 'CAMERA' && cameraState.value === 'denied') return '摄像头未授权'
  if (props.mode === 'CAMERA' && cameraState.value === 'unsupported') return '视频可用，识别不可用'
  return props.statusText || (props.speaking ? '正在播报' : '等待互动')
})

function updateCameraState(state) {
  cameraState.value = state
  emit('camera-state', state)
}

function stopMonitor() {
  if (monitorTimer.value) {
    window.clearTimeout(monitorTimer.value)
    monitorTimer.value = null
  }
}

function stopCamera() {
  cameraRequestId += 1
  stopMonitor()
  cameraStream.value?.getTracks().forEach(track => track.stop())
  cameraStream.value = null
  if (videoRef.value) videoRef.value.srcObject = null
  faceDetector = null
  updateCameraState('idle')
}

function getFaceDetector() {
  if (faceDetector) return faceDetector
  if (!('FaceDetector' in window)) return null
  try {
    faceDetector = new window.FaceDetector({ fastMode: true, maxDetectedFaces: 1 })
    return faceDetector
  } catch {
    return null
  }
}

function emitFacialEvent(eventType, label, penalty) {
  const now = Date.now()
  const previous = lastEventAt.get(eventType) || 0
  if (now - previous < 6000) return
  lastEventAt.set(eventType, now)
  emit('facial-event', { eventType, label, penalty, occurredAt: new Date(now).toISOString() })
}

async function monitorFrame() {
  if (props.mode !== 'CAMERA' || !props.monitoring || cameraState.value !== 'ready') return
  const detector = getFaceDetector()
  if (!detector) {
    if (!detectorUnsupportedReported.value) {
      detectorUnsupportedReported.value = true
      updateCameraState('unsupported')
    }
    return
  }
  if (monitorInFlight.value || !videoRef.value) return
  monitorInFlight.value = true
  try {
    const faces = await detector.detect(videoRef.value)
    const face = faces[0]
    if (!face) {
      emitFacialEvent('NO_FACE', '未检测到面部，请保持正面回答', 2)
    } else {
      const box = face.boundingBox
      const videoWidth = videoRef.value.videoWidth || 1
      const videoHeight = videoRef.value.videoHeight || 1
      const centerX = (box.x + box.width / 2) / videoWidth
      const centerY = (box.y + box.height / 2) / videoHeight
      if (box.width / videoWidth < .18) {
        emitFacialEvent('FACE_TOO_FAR', '面部距离过远，请靠近镜头', 1)
      } else if (Math.abs(centerX - .5) > .28 || Math.abs(centerY - .5) > .3) {
        emitFacialEvent('FACE_DEVIATED', '面部偏离画面，请保持正面交流', 1)
      }
    }
  } catch {
    // 单帧识别失败不影响实训，不把技术异常计入成绩。
  } finally {
    monitorInFlight.value = false
  }
}

function scheduleMonitor() {
  stopMonitor()
  if (props.mode !== 'CAMERA' || !props.monitoring || cameraState.value !== 'ready') return
  monitorTimer.value = window.setTimeout(async () => {
    await monitorFrame()
    scheduleMonitor()
  }, 1200)
}

async function startCamera() {
  if (!navigator.mediaDevices?.getUserMedia) {
    cameraError.value = '当前浏览器不支持摄像头访问'
    updateCameraState('denied')
    return
  }
  stopCamera()
  const requestId = ++cameraRequestId
  cameraError.value = ''
  detectorUnsupportedReported.value = false
  updateCameraState('requesting')
  try {
    const nextStream = await navigator.mediaDevices.getUserMedia({
      video: { width: { ideal: 720 }, height: { ideal: 720 }, facingMode: 'user' },
      audio: false
    })
    if (props.mode !== 'CAMERA' || !props.monitoring || requestId !== cameraRequestId) {
      nextStream.getTracks().forEach(track => track.stop())
      return
    }
    cameraStream.value = nextStream
    updateCameraState('ready')
    await nextTick()
    if (videoRef.value) {
      videoRef.value.srcObject = cameraStream.value
      await videoRef.value.play().catch(() => {})
    }
    scheduleMonitor()
  } catch (error) {
    if (props.mode !== 'CAMERA' || !props.monitoring || requestId !== cameraRequestId) return
    cameraError.value = error?.name === 'NotAllowedError'
      ? '请允许当前页面使用摄像头，再切换一次真人监看'
      : '摄像头暂时不可用，可继续使用其他数字人模式'
    updateCameraState('denied')
  }
}

watch([() => props.mode, () => props.monitoring], ([mode]) => {
  if (mode === 'CAMERA') {
    if (!cameraStream.value && cameraState.value !== 'requesting') startCamera()
    else scheduleMonitor()
  } else {
    stopCamera()
  }
}, { immediate: true })

onBeforeUnmount(stopCamera)
</script>

<template>
  <div
    class="digital-human-shell"
    :class="['mode-' + mode.toLowerCase(), { 'is-speaking': speaking }]"
    role="img"
    :aria-label="`${name}，${modeLabel}，${stateText}`"
  >
    <div class="digital-human-halo halo-one"></div>
    <div class="digital-human-halo halo-two"></div>
    <div class="digital-human-scan"></div>

    <TwoDVtuber
      v-if="mode === '2D'"
      :speaking="speaking"
      :mouth-level="mouthLevel"
      :pose="pose"
      :motion-active="motionActive"
    />

    <VrmDigitalHuman
      v-else-if="mode === '3D'"
      :mode="mode"
      :speaking="speaking"
      :mouth-level="mouthLevel"
      :pose="pose"
      :motion-active="motionActive"
    />

    <RealDigitalHuman
      v-else-if="mode === 'REAL'"
      :speaking="speaking"
      :mouth-level="mouthLevel"
      :pose="pose"
      :motion-active="motionActive"
    />

    <div v-else class="digital-human-camera" aria-hidden="true">
      <video ref="videoRef" class="digital-human-camera-video" autoplay playsinline muted></video>
      <div v-if="cameraState !== 'ready' && cameraState !== 'unsupported'" class="digital-human-camera-fallback">
        <div class="camera-fallback-orbit"></div>
        <div class="camera-fallback-silhouette"><i></i><b></b></div>
        <strong>{{ cameraState === 'requesting' ? '正在接入真人监看' : '真人监看待授权' }}</strong>
        <span>{{ cameraError || (cameraState === 'unsupported' ? '当前浏览器暂不支持本地面部识别，视频仍可使用' : '允许摄像头后开始本地面部状态监测') }}</span>
      </div>
      <div v-if="cameraState === 'ready' || cameraState === 'unsupported'" class="digital-human-camera-badge"><span></span> 本地视频 · {{ cameraState === 'unsupported' ? '识别不可用' : monitoring ? '分析中' : '待回答' }}</div>
      <div class="digital-human-camera-scan"></div>
    </div>

    <div class="digital-human-wave" aria-hidden="true"><i></i><i></i><i></i><i></i><i></i></div>
    <div v-if="mode !== 'CAMERA'" class="digital-human-live-status" :class="['phase-' + status, { speaking }]">
      <i></i>{{ stateText }}
    </div>
  </div>
</template>
