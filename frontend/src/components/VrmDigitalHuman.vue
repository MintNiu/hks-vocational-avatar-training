<script setup>
import * as THREE from 'three'
import { GLTFLoader } from 'three/addons/loaders/GLTFLoader.js'
import { VRMLoaderPlugin, VRMUtils } from '@pixiv/three-vrm'
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import {
  claspTarget,
  distance3,
  getPosePoint,
  mapRelative,
  midpoint3,
  solveTwoBone,
  vectorToObject
} from '../motion/poseRetargeting.js'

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
const baseBoneWorldPositions = new Map()
const baseBoneWorldDirections = new Map()
const baseBoneWorldQuaternions = new Map()
const POSE_BONES = [
  'hips', 'head', 'neck', 'spine', 'chest', 'leftHand', 'rightHand',
  'leftUpperArm', 'leftLowerArm', 'rightUpperArm', 'rightLowerArm',
  'leftUpperLeg', 'leftLowerLeg', 'rightUpperLeg', 'rightLowerLeg',
  'leftFoot', 'rightFoot', 'leftToes', 'rightToes'
]
// 部分 VRM 的 normalized bone 节点不把下一级骨骼挂在 children 上，不能
// 依赖 children 推断骨骼轴。用 humanoid 标准名称明确建立 rest 链。
const REST_CHILD_BONES = {
  hips: 'spine',
  spine: 'chest',
  chest: 'neck',
  neck: 'head',
  leftUpperArm: 'leftLowerArm',
  leftLowerArm: 'leftHand',
  rightUpperArm: 'rightLowerArm',
  rightLowerArm: 'rightHand',
  leftUpperLeg: 'leftLowerLeg',
  leftLowerLeg: 'leftFoot',
  leftFoot: 'leftToes',
  rightUpperLeg: 'rightLowerLeg',
  rightLowerLeg: 'rightFoot',
  rightFoot: 'rightToes'
}

// 腿部姿态使用独立的短时跟踪器。摄像头中脚踝很容易被桌面、衣物或画面
// 边缘遮挡，直接把这一帧清零会造成腿脚突然弹回 T-Pose；保留最近一次可信
// 位置，并在很短的窗口内逐渐降低影响，可以让动作连续而不拖影。
const legTrackers = {
  left: { ankle: null, ankleLoss: 0, toe: null, toeLoss: 0 },
  right: { ankle: null, ankleLoss: 0, toe: null, toeLoss: 0 }
}
let poseDepthReference = null
const claspBlendState = { value: 0 }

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
  baseBoneWorldPositions.clear()
  baseBoneWorldDirections.clear()
  baseBoneWorldQuaternions.clear()
  vrm?.scene?.updateMatrixWorld(true)
  POSE_BONES.forEach(name => {
    const bone = getBone(name)
    if (!bone) return
    baseBoneRotations.set(name, bone.rotation.clone())
    const position = new THREE.Vector3()
    const quaternion = new THREE.Quaternion()
    bone.getWorldPosition(position)
    bone.getWorldQuaternion(quaternion)
    baseBoneWorldPositions.set(name, position)
    baseBoneWorldQuaternions.set(name, quaternion)
    const child = REST_CHILD_BONES[name] ? getBone(REST_CHILD_BONES[name]) : null
    const childPosition = new THREE.Vector3()
    if (child) child.getWorldPosition(childPosition)
    else childPosition.copy(position).add(new THREE.Vector3(0, -1, 0).applyQuaternion(quaternion))
    baseBoneWorldDirections.set(name, childPosition.sub(position).normalize())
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
      visibility: Number.isFinite(point.visibility) ? point.visibility : 1,
      aspect: Number(point.aspect) || 16 / 9,
      world: point.world ? {
        x: Number(point.world.x) || 0,
        y: Number(point.world.y) || 0,
        z: Number(point.world.z) || 0,
        visibility: Number.isFinite(point.world.visibility) ? point.world.visibility : 1
      } : null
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
    current.aspect = Number(point.aspect) || current.aspect || 16 / 9
    if (point.world) {
      const worldVisibility = Number.isFinite(point.world.visibility) ? point.world.visibility : visibility
      current.world ||= { x: 0, y: 0, z: 0, visibility: worldVisibility }
      current.world.x += ((Number(point.world.x) || 0) - current.world.x) * alpha
      current.world.y += ((Number(point.world.y) || 0) - current.world.y) * alpha
      current.world.z += ((Number(point.world.z) || 0) - current.world.z) * alpha
      current.world.visibility += (worldVisibility - current.world.visibility) * alpha
    } else {
      current.world = null
    }
  })
  return smoothedPose
}

