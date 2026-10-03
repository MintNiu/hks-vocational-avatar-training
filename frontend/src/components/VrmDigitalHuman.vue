<script setup>
import * as THREE from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  mode: { type: String, default: '2D' },
  speaking: { type: Boolean, default: false },
  pose: { type: Array, default: () => [] },
  motionActive: { type: Boolean, default: false },
  mouthLevel: { type: Number, default: 0 }
})

const canvasRef = ref(null)
const loading = ref(true)
const loadError = ref('')
let renderer
let scene
let camera
let vrm
let animationFrame
let resizeObserver
let clock
let baseY = 0
let baseSceneX = 0
let baseSceneZ = 0
let lastBlinkAt = 0
let blinkUntil = 0
let smoothedPose = []
let poseLostFrames = 0
const baseBoneRotations = new Map()
const POSE_BONES = [
  'head', 'neck', 'spine', 'chest',
  'leftUpperArm', 'leftLowerArm', 'rightUpperArm', 'rightLowerArm',
  'leftUpperLeg', 'leftLowerLeg', 'rightUpperLeg', 'rightLowerLeg'
]

function createCamera(width, height) {
  const aspect = Math.max(width / Math.max(height, 1), .5)
  if (props.mode === '2D') {
    camera = new THREE.OrthographicCamera(-1.18 * aspect, 1.18 * aspect, 1.18, -1.18, .1, 20)
    camera.position.set(0, 1.12, 4)
  } else {
    // Keep the head and shoulders in frame even for the taller VRoid rig.
    // The tighter REAL lens still feels like a portrait, while 3D leaves
    // enough room for the holographic ring and upper body.
    camera = new THREE.PerspectiveCamera(props.mode === 'REAL' ? 30 : 32, aspect, .1, 20)
    camera.position.set(0, 1.16, props.mode === 'REAL' ? 3.85 : 3.95)
  }
  // The CC0 VRM assets are authored with their feet around Y=0. Keep the
  // camera focused on the chest instead of using a fixed upper-body offset.
  // This also prevents a model with a different rig height from falling
  // below the viewport.
  camera.lookAt(0, 1.02, 0)
}

function resize() {
  if (!renderer || !canvasRef.value) return
  const width = canvasRef.value.clientWidth || 220
  const height = canvasRef.value.clientHeight || 250
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
  renderer.setSize(width, height, false)
  createCamera(width, height)
}

function applyMode() {
  if (!renderer || !canvasRef.value) return
  resize()
  if (vrm) vrm.scene.rotation.y = props.mode === '2D' ? Math.PI : Math.PI + .08
}

function setExpression(name, value) {
  vrm?.expressionManager?.setValue(name, value)
}

function updateExpressions(elapsed) {
  if (!vrm?.expressionManager) return
  const blinkGap = props.mode === '2D' ? 5.2 : 5.8
  if (!blinkUntil && elapsed - lastBlinkAt > blinkGap) {
    lastBlinkAt = elapsed
    blinkUntil = elapsed + .14
  }
  setExpression('blink', blinkUntil && elapsed < blinkUntil ? 1 : 0)
  if (blinkUntil && elapsed >= blinkUntil) blinkUntil = 0
  // 有真实音频能量时用能量驱动口型；浏览器语音或动作演示没有能量时
  // 仍保留轻微的节奏动画，避免数字人在播报时完全静止。
  const mouth = props.speaking
    ? (props.mouthLevel > .02 ? .12 + props.mouthLevel * .88 : .28 + Math.abs(Math.sin(elapsed * 14)) * .58)
    : 0
  setExpression('aa', mouth)
  setExpression('ih', props.speaking ? Math.abs(Math.sin(elapsed * 9)) * .2 : 0)
}

function getBone(name) {
  return vrm?.humanoid?.getNormalizedBoneNode(name)
}

function captureBaseBoneRotations() {
  baseBoneRotations.clear()
  POSE_BONES.forEach(name => {
    const bone = getBone(name)
    if (bone) baseBoneRotations.set(name, bone.rotation.clone())
  })
}

