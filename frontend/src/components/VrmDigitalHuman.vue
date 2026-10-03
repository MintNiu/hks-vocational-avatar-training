<script setup>
import * as THREE from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'

const props = defineProps({
  mode: { type: String, default: '2D' },
  speaking: { type: Boolean, default: false },
  status: { type: String, default: 'idle' },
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
  'hips', 'head', 'neck', 'spine', 'chest', 'leftHand', 'rightHand',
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
  if (!props.motionActive || pose.length < 29 || !vrm) {
    if (props.motionActive && vrm) restoreBonePose(delta)
    if (vrm) {
      vrm.scene.position.x = THREE.MathUtils.lerp(vrm.scene.position.x, baseSceneX, alpha)
      vrm.scene.position.z = THREE.MathUtils.lerp(vrm.scene.position.z, baseSceneZ, alpha)
    }
    return
  }
  // 老师介入时先向 VRM 原始姿态收敛，再叠加老师的目标角度；AI 待机由
  // applyAiMotion 自己完成平滑归位，避免每帧先恢复 T-Pose 导致动作僵硬。
  restoreBonePose(delta)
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

function idleBoneTarget(name, offsets, alpha) {
  const bone = getBone(name)
  const base = baseBoneRotations.get(name)
  if (!bone || !base) return
  smoothBoneRotation(bone, {
    x: base.x + (offsets.x || 0),
    y: base.y + (offsets.y || 0),
    z: base.z + (offsets.z || 0)
  }, alpha)
}

function positiveWave(value) {
  return Math.pow(Math.max(0, Math.sin(value)), 2)
}

// AI 动作模式不申请摄像头。数字人采用“自然待机 + 播报手势”两层动作组：
// 待机时呼吸、重心、视线和手腕都有异步微动，播报时再加入分段抬手/点头，
// 让模型脱离 VRM 默认 T-Pose，同时保留老师介入后的平滑归位。
function applyAiMotion(elapsed, delta = 1 / 60) {
  // 姿态连续有效时由老师通道独占骨骼；姿态丢失后允许 AI 待机接管，
  // 避免老师离开镜头时 VRM 停在最后一帧动作上。
  const requiredPosePoints = [0, 11, 12, 23, 24]
  const hasTeacherPose = props.motionActive
    && smoothedPose.length >= 29
    && requiredPosePoints.every(index => (smoothedPose[index]?.visibility ?? 0) >= .38)
  if (hasTeacherPose || !vrm) return
  const alpha = 1 - Math.exp(-9 * Math.max(delta, 0.001))
  const phase = props.speaking || props.status === 'speaking' ? 'speaking' : props.status
  const listening = phase === 'listening'
  const thinking = phase === 'thinking' || phase === 'preparing' || phase === 'responding'
  const waitingPlay = phase === 'waitingPlay'
  const error = phase === 'error'
  const breath = Math.sin(elapsed * 1.15)
  const sway = Math.sin(elapsed * .52)
  const leftArmSway = Math.sin(elapsed * .78 + .55)
  const rightArmSway = Math.sin(elapsed * .78 - .35)
  const talking = phase === 'speaking' ? 1 : thinking ? .68 : listening ? .35 : .18
  // 播报时两侧轮流承担手势，形成“解释/回应”的节奏；未播报时只保留很小
  // 的手臂回弹，避免模型像木偶一样左右同步摆动。
  const rightGesture = phase === 'speaking' ? positiveWave(elapsed * 1.08 + .45) : 0
  const leftGesture = phase === 'speaking' ? positiveWave(elapsed * 1.08 + 2.55) : 0
  const thinkingPulse = thinking ? positiveWave(elapsed * 1.32 + .8) : 0
  const nod = Math.sin(elapsed * (phase === 'speaking' ? 2.45 : listening ? .95 : .72)) * (.026 + .012 * talking)

  idleBoneTarget('hips', { x: breath * .008, z: sway * .018 }, alpha)
  idleBoneTarget('spine', { x: breath * .018, z: sway * .018 }, alpha)
  idleBoneTarget('chest', { x: breath * .026, y: sway * .012, z: sway * .028 }, alpha)
  idleBoneTarget('neck', { x: nod * .35, y: Math.sin(elapsed * .39 + 1) * .018, z: Math.sin(elapsed * .55) * .014 }, alpha)
  idleBoneTarget('head', {
    x: nod + Math.sin(elapsed * .47) * .028 - thinkingPulse * .035,
    y: Math.sin(elapsed * .33 + .8) * .075 + (rightGesture - leftGesture) * .025 + (listening ? .045 : 0),
    z: Math.sin(elapsed * .58 + .5) * .022
  }, alpha)

  // VRM 默认手臂是水平 T-Pose：左臂向下为正 Z，右臂向下为负 Z。
  // 约 50° 的基础下垂加轻微不对称摆动，落在自然站姿而不是 T-Pose。
  idleBoneTarget('leftUpperArm', {
    x: .045 + leftGesture * -.14 + thinkingPulse * .08,
    z: .86 + leftArmSway * .045 - leftGesture * .36 + (listening ? .06 : 0)
  }, alpha)
  idleBoneTarget('leftLowerArm', {
    x: -.03 + leftGesture * .08 + thinkingPulse * .12,
    z: .28 - leftArmSway * .055 - leftGesture * .2 + thinkingPulse * .08
  }, alpha)
  idleBoneTarget('rightUpperArm', {
    x: -.06 + rightGesture * .13 + thinkingPulse * -.05,
    z: -.9 + rightArmSway * .05 + rightGesture * .42 + (listening ? -.05 : 0)
  }, alpha)
  idleBoneTarget('rightLowerArm', {
    x: .035 - rightGesture * .07 + thinkingPulse * .07,
    z: -.31 - rightArmSway * .06 - rightGesture * .22 + thinkingPulse * -.05
  }, alpha)
  idleBoneTarget('leftHand', { y: Math.sin(elapsed * 1.1 + .4) * .06, z: leftGesture * -.16 + thinkingPulse * -.08 }, alpha)
  idleBoneTarget('rightHand', { y: Math.sin(elapsed * 1.1 + 2.1) * .06, z: rightGesture * .16 + thinkingPulse * .08 }, alpha)

  const footShift = sway * .012
  idleBoneTarget('leftUpperLeg', { z: footShift, x: Math.max(0, -sway) * .012 }, alpha)
  idleBoneTarget('rightUpperLeg', { z: footShift, x: Math.max(0, sway) * -.012 }, alpha)
  idleBoneTarget('leftLowerLeg', { x: Math.max(0, -sway) * .018 }, alpha)
  idleBoneTarget('rightLowerLeg', { x: Math.max(0, sway) * .018 }, alpha)

  const positionAlpha = 1 - Math.exp(-5 * Math.max(delta, 0.001))
  const targetX = baseSceneX + sway * .012
  const targetZ = baseSceneZ + Math.sin(elapsed * .42 + 1.1) * .006
  vrm.scene.position.x = THREE.MathUtils.lerp(vrm.scene.position.x, targetX, positionAlpha)
  vrm.scene.position.z = THREE.MathUtils.lerp(vrm.scene.position.z, targetZ, positionAlpha)

  // 等待播放或错误状态保持可见但收敛的安静姿态，避免“准备中”仍大幅挥手。
  if (waitingPlay || error) {
    idleBoneTarget('head', { x: error ? -.035 : .012, y: error ? -.045 : 0, z: 0 }, alpha)
    idleBoneTarget('leftUpperArm', { x: 0, z: .72 }, alpha)
    idleBoneTarget('rightUpperArm', { x: 0, z: -.72 }, alpha)
  }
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