function posePoint(index, pose = smoothedPose, minVisibility = .38) {
  const point = pose?.[index]
  if (!point || (point.visibility ?? 1) < minVisibility) return null
  // MediaPipe 使用原始摄像头坐标：x 向右、y 向下。这里仅把坐标转换成
  // 数字人使用的镜像屏幕坐标；VRM 的目标骨骼侧在调用处再按场景旋转修正。
  return { x: 1 - point.x, y: 1 - point.y, z: Number(point.z) || 0 }
}

function pointDistance(first, second) {
  if (!first || !second) return 0
  return Math.hypot(second.x - first.x, second.y - first.y)
}

function resetLegTrackers() {
  Object.values(legTrackers).forEach(tracker => {
    tracker.ankle = null
    tracker.ankleLoss = 0
    tracker.toe = null
    tracker.toeLoss = 0
  })
}

function smoothTrackedPoint(previous, next, alpha = .38) {
  if (!next) return previous
  if (!previous) return { ...next }
  return {
    x: THREE.MathUtils.lerp(previous.x, next.x, alpha),
    y: THREE.MathUtils.lerp(previous.y, next.y, alpha),
    z: THREE.MathUtils.lerp(previous.z, next.z, alpha)
  }
}

/**
 * 取得一条可用于 IK 近似的腿部链。脚踝短时不可见时优先沿上腿方向外推，
 * 并在可用时叠加上一帧的脚踝位置；这样抬腿、屈膝和迈步不会因一个低置信度
 * 关键点把整条腿复位。这里的估计点只参与渲染，不会写回姿态采集数据。
 */
function resolveLegChain(side, delta, shoulderWidth, pose) {
  const isLeft = side === 'left'
  const tracker = legTrackers[side]
  const hip = posePoint(isLeft ? 23 : 24, pose, .38)
  const knee = posePoint(isLeft ? 25 : 26, pose, .3)
  if (!hip || !knee) {
    tracker.ankleLoss += delta
    tracker.toeLoss += delta
    return null
  }

  const ankleIndex = isLeft ? 27 : 28
  const toeIndex = isLeft ? 31 : 32
  const rawAnkle = posePoint(ankleIndex, pose, .22)
  const rawToe = posePoint(toeIndex, pose, .2)
  const upperLength = Math.max(pointDistance(hip, knee), shoulderWidth * .42)
  const lowerLength = Math.max(upperLength * .92, shoulderWidth * .36)
  let ankle = rawAnkle
  let ankleEstimated = false
  if (rawAnkle) {
    tracker.ankleLoss = 0
    tracker.ankle = smoothTrackedPoint(tracker.ankle, rawAnkle, .46)
    ankle = tracker.ankle
  } else {
    tracker.ankleLoss += delta
    // 约 220ms 的缓存足够跨过一两个 MediaPipe 丢帧，同时不会让模型
    // 长时间粘在旧脚位。超过窗口后用髋-膝方向做保守外推，保持站立稳定。
    const cached = tracker.ankleLoss < .22 ? tracker.ankle : null
    const directionX = knee.x - hip.x
    const directionY = knee.y - hip.y
    const directionZ = knee.z - hip.z
    const directionLength = Math.hypot(directionX, directionY, directionZ) || 1
    const estimate = {
      x: knee.x + directionX / directionLength * lowerLength,
      y: knee.y + directionY / directionLength * lowerLength,
      z: knee.z + directionZ / directionLength * lowerLength * .35
    }
    ankle = cached ? smoothTrackedPoint(cached, estimate, .15) : estimate
    tracker.ankle = ankle
    ankleEstimated = true
  }

  let toe = rawToe
  let toeEstimated = false
  if (rawToe) {
    tracker.toeLoss = 0
    tracker.toe = smoothTrackedPoint(tracker.toe, rawToe, .42)
    toe = tracker.toe
  } else {
    tracker.toeLoss += delta
    const cached = tracker.toeLoss < .18 ? tracker.toe : null
    // MediaPipe 脚尖不可见时，把脚尖放在踝部前下方；只有有真实脚尖时
    // 才增强脚部朝向，避免低置信度 z 抖动传到脚掌。
    const forwardSign = isLeft ? 1 : -1
    const estimate = {
      x: ankle.x + forwardSign * shoulderWidth * .08,
      y: ankle.y - shoulderWidth * .16,
      z: ankle.z - .02
    }
    toe = cached ? smoothTrackedPoint(cached, estimate, .12) : estimate
    tracker.toe = toe
    toeEstimated = true
  }

  return { hip, knee, ankle, toe, ankleEstimated, toeEstimated }
}

/**
 * 腿部是父子骨骼链，膝下方向必须先减去髋-膝方向再写入 lowerLeg 的局部
 * 旋转；否则迈步时会把大腿旋转重复叠加到小腿。z 深度映射到 y 轴只保留
 * 有效关键点和有限幅度，避免用户站立时的深度噪声带来脚底漂移。
 */