function smoothBoneRotation(bone, target, alpha) {
  if (!bone) return
  bone.rotation.x = THREE.MathUtils.lerp(bone.rotation.x, target.x, alpha)
  bone.rotation.y = THREE.MathUtils.lerp(bone.rotation.y, target.y, alpha)
  bone.rotation.z = THREE.MathUtils.lerp(bone.rotation.z, target.z, alpha)
}

function restoreBonePose(delta = 1 / 60) {
  const alpha = 1 - Math.exp(-12 * Math.max(delta, 0.001))
  baseBoneRotations.forEach((rotation, name) => {
    const bone = getBone(name)
    if (!bone) return
    smoothBoneRotation(bone, rotation, alpha)
  })
}

function smoothTeacherPose() {
  const target = props.motionActive && props.pose?.length >= 29 ? props.pose : []
  if (!target.length) {
    // 保留约 200ms 的最后姿态，避免 MediaPipe 20FPS 丢一帧时数字人瞬间
    // 收回默认姿态；超过窗口后再平滑回到 AI 姿态。
    poseLostFrames += 1
    if (poseLostFrames > 12) smoothedPose = []
    return smoothedPose
  }
  poseLostFrames = 0
  if (smoothedPose.length !== target.length) {
    smoothedPose = target.map(point => ({
      x: Number(point.x) || 0,
      y: Number(point.y) || 0,
      z: Number(point.z) || 0,
      visibility: Number.isFinite(point.visibility) ? point.visibility : 1
    }))
    return smoothedPose
  }
  // MediaPipe 20 FPS 输出与 Three.js 60 FPS 渲染之间做短时插值。低置信度
  // 关键点慢一些，高置信度关键点快一些，兼顾稳定性和跟手性。
  target.forEach((point, index) => {
    const current = smoothedPose[index]
    const visibility = Number.isFinite(point.visibility) ? point.visibility : 1
    const alpha = .2 + Math.max(0, Math.min(1, visibility)) * .28
    current.x += ((Number(point.x) || 0) - current.x) * alpha
    current.y += ((Number(point.y) || 0) - current.y) * alpha
    current.z += ((Number(point.z) || 0) - current.z) * alpha
    current.visibility += (visibility - current.visibility) * alpha
  })
  return smoothedPose
}

function posePoint(index, pose = smoothedPose) {
  const point = pose?.[index]
  if (!point || (point.visibility ?? 1) < .38) return null
  // MediaPipe 使用原始摄像头坐标：x 向右、y 向下。数字人面向观众，
  // 因此左右必须镜像；统一后 11 号左肩会落在数字人的左侧。
  return { x: 1 - point.x, y: 1 - point.y, z: Number(point.z) || 0 }
}

function pointDistance(first, second) {
  if (!first || !second) return 0
  return Math.hypot(second.x - first.x, second.y - first.y)
}

