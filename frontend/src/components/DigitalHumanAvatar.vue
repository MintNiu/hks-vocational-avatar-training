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
let faceDetectorLoading = null
let cameraRequestId = 0

// Chrome 桌面端并不稳定提供原生 FaceDetector，使用 MediaPipe Face Mesh 作为跨浏览器兜底。
// 关键点只在浏览器内存中计算，后端只接收可解释的状态事件。
// Face Mesh 随前端一同发布，优先使用本地资源完成离线识别；CDN 仅作兜底。
const FACE_MESH_LOCAL_SCRIPT_URL = '/vendor/mediapipe/face-mesh/face_mesh.js'
const FACE_MESH_LOCAL_ROOT = '/vendor/mediapipe/face-mesh/'
const FACE_MESH_CDN_SCRIPT_URL = 'https://cdn.jsdelivr.net/npm/@mediapipe/face_mesh@0.4.1633559619/face_mesh.js'
const FACE_MESH_CDN_ROOT = 'https://cdn.jsdelivr.net/npm/@mediapipe/face_mesh@0.4.1633559619/'
let faceMeshAssetRoot = FACE_MESH_LOCAL_ROOT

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
  faceDetector?.instance?.close?.()
  faceDetector = null
  faceDetectorLoading = null
  updateCameraState('idle')
}

function loadFaceMeshScriptFile(src) {
  const existing = document.querySelector(`script[data-hks-face-mesh][src="${src}"]`)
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
    script.dataset.hksFaceMesh = 'true'
    script.onload = resolve
    script.onerror = () => {
      script.remove()
      reject(new Error(`MediaPipe Face Mesh 脚本加载失败：${src}`))
    }
    document.head.appendChild(script)
  })
}

async function loadFaceMeshScript() {
  if (window.FaceMesh) return
  try {
    faceMeshAssetRoot = FACE_MESH_LOCAL_ROOT
    await loadFaceMeshScriptFile(FACE_MESH_LOCAL_SCRIPT_URL)
    if (window.FaceMesh) return
  } catch {
    // 本地资源缺失时尝试 CDN，避免影响已有环境。
  }
  faceMeshAssetRoot = FACE_MESH_CDN_ROOT
  await loadFaceMeshScriptFile(FACE_MESH_CDN_SCRIPT_URL)
}

async function getFaceDetector() {
  if (faceDetector) return faceDetector
  if (faceDetectorLoading) return faceDetectorLoading
  faceDetectorLoading = (async () => {
    // 支持原生实现的浏览器优先使用系统能力，其他浏览器走 MediaPipe。
    if ('FaceDetector' in window) {
      try {
        faceDetector = { kind: 'native', instance: new window.FaceDetector({ fastMode: true, maxDetectedFaces: 1 }) }
        return faceDetector
      } catch {
        // 继续尝试 MediaPipe。
      }
    }
    try {
      await loadFaceMeshScript()
      if (!window.FaceMesh) return null
      const instance = new window.FaceMesh({ locateFile: file => faceMeshAssetRoot + file })
      instance.setOptions({
        maxNumFaces: 1,
        refineLandmarks: true,
        minDetectionConfidence: 0.55,
        minTrackingConfidence: 0.55
      })
      const detector = { kind: 'mesh', instance, latestLandmarks: null, hasResult: false }
      instance.onResults(results => {
        detector.latestLandmarks = results?.multiFaceLandmarks?.[0] || null
        detector.hasResult = true
      })
      faceDetector = detector
      return detector
    } catch {
      return null
    } finally {
      faceDetectorLoading = null
    }
  })()
  return faceDetectorLoading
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
  const detector = await getFaceDetector()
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
    let box = null
    let landmarks = null
    if (detector.kind === 'native') {
      const faces = await detector.instance.detect(videoRef.value)
      box = faces[0]?.boundingBox || null
    } else {
      detector.hasResult = false
      await detector.instance.send({ image: videoRef.value })
      landmarks = detector.hasResult ? detector.latestLandmarks : null
      if (landmarks?.length) {
        const xs = landmarks.map(point => point.x)
        const ys = landmarks.map(point => point.y)
        box = {
          x: Math.min(...xs) * videoRef.value.videoWidth,
          y: Math.min(...ys) * videoRef.value.videoHeight,
          width: (Math.max(...xs) - Math.min(...xs)) * videoRef.value.videoWidth,
          height: (Math.max(...ys) - Math.min(...ys)) * videoRef.value.videoHeight
        }
      }
    }
    if (!box) {
      emitFacialEvent('NO_FACE', '未检测到面部，请保持正面回答', 2)
    } else {
      const videoWidth = videoRef.value.videoWidth || 1
      const videoHeight = videoRef.value.videoHeight || 1
      const centerX = (box.x + box.width / 2) / videoWidth
      const centerY = (box.y + box.height / 2) / videoHeight
      if (box.width / videoWidth < .18) {
        emitFacialEvent('FACE_TOO_FAR', '面部距离过远，请靠近镜头', 1)
      } else if (Math.abs(centerX - .5) > .28 || Math.abs(centerY - .5) > .3) {
        emitFacialEvent('FACE_DEVIATED', '面部偏离画面，请保持正面交流', 1)
      } else if (landmarks?.length) {
        // Face Mesh 关键点提供可解释的轻量判断：鼻梁相对双眼偏移代表视线偏移，
        // 嘴角低于嘴唇中心代表疑似皱眉/负面表情。仅记录事件，不上传原始图像。
        const leftEye = landmarks[33]
        const rightEye = landmarks[263]
        const nose = landmarks[1]
        const mouthLeft = landmarks[61]
        const mouthRight = landmarks[291]
        const mouthTop = landmarks[13]
        const mouthBottom = landmarks[14]
        const eyeDistance = Math.max(Math.abs(rightEye.x - leftEye.x), .001)
        const eyeCenterX = (leftEye.x + rightEye.x) / 2
        const yawOffset = Math.abs(nose.x - eyeCenterX) / eyeDistance
        const mouthCornersY = (mouthLeft.y + mouthRight.y) / 2
        const mouthCenterY = (mouthTop.y + mouthBottom.y) / 2
        if (yawOffset > .42) {
          emitFacialEvent('LOOK_AWAY', '视线明显偏移，请保持正面交流', 2)
        } else if (mouthCornersY - mouthCenterY > .045) {
          emitFacialEvent('NEGATIVE_EMOTION', '检测到疑似皱眉或负面表情，请保持放松交流', 2)
        }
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
      :status="status"
      :mouth-level="mouthLevel"
      :pose="pose"
      :motion-active="motionActive"
    />

    <RealDigitalHuman
      v-else-if="mode === 'REAL'"
      :speaking="speaking"
      :status="status"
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