function applyLegChainPose(side, chain, shoulderWidth, alpha, targetSide = vrmTargetSide(side)) {
  if (!chain) return
  const targetIsLeft = targetSide === 'left'
  const upperName = targetIsLeft ? 'leftUpperLeg' : 'rightUpperLeg'
  const lowerName = targetIsLeft ? 'leftLowerLeg' : 'rightLowerLeg'
  const footName = targetIsLeft ? 'leftFoot' : 'rightFoot'
  const upperBone = getBone(upperName)
  const lowerBone = getBone(lowerName)
  const footBone = getBone(footName)
  const upperBase = baseBoneRotations.get(upperName)
  const lowerBase = baseBoneRotations.get(lowerName)
  const footBase = baseBoneRotations.get(footName)
  if (!upperBone || !lowerBone || !upperBase || !lowerBase) return

  const upperAngle = Math.atan2(chain.knee.y - chain.hip.y, chain.knee.x - chain.hip.x)
  const lowerAngle = Math.atan2(chain.ankle.y - chain.knee.y, chain.ankle.x - chain.knee.x)
  const restAngle = -Math.PI / 2
  const upperDelta = THREE.MathUtils.clamp(angleDelta(upperAngle, restAngle) * .64, -1.12, 1.12)
  // 小腿角度是相对上腿的局部角度，正负都允许但限制在合理屈膝范围。
  const kneeDelta = THREE.MathUtils.clamp(angleDelta(lowerAngle, upperAngle) * .72, -1.58, 1.58)

  const upperLength = Math.max(pointDistance(chain.hip, chain.knee), shoulderWidth * .4)
  const lowerLength = Math.max(pointDistance(chain.knee, chain.ankle), shoulderWidth * .32)
  const upperDepth = THREE.MathUtils.clamp(
    (chain.knee.z - chain.hip.z) / Math.max(upperLength, .08),
    -.65,
    .65
  )
  const lowerDepth = THREE.MathUtils.clamp(
    (chain.ankle.z - chain.knee.z) / Math.max(lowerLength, .08),
    -.65,
    .65
  )
  const confidenceScale = chain.ankleEstimated ? .58 : .9
  const depthUpper = THREE.MathUtils.clamp(upperDepth * .32 * confidenceScale, -.34, .34)
  const depthLower = THREE.MathUtils.clamp(lowerDepth * .42 * confidenceScale, -.42, .42)

  const upperTarget = upperBase.clone()
  upperTarget.z += upperDelta
  upperTarget.y += depthUpper
  smoothBoneRotation(upperBone, upperTarget, alpha)

  const lowerTarget = lowerBase.clone()
  lowerTarget.z += kneeDelta
  lowerTarget.y += depthLower
  smoothBoneRotation(lowerBone, lowerTarget, alpha)

  if (footBone && footBase) {
    const footAngle = Math.atan2(chain.toe.y - chain.ankle.y, chain.toe.x - chain.ankle.x)
    const footDelta = THREE.MathUtils.clamp(angleDelta(footAngle, lowerAngle) * .38, -.58, .58)
    const footDepth = THREE.MathUtils.clamp(
      ((chain.toe.z - chain.ankle.z) / Math.max(shoulderWidth, .08)) * .28,
      -.28,
      .28
    ) * (chain.toeEstimated ? .45 : .8)
    const footTarget = footBase.clone()
    footTarget.z += footDelta
    footTarget.y += footDepth
    smoothBoneRotation(footBone, footTarget, alpha * .82)
  }
}