function angleDelta(current, rest) {
  let delta = current - rest
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

function applyLimbRotation(name, start, end, restAngle, scale, limit = 1.35, alpha, pose) {
  const from = posePoint(start, pose)
  const to = posePoint(end, pose)
  const base = baseBoneRotations.get(name)
  const bone = getBone(name)
  if (!from || !to || !base || !bone) return
  const targetAngle = Math.atan2(to.y - from.y, to.x - from.x)
  const delta = Math.max(-limit, Math.min(limit, angleDelta(targetAngle, restAngle) * scale))
  const targetRotation = base.clone()
  targetRotation.z += delta
  smoothBoneRotation(bone, targetRotation, alpha)
}

function applyTeacherPose(pose = smoothedPose, delta = 1 / 60) {
  const alpha = 1 - Math.exp(-14 * Math.max(delta, 0.001))
  // 无论当前帧是否完整，先向 VRM 原始姿态收敛，再叠加老师的目标角度。
  // 这样切换老师介入/AI 时不会残留上一种动作。
  restoreBonePose(delta)
  if (!props.motionActive || pose.length < 29 || !vrm) {
    if (vrm) {
      vrm.scene.position.x = THREE.MathUtils.lerp(vrm.scene.position.x, baseSceneX, alpha)
      vrm.scene.position.z = THREE.MathUtils.lerp(vrm.scene.position.z, baseSceneZ, alpha)
    }
    return
  }
  const nose = posePoint(0, pose)
  const leftShoulder = posePoint(11, pose)
  const rightShoulder = posePoint(12, pose)
  const leftHip = posePoint(23, pose)
  const rightHip = posePoint(24, pose)
  if (!nose || !leftShoulder || !rightShoulder || !leftHip || !rightHip) {
    return
  }

  const shoulderMid = { x: (leftShoulder.x + rightShoulder.x) / 2, y: (leftShoulder.y + rightShoulder.y) / 2 }
  const hipMid = { x: (leftHip.x + rightHip.x) / 2, y: (leftHip.y + rightHip.y) / 2 }
  const shoulderWidth = Math.max(pointDistance(leftShoulder, rightShoulder), .08)
  const spine = getBone('spine')
  const chest = getBone('chest')
  const head = getBone('head')
  const spineBase = baseBoneRotations.get('spine')
  const chestBase = baseBoneRotations.get('chest')
  const headBase = baseBoneRotations.get('head')
  const lean = THREE.MathUtils.clamp((shoulderMid.x - hipMid.x) / shoulderWidth * -0.22, -.42, .42)
  const shoulderTilt = THREE.MathUtils.clamp(
    Math.atan2(rightShoulder.y - leftShoulder.y, rightShoulder.x - leftShoulder.x),
    -.55,
    .55
  )
  if (spine && spineBase) smoothBoneRotation(spine, { x: spineBase.x, y: spineBase.y, z: spineBase.z + lean * .55 }, alpha)
  if (chest && chestBase) smoothBoneRotation(chest, { x: chestBase.x, y: chestBase.y, z: chestBase.z + lean + shoulderTilt * .45 }, alpha)
  if (head && headBase) {
    const yaw = THREE.MathUtils.clamp((nose.x - shoulderMid.x) / shoulderWidth * .48, -.55, .55)
    const pitch = THREE.MathUtils.clamp((nose.y - shoulderMid.y) / shoulderWidth * .34, -.38, .38)
    smoothBoneRotation(head, { x: headBase.x + pitch, y: headBase.y + yaw, z: headBase.z - shoulderTilt * .35 }, alpha)
  }

  // 33 点姿态骨架中：11/12 肩、13/14 肘、15/16 腕、23/24 髋、25/26 膝、27/28 踝。
  applyLimbRotation('leftUpperArm', 11, 13, Math.PI, .72, 1.35, alpha, pose)
  applyLimbRotation('leftLowerArm', 13, 15, Math.PI, .72, 1.35, alpha, pose)
  applyLimbRotation('rightUpperArm', 12, 14, 0, .72, 1.35, alpha, pose)
  applyLimbRotation('rightLowerArm', 14, 16, 0, .72, 1.35, alpha, pose)
  applyLimbRotation('leftUpperLeg', 23, 25, -Math.PI / 2, .55, .95, alpha, pose)
  applyLimbRotation('leftLowerLeg', 25, 27, -Math.PI / 2, .55, .95, alpha, pose)
  applyLimbRotation('rightUpperLeg', 24, 26, -Math.PI / 2, .55, .95, alpha, pose)
  applyLimbRotation('rightLowerLeg', 26, 28, -Math.PI / 2, .55, .95, alpha, pose)

  // 保留轻微横向位移，让老师左右移动时数字人有位置反馈；位移限幅避免
  // 姿态点瞬时异常把模型拖出卡片。
  const centerX = (hipMid.x + shoulderMid.x) / 2
  const centerZ = (Number(leftHip.z) + Number(rightHip.z)) / 2
  const targetX = baseSceneX + THREE.MathUtils.clamp((centerX - .5) * .42, -.18, .18)
  const targetZ = baseSceneZ + THREE.MathUtils.clamp(-centerZ * .16, -.08, .08)
  vrm.scene.position.x = THREE.MathUtils.lerp(vrm.scene.position.x, targetX, alpha)
  vrm.scene.position.z = THREE.MathUtils.lerp(vrm.scene.position.z, targetZ, alpha)
}

// AI 动作模式不申请摄像头，使用播报节奏驱动轻微点头和身体呼吸，让回复有可见反馈。
function applyAiMotion(elapsed, delta = 1 / 60) {
  if (props.motionActive || !vrm) return
  const head = getBone('head')
  const neck = getBone('neck')
  const chest = getBone('chest')
  const leftUpperArm = getBone('leftUpperArm')
  const leftLowerArm = getBone('leftLowerArm')
  const rightUpperArm = getBone('rightUpperArm')
  const rightLowerArm = getBone('rightLowerArm')
  const leftUpperLeg = getBone('leftUpperLeg')
  const leftLowerLeg = getBone('leftLowerLeg')
  const rightUpperLeg = getBone('rightUpperLeg')
  const rightLowerLeg = getBone('rightLowerLeg')
  const headBase = baseBoneRotations.get('head')
  const neckBase = baseBoneRotations.get('neck')
  const chestBase = baseBoneRotations.get('chest')
  const leftUpperBase = baseBoneRotations.get('leftUpperArm')
  const leftLowerBase = baseBoneRotations.get('leftLowerArm')
  const rightUpperBase = baseBoneRotations.get('rightUpperArm')
  const rightLowerBase = baseBoneRotations.get('rightLowerArm')
  const leftUpperLegBase = baseBoneRotations.get('leftUpperLeg')
  const leftLowerLegBase = baseBoneRotations.get('leftLowerLeg')
  const rightUpperLegBase = baseBoneRotations.get('rightUpperLeg')
  const rightLowerLegBase = baseBoneRotations.get('rightLowerLeg')
  const level = props.speaking ? 1 : .32
  const nod = Math.sin(elapsed * (props.speaking ? 2.7 : 1.25)) * .035 * level
  // VRM 的部分模型四肢默认接近垂直，给肩膀和前臂加入反向小幅手势，
  // 让 AI 模式也有可见的四肢反馈，而不是只有头部点动。
  const gesture = Math.sin(elapsed * (props.speaking ? 3.1 : 1.15)) * .16 * level
  const gait = Math.sin(elapsed * (props.speaking ? 3.8 : 1.45)) * .1 * level
  if (head && headBase) {
    head.rotation.x = headBase.x + nod
    head.rotation.z = headBase.z + Math.sin(elapsed * .9) * .018 * level
  }
  if (neck && neckBase) neck.rotation.x = neckBase.x + nod * .35
  if (chest && chestBase) chest.rotation.y = chestBase.y + Math.sin(elapsed * 1.3) * .012 * level
  if (leftUpperArm && leftUpperBase) leftUpperArm.rotation.z = leftUpperBase.z + gesture
  if (leftLowerArm && leftLowerBase) leftLowerArm.rotation.z = leftLowerBase.z - gesture * 1.4
  if (rightUpperArm && rightUpperBase) rightUpperArm.rotation.z = rightUpperBase.z - gesture
  if (rightLowerArm && rightLowerBase) rightLowerArm.rotation.z = rightLowerBase.z + gesture * 1.4
  if (leftUpperLeg && leftUpperLegBase) {
    leftUpperLeg.rotation.z = leftUpperLegBase.z + gait
    leftUpperLeg.rotation.x = leftUpperLegBase.x + gait * .35
  }
  if (leftLowerLeg && leftLowerLegBase) {
    leftLowerLeg.rotation.z = leftLowerLegBase.z - gait * 1.2
    leftLowerLeg.rotation.x = leftLowerLegBase.x - gait * .28
  }
  if (rightUpperLeg && rightUpperLegBase) {
    rightUpperLeg.rotation.z = rightUpperLegBase.z - gait
    rightUpperLeg.rotation.x = rightUpperLegBase.x - gait * .35
  }
  if (rightLowerLeg && rightLowerLegBase) {
    rightLowerLeg.rotation.z = rightLowerLegBase.z + gait * 1.2
    rightLowerLeg.rotation.x = rightLowerLegBase.x + gait * .28
  }
  const resetAlpha = 1 - Math.exp(-10 * Math.max(delta, 0.001))
  vrm.scene.position.x = THREE.MathUtils.lerp(vrm.scene.position.x, baseSceneX, resetAlpha)
  vrm.scene.position.z = THREE.MathUtils.lerp(vrm.scene.position.z, baseSceneZ, resetAlpha)
}

function animate() {
  animationFrame = requestAnimationFrame(animate)
  const delta = clock.getDelta()
  const elapsed = clock.elapsedTime
  if (vrm) {
    vrm.scene.position.y = baseY + Math.sin(elapsed * 1.3) * .018
    const pose = smoothTeacherPose()
    applyTeacherPose(pose, delta)
    applyAiMotion(elapsed, delta)
    updateExpressions(elapsed)
    vrm.update(delta)
  }
  renderer?.render(scene, camera)
}

async function loadAvatar() {
  loading.value = true
  loadError.value = ''
  const loader = new GLTFLoader()
  loader.register(parser => new VRMLoaderPlugin(parser))
  try {
    const gltf = await loader.loadAsync('/assets/avatar-anime-girl.vrm')
    vrm = gltf.userData.vrm
    if (!vrm) throw new Error('VRM 模型未提供可用的人形数据')
    VRMUtils.rotateVRM0(vrm)
    vrm.scene.rotation.y = Math.PI
    vrm.scene.scale.setScalar(1.3)
    const box = new THREE.Box3().setFromObject(vrm.scene)
    // Align the lowest visible vertex to the stage floor. Centering the
    // whole box around zero makes some VRM rigs disappear below the camera.
    baseY = -box.min.y + .02
    baseSceneX = vrm.scene.position.x
    baseSceneZ = vrm.scene.position.z
    vrm.scene.position.y = baseY
    scene.add(vrm.scene)
    captureBaseBoneRotations()
    loading.value = false
    applyMode()
  } catch (error) {
    loadError.value = 'VRM 模型加载失败，请检查本地模型文件'
    loading.value = false
    console.error(error)
  }
}

onMounted(async () => {
  const canvas = canvasRef.value
  renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true })
  renderer.outputColorSpace = THREE.SRGBColorSpace
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.1
  scene = new THREE.Scene()
  scene.add(new THREE.HemisphereLight(0xbcdcff, 0x071426, 1.8))
  const keyLight = new THREE.DirectionalLight(0xc7fbff, 2.4)
  keyLight.position.set(1.4, 2.8, 3.2)
  scene.add(keyLight)
  const rimLight = new THREE.DirectionalLight(0x7888ff, 1.9)
  rimLight.position.set(-2.4, 1.3, -1.8)
  scene.add(rimLight)
  clock = new THREE.Clock()
  resizeObserver = new ResizeObserver(resize)
  resizeObserver.observe(canvas)
  resize()
  await loadAvatar()
  animate()
})

watch(() => props.mode, applyMode)

onBeforeUnmount(() => {
  if (animationFrame) cancelAnimationFrame(animationFrame)
  resizeObserver?.disconnect()
  if (vrm) VRMUtils.deepDispose(vrm.scene)
  renderer?.dispose()
})
</script>

<template>
  <div class="vrm-human-shell" :class="['vrm-mode-' + mode.toLowerCase(), { 'is-speaking': speaking }]">
    <canvas ref="canvasRef" class="vrm-human-canvas" aria-hidden="true"></canvas>
    <div v-if="loading" class="vrm-human-status">正在载入 CC0 VRM 数字人…</div>
    <div v-if="loadError" class="vrm-human-status is-error">{{ loadError }}</div>
    <div class="vrm-human-rim"></div>
  </div>
</template>