function angleDelta(current, rest) {
  let delta = current - rest
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

// VRM 场景加载后会绕 Y 轴旋转 180°。源姿态已经按镜像预览坐标处理，
// 所以这里把源侧映射到相反的 VRM 目标骨骼，保证画面左右和老师预览一致。
function vrmTargetSide(sourceSide) {
  return sourceSide === 'left' ? 'right' : 'left'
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

/**
 * MediaPipe 在双手互相遮挡或贴近身体时，腕部 visibility 可能会降到 0.2
 * 以下。此时仍保留肘部方向，并把缺失的腕部估计到胸前锚点，避免前臂突然
 * 归零。estimated 只用于降低深度映射的力度，不会把它当作真实关键点上报。
 */
function resolveChestWrist(side, shoulder, elbow, shoulderMid, hipMid, shoulderWidth, pose) {
  const wristIndex = side === 'left' ? 15 : 16
  const wrist = posePoint(wristIndex, pose, .16)
  if (wrist) return { point: wrist, estimated: false }
  if (!shoulder || !elbow || !shoulderMid || !hipMid) return null
  // 只在肘部本身已经落入胸口带时估算腕部；手臂抬高或伸向镜头时，腕部
  // 的低置信度不应被误判成“手收在胸前”。
  const chestY = THREE.MathUtils.lerp(shoulderMid.y, hipMid.y, .42)
  const elbowVerticalProximity = THREE.MathUtils.clamp(
    1 - Math.abs(elbow.y - chestY) / Math.max(shoulderWidth * .82, .08),
    0,
    1
  )
  const elbowHorizontalProximity = THREE.MathUtils.clamp(
    1 - Math.abs(elbow.x - shoulderMid.x) / Math.max(shoulderWidth * 1.18, .08),
    0,
    1
  )
  if (elbowVerticalProximity < .18 || elbowHorizontalProximity < .14) return null
  const horizontalSign = side === 'left' ? 1 : -1
  const chestAnchor = {
    x: shoulderMid.x + horizontalSign * shoulderWidth * .08,
    y: THREE.MathUtils.lerp(shoulderMid.y, hipMid.y, .42),
    z: (Number(shoulder.z) + Number(elbow.z)) / 2 - .04
  }
  const dx = chestAnchor.x - elbow.x
  const dy = chestAnchor.y - elbow.y
  const length = Math.max(pointDistance(shoulder, elbow) * .76, shoulderWidth * .22)
  const distance = Math.hypot(dx, dy) || 1
  return {
    point: {
      x: elbow.x + dx / distance * length,
      y: elbow.y + dy / distance * length,
      z: chestAnchor.z
    },
    estimated: true
  }
}

/**
 * 抱拳/双手合十需要一个共同的手部目标。分别把两只手拉向胸口会让
 * 前臂停在两侧，无法真正汇聚；这里根据双腕间距和胸口带位置生成共享
 * handTarget，再交给两侧各自的肩-肘-腕链路解算。
 */
function resolveClaspTarget(leftWrist, rightWrist, shoulderMid, hipMid, shoulderWidth) {
  if (!leftWrist?.point || !rightWrist?.point) {
    claspBlendState.value *= .82
    return null
  }
  const left = leftWrist.point
  const right = rightWrist.point
  const chestY = THREE.MathUtils.lerp(shoulderMid.y, hipMid.y, .42)
  const midpoint = {
    x: (left.x + right.x) / 2,
    y: (left.y + right.y) / 2,
    z: Math.min(left.z, right.z) - .035
  }
  const gap = pointDistance(left, right) / Math.max(shoulderWidth, .08)
  const centerDistance = Math.hypot(
    (midpoint.x - shoulderMid.x) / Math.max(shoulderWidth, .08),
    (midpoint.y - chestY) / Math.max(shoulderWidth, .08)
  )
  const gather = THREE.MathUtils.clamp(1 - gap / .68, 0, 1)
  const chestProximity = THREE.MathUtils.clamp(1 - centerDistance / .72, 0, 1)
  const vertical = THREE.MathUtils.clamp(1 - Math.abs(midpoint.y - chestY) / Math.max(shoulderWidth * .72, .08), 0, 1)
  const targetBlend = THREE.MathUtils.clamp(gather * (.62 + chestProximity * .22) * vertical, 0, 1)
  const previous = claspBlendState.value
  claspBlendState.value = previous + (targetBlend - previous) * (targetBlend > previous ? .28 : .16)
  if (claspBlendState.value < .08) return null
  const pull = claspBlendState.value * .32
  return {
    blend: claspBlendState.value,
    point: {
      x: THREE.MathUtils.lerp(midpoint.x, shoulderMid.x, pull),
      y: THREE.MathUtils.lerp(midpoint.y, chestY, pull),
      z: midpoint.z
    }
  }
}

/**
 * 处理“手在胸前”的特殊姿态。
 *
 * 这类姿态同时具备三个信号：腕部向躯干中心收拢、腕部位于肩髋之间、腕部
 * 相对肩部更靠近摄像头。单独用 x/y 角度会丢掉第三个信号，所以这里使用
 * wrist-elbow-shoulder 的折叠关系，再用 MediaPipe z 映射到 VRM 的局部 y 轴。
 */
function applyChestArmPose(side, shoulder, elbow, wristInfo, shoulderMid, hipMid, shoulderWidth, alpha, targetSide = vrmTargetSide(side), claspTarget = null) {
  if (!shoulder || !elbow || !wristInfo?.point) return
  const wrist = wristInfo.point
  const target = claspTarget?.point
    ? {
        x: THREE.MathUtils.lerp(wrist.x, claspTarget.point.x, claspTarget.blend),
        y: THREE.MathUtils.lerp(wrist.y, claspTarget.point.y, claspTarget.blend),
        z: THREE.MathUtils.lerp(wrist.z, claspTarget.point.z, claspTarget.blend)
      }
    : wrist
  const horizontalSign = side === 'left' ? 1 : -1
  const upperName = targetSide === 'left' ? 'leftUpperArm' : 'rightUpperArm'
  const lowerName = targetSide === 'left' ? 'leftLowerArm' : 'rightLowerArm'
  const upperBase = baseBoneRotations.get(upperName)
  const lowerBase = baseBoneRotations.get(lowerName)
  const upperBone = getBone(upperName)
  const lowerBone = getBone(lowerName)
  if (!upperBase || !lowerBase || !upperBone || !lowerBone) return

  const upperAngle = Math.atan2(elbow.y - shoulder.y, elbow.x - shoulder.x)
  const upperRest = targetSide === 'left' ? Math.PI : 0
  const upperDelta = THREE.MathUtils.clamp(angleDelta(upperAngle, upperRest) * .84, -1.52, 1.52)
  const forearmAngle = Math.atan2(target.y - elbow.y, target.x - elbow.x)
  const relative = angleDelta(forearmAngle, upperAngle)
  const lowerDelta = THREE.MathUtils.clamp(relative * .9, -1.85, 1.85)

  // wrist 靠近躯干中心的比例。即使腕部被遮挡，resolveChestWrist 的估计点也
  // 会给出稳定的 inward 值，让模型先保持收臂，再等待真实 wrist 恢复。
  const inward = THREE.MathUtils.clamp(
    ((target.x - shoulder.x) * horizontalSign) / Math.max(shoulderWidth, .08),
    0,
    1
  )
  const torsoHeight = Math.max(shoulderMid.y - hipMid.y, shoulderWidth * .7)
  // 胸口是肩髋之间的固定锚点。用腕部到胸口的纵向距离而不是“离肩多远”
  // 来判定，可避免双臂自然下垂时被误判为胸前收拢。
  const chestCenterY = THREE.MathUtils.lerp(shoulderMid.y, hipMid.y, .42)
  const vertical = THREE.MathUtils.clamp(
    1 - Math.abs(target.y - chestCenterY) / Math.max(torsoHeight * .42, shoulderWidth * .52),
    0,
    1
  )
  const centerDistance = Math.abs(wrist.x - shoulderMid.x) / Math.max(shoulderWidth, .08)
  const proximity = THREE.MathUtils.clamp(1 - centerDistance / .82, 0, 1)
  const elbowDistance = Math.hypot(
    (elbow.x - shoulderMid.x) / Math.max(shoulderWidth, .08),
    (elbow.y - chestCenterY) / Math.max(shoulderWidth, .08)
  )
  const elbowProximity = THREE.MathUtils.clamp(1 - elbowDistance / 1.08, 0, 1)
  const depthDelta = THREE.MathUtils.clamp((target.z - shoulder.z) / .22, -.9, .9)
  const chestWeight = THREE.MathUtils.clamp(
    proximity * (.35 + inward * .2 + vertical * .25 + elbowProximity * .2) + Math.max(0, -depthDelta) * .2,
    0,
    1
  )
  if (chestWeight < .12) return

  // 两侧上臂的水平基准方向相反，因此 y 轴深度修正也需要反向，才能把两只
  // 手都送到同一个“身体前方”；estimated wrist 只施加 55% 的深度，避免遮挡
  // 时产生突然的前后跳变。
  const depthScale = wristInfo.estimated ? .55 : .82
  const depthRotation = THREE.MathUtils.clamp(-depthDelta * horizontalSign * depthScale, -.58, .58)
  const upperTarget = upperBase.clone()
  upperTarget.z += upperDelta
  upperTarget.y += depthRotation * (.42 + chestWeight * .28)
  upperTarget.x += (target.y - shoulder.y) * -.08 * chestWeight
  smoothBoneRotation(upperBone, upperTarget, alpha)

  const lowerTarget = lowerBase.clone()
  lowerTarget.z += lowerDelta
  lowerTarget.y += depthRotation * (.62 + chestWeight * .2)
  lowerTarget.x += depthRotation * horizontalSign * .12
  smoothBoneRotation(lowerBone, lowerTarget, alpha)
}

// ------------------------- VRM 目标关节重定向 -------------------------
// VRM 的场景根节点会旋转 180°，不能只交换 left/right 名称：每一根骨骼
// 还必须把世界目标方向变换回它自己的 parent local 空间。这里记录加载后
// 的真实骨骼轴，按世界空间两骨骼 IK 求解，再一次性 slerp 到 local quaternion。
function vrmPoint(pose, index, minVisibility = .3) {
  return getPosePoint(pose, index, minVisibility)
}

function vrmCenter(pose) {
  const leftShoulder = vrmPoint(pose, 11)
  const rightShoulder = vrmPoint(pose, 12)
  const leftHip = vrmPoint(pose, 23)
  const rightHip = vrmPoint(pose, 24)
  if (!leftShoulder || !rightShoulder || !leftHip || !rightHip) return null
  return {
    leftShoulder,
    rightShoulder,
    leftHip,
    rightHip,
    shoulder: midpoint3(leftShoulder, rightShoulder),
    hip: midpoint3(leftHip, rightHip),
    width: Math.max(distance3(leftShoulder, rightShoulder), .08)
  }
}

function worldPosition(bone) {
  if (!bone) return null
  const position = new THREE.Vector3()
  bone.getWorldPosition(position)
  return position
}

function screenBonePair(leftName, rightName) {
  const left = getBone(leftName)
  const right = getBone(rightName)
  const leftPosition = worldPosition(left)
  const rightPosition = worldPosition(right)
  if (!left || !right || !leftPosition || !rightPosition) return null
  // 画面左/右以实际场景的 world x 判定，覆盖 VRM0/VRM1 和根节点旋转差异。
  return leftPosition.x <= rightPosition.x
    ? { screenLeft: left, screenRight: right, leftPosition, rightPosition }
    : { screenLeft: right, screenRight: left, leftPosition: rightPosition, rightPosition: leftPosition }
}

function mapVrmTarget(point, sourceAnchor, modelAnchor, sourceWidth, modelWidth) {
  const relative = mapRelative(point, sourceAnchor, sourceWidth, modelWidth)
  if (!relative) return null
  return new THREE.Vector3(modelAnchor.x + relative.x, modelAnchor.y + relative.y, modelAnchor.z + relative.z)
}

function aimVrmBone(bone, desiredDirection, name, alpha) {
  const restDirection = baseBoneWorldDirections.get(name)
  const restWorldQuaternion = baseBoneWorldQuaternions.get(name)
  if (!bone || !restDirection || !restWorldQuaternion || desiredDirection.lengthSq() < 1e-8) return
  const delta = new THREE.Quaternion().setFromUnitVectors(restDirection, desiredDirection.clone().normalize())
  const targetWorld = delta.multiply(restWorldQuaternion.clone())
  const parentWorld = new THREE.Quaternion()
  if (bone.parent) bone.parent.getWorldQuaternion(parentWorld)
  const targetLocal = parentWorld.invert().multiply(targetWorld)
  bone.quaternion.slerp(targetLocal, alpha)
}

function applyVrmChain(upper, lower, upperName, lowerName, start, target, pole, alpha, lengthScale = 1) {
  if (!upper || !lower || !start || !target) return
  const baseElbow = baseBoneWorldPositions.get(lowerName)
  const baseEnd = baseBoneWorldPositions.get(lowerName === 'leftLowerArm' || lowerName === 'rightLowerArm'
    ? (lowerName.startsWith('left') ? 'leftHand' : 'rightHand')
    : (lowerName.startsWith('left') ? 'leftFoot' : 'rightFoot'))
  const baseStart = baseBoneWorldPositions.get(upperName)
  const upperLength = baseStart && baseElbow ? baseStart.distanceTo(baseElbow) * lengthScale : .35
  const lowerLength = baseElbow && baseEnd ? baseElbow.distanceTo(baseEnd) * lengthScale : .32
  const solved = solveTwoBone(start, target, Math.max(upperLength, .05), Math.max(lowerLength, .05), pole)
  if (!solved) return
  aimVrmBone(upper, vectorToObject(solved.upperDirection), upperName, alpha)
  vrm?.scene?.updateMatrixWorld(true)
  aimVrmBone(lower, vectorToObject(solved.lowerDirection), lowerName, alpha)
}

function applyVrmArm(sourceSide, pose, center, sharedTarget, pair, alpha) {
  const isScreenLeft = sourceSide === 'left'
  const shoulder = vrmPoint(pose, isScreenLeft ? 11 : 12)
  const elbow = vrmPoint(pose, isScreenLeft ? 13 : 14, .22)
  if (!shoulder || !elbow || !pair) return
  const wrist = vrmPoint(pose, isScreenLeft ? 15 : 16, .18)
  const targetSource = sharedTarget?.point || wrist || {
    x: elbow.x + (elbow.x - shoulder.x) * .9,
    y: elbow.y + (elbow.y - shoulder.y) * .9,
    z: elbow.z + (elbow.z - shoulder.z) * .9
  }
  const upper = isScreenLeft ? pair.screenLeft : pair.screenRight
  const lower = getBone(isScreenLeft ? (pair.screenLeft === getBone('leftUpperArm') ? 'leftLowerArm' : 'rightLowerArm') : (pair.screenRight === getBone('leftUpperArm') ? 'leftLowerArm' : 'rightLowerArm'))
  const upperName = upper === getBone('leftUpperArm') ? 'leftUpperArm' : 'rightUpperArm'
  const lowerName = lower === getBone('leftLowerArm') ? 'leftLowerArm' : 'rightLowerArm'
  const start = worldPosition(upper)
  const modelWidth = Math.max(pair.leftPosition.distanceTo(pair.rightPosition), .08)
  const modelElbow = mapVrmTarget(elbow, shoulder, start, center.width, modelWidth)
  const target = mapVrmTarget(targetSource, shoulder, start, center.width, modelWidth)
  if (!start || !modelElbow || !target) return
  applyVrmChain(upper, lower, upperName, lowerName, start, target, modelElbow.clone().sub(start), alpha)
}

function applyVrmLeg(sourceSide, pose, center, pair, alpha) {
  const isScreenLeft = sourceSide === 'left'
  const hip = vrmPoint(pose, isScreenLeft ? 23 : 24, .28)
  const knee = vrmPoint(pose, isScreenLeft ? 25 : 26, .24)
  if (!hip || !knee || !pair) return
  const ankle = vrmPoint(pose, isScreenLeft ? 27 : 28, .18)
  const toe = vrmPoint(pose, isScreenLeft ? 31 : 32, .16)
  const upper = isScreenLeft ? pair.screenLeft : pair.screenRight
  const upperName = upper === getBone('leftUpperLeg') ? 'leftUpperLeg' : 'rightUpperLeg'
  const lower = getBone(upperName === 'leftUpperLeg' ? 'leftLowerLeg' : 'rightLowerLeg')
  const foot = getBone(upperName === 'leftUpperLeg' ? 'leftFoot' : 'rightFoot')
  const start = worldPosition(upper)
  const modelWidth = Math.max(pair.leftPosition.distanceTo(pair.rightPosition), .08)
  const modelKnee = mapVrmTarget(knee, hip, start, center.width, modelWidth)
  const modelAnkle = mapVrmTarget(ankle || {
    x: knee.x + (knee.x - hip.x) * .75,
    y: knee.y + (knee.y - hip.y) * .75,
    z: knee.z + (knee.z - hip.z) * .25
  }, hip, start, center.width, modelWidth)
  if (!start || !modelKnee || !modelAnkle) return
  applyVrmChain(upper, lower, upperName, upperName === 'leftUpperLeg' ? 'leftLowerLeg' : 'rightLowerLeg', start, modelAnkle, modelKnee.clone().sub(start), alpha)
  if (toe && foot) {
    vrm.scene.updateMatrixWorld(true)
    // lowerLeg 的原点在膝盖，真正的脚踝原点是 foot 骨骼；从膝盖出发
    // 会让脚掌在屈膝时产生额外漂移。
    const anklePosition = worldPosition(foot)
    if (anklePosition) aimVrmBone(foot, new THREE.Vector3().subVectors(mapVrmTarget(toe, hip, start, center.width, modelWidth), anklePosition), upperName === 'leftUpperLeg' ? 'leftFoot' : 'rightFoot', alpha)
  }
}

function applyVrmRetarget(pose, delta = 1 / 60) {
  const center = vrmCenter(pose)
  if (!center || !vrm) return false
  vrm.scene.updateMatrixWorld(true)
  const arms = screenBonePair('leftUpperArm', 'rightUpperArm')
  const legs = screenBonePair('leftUpperLeg', 'rightUpperLeg')
  if (!arms || !legs) return false
  const leftWrist = vrmPoint(pose, 15, .18)
  const rightWrist = vrmPoint(pose, 16, .18)
  const shared = claspTarget(leftWrist, rightWrist, center.shoulder, center.width)
  const alpha = 1 - Math.exp(-15 * Math.max(delta, .001))
  applyVrmArm('left', pose, center, shared, arms, alpha)
  applyVrmArm('right', pose, center, shared, arms, alpha)
  applyVrmLeg('left', pose, center, legs, alpha)
  applyVrmLeg('right', pose, center, legs, alpha)
  const nose = vrmPoint(pose, 0, .25)
  const spine = getBone('spine')
  const chest = getBone('chest')
  const head = getBone('head')
  const spineBase = baseBoneRotations.get('spine')
  const chestBase = baseBoneRotations.get('chest')
  const headBase = baseBoneRotations.get('head')
  const lean = THREE.MathUtils.clamp((center.shoulder.x - center.hip.x) / center.width * -.22, -.42, .42)
  const tilt = THREE.MathUtils.clamp(Math.atan2(center.rightShoulder.y - center.leftShoulder.y, center.rightShoulder.x - center.leftShoulder.x), -.55, .55)
  if (spine && spineBase) smoothBoneRotation(spine, { x: spineBase.x, y: spineBase.y, z: spineBase.z + lean * .55 }, alpha)
  if (chest && chestBase) smoothBoneRotation(chest, { x: chestBase.x, y: chestBase.y, z: chestBase.z + lean + tilt * .45 }, alpha)
  if (head && headBase && nose) {
    const yaw = THREE.MathUtils.clamp((nose.x - center.shoulder.x) / center.width * .48, -.55, .55)
    const pitch = THREE.MathUtils.clamp((nose.y - center.shoulder.y) / center.width * .34, -.38, .38)
    smoothBoneRotation(head, { x: headBase.x + pitch, y: headBase.y + yaw, z: headBase.z - tilt * .35 }, alpha)
  }
  return true
}

function applyTeacherPose(pose = smoothedPose, delta = 1 / 60) {
  const alpha = 1 - Math.exp(-14 * Math.max(delta, 0.001))
  if (props.motionActive && pose.length >= 29 && applyVrmRetarget(pose, delta)) return
  if (!props.motionActive || pose.length < 29 || !vrm) {
    resetLegTrackers()
    poseDepthReference = null
    claspBlendState.value = 0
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
  // 双手贴近胸口时，肘部经常比腕部更容易被遮挡；胸前专用解算使用较低
  // 的 visibility 门槛，普通抬手仍由通用骨段解算保持原有门槛。
  const leftElbow = posePoint(13, pose, .28)
  const rightElbow = posePoint(14, pose, .28)
  const leftHip = posePoint(23, pose)
  const rightHip = posePoint(24, pose)
  // 鼻尖只用于头部朝向；面部被遮挡时仍然保留肩、髋、四肢映射，
  // 避免一个关键点丢失导致整个人体动作停在上一帧。
  if (!leftShoulder || !rightShoulder || !leftHip || !rightHip) {
    resetLegTrackers()
    poseDepthReference = null
    claspBlendState.value = 0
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
  if (head && headBase && nose) {
    const yaw = THREE.MathUtils.clamp((nose.x - shoulderMid.x) / shoulderWidth * .48, -.55, .55)
    const pitch = THREE.MathUtils.clamp((nose.y - shoulderMid.y) / shoulderWidth * .34, -.38, .38)
    smoothBoneRotation(head, { x: headBase.x + pitch, y: headBase.y + yaw, z: headBase.z - shoulderTilt * .35 }, alpha)
  }

  // 33 点姿态骨架中：11/12 肩、13/14 肘、15/16 腕、23/24 髋、25/26 膝、27/28 踝。
  // 源 landmark 与 VRM 目标骨骼左右相反，原因是 VRM 场景额外旋转了 180°。
  applyLimbRotation('rightUpperArm', 11, 13, 0, .72, 1.35, alpha, pose)
  applyLimbRotation('rightLowerArm', 13, 15, 0, .72, 1.35, alpha, pose)
  applyLimbRotation('leftUpperArm', 12, 14, Math.PI, .72, 1.35, alpha, pose)
  applyLimbRotation('leftLowerArm', 14, 16, Math.PI, .72, 1.35, alpha, pose)
  const leftLeg = resolveLegChain('left', delta, shoulderWidth, pose)
  const rightLeg = resolveLegChain('right', delta, shoulderWidth, pose)
  applyLegChainPose('left', leftLeg, shoulderWidth, alpha, vrmTargetSide('left'))
  applyLegChainPose('right', rightLeg, shoulderWidth, alpha, vrmTargetSide('right'))

  // 普通抬手继续使用通用骨段角度；腕部向躯干中心收拢时，覆盖为“肩-肘-腕
  // 相对折叠 + 深度”的胸前解算，覆盖双手合十、抱臂和手掌贴胸等动作。
  const leftWrist = resolveChestWrist('left', leftShoulder, leftElbow, shoulderMid, hipMid, shoulderWidth, pose)
  const rightWrist = resolveChestWrist('right', rightShoulder, rightElbow, shoulderMid, hipMid, shoulderWidth, pose)
  const claspTarget = resolveClaspTarget(leftWrist, rightWrist, shoulderMid, hipMid, shoulderWidth)
  applyChestArmPose('left', leftShoulder, leftElbow, leftWrist, shoulderMid, hipMid, shoulderWidth, alpha, vrmTargetSide('left'), claspTarget)
  applyChestArmPose('right', rightShoulder, rightElbow, rightWrist, shoulderMid, hipMid, shoulderWidth, alpha, vrmTargetSide('right'), claspTarget)

  // 保留轻微横向位移，让老师左右移动时数字人有位置反馈；位移限幅避免
  // 姿态点瞬时异常把模型拖出卡片。
  const centerX = (hipMid.x + shoulderMid.x) / 2
  const centerZ = (Number(leftHip.z) + Number(rightHip.z)) / 2
  const targetX = baseSceneX + THREE.MathUtils.clamp((centerX - .5) * .42, -.18, .18)
  // 以进入老师介入状态时的髋部深度为零点，只表达前后移动，不把
  // MediaPipe 的绝对 z 偏置当成场景位移；这样站立时不会缓慢漂移。
  if (poseDepthReference === null) poseDepthReference = centerZ
  const relativeDepth = centerZ - poseDepthReference
  const targetZ = baseSceneZ + THREE.MathUtils.clamp(-relativeDepth * .16, -.06, .06)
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
  const requiredPosePoints = [11, 12, 23, 24]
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
