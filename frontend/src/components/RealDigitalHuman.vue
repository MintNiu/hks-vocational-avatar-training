<script setup>
import * as THREE from 'three'
import { onBeforeUnmount, onMounted, ref } from 'vue'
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
  speaking: { type: Boolean, default: false },
  status: { type: String, default: 'idle' },
  pose: { type: Array, default: () => [] },
  motionActive: { type: Boolean, default: false },
  mouthLevel: { type: Number, default: 0 }
})

const canvasRef = ref(null)
let renderer
let scene
let camera
let human
let animationFrame
let resizeObserver
let clock
let eyeLeft
let eyeRight
let leftSclera
let rightSclera
let mouth
let faceGroup
let leftUpperArm
let leftLowerArm
let rightUpperArm
let rightLowerArm
let leftLeg
let rightLeg
let leftLowerLeg
let rightLowerLeg
let leftFoot
let rightFoot
let smoothedPose = []
let poseLostFrames = 0
const baseJointRotations = new Map()
let baseHumanX = 0
let baseHumanZ = 0
// 胸前手势的权重单独做时间平滑，避免腕部置信度在胸口遮挡时让前臂来回弹动。
const chestGestureBlend = { left: 0, right: 0, clasp: 0 }
// 腿部采用“髋-膝-踝-脚尖”四点链路。即使脚踝或脚尖短时被遮挡，
// 也保留上一帧的目标角度，避免数字人腿脚瞬间回到站立姿态。
const legPoseState = {
  left: { upper: -Math.PI / 2, lower: 0, foot: 0, upperDepth: 0, lowerDepth: 0, footDepth: 0 },
  right: { upper: -Math.PI / 2, lower: 0, foot: 0, upperDepth: 0, lowerDepth: 0, footDepth: 0 }
}

function material(color, roughness = .62, metalness = .04) {
  return new THREE.MeshStandardMaterial({ color, roughness, metalness })
}

/**
 * Build a small, self-contained procedural human.  The real mode deliberately
 * uses generated geometry rather than a downloaded photograph or a model with
 * unclear provenance, so the demo can be distributed without a portrait
 * licence while still reading as a person at card size.
 */
function detailMesh(geometry, materialInstance, position, scale = [1, 1, 1], rotation = [0, 0, 0]) {
  const mesh = new THREE.Mesh(geometry, materialInstance)
  mesh.position.set(...position)
  mesh.scale.set(...scale)
  mesh.rotation.set(...rotation)
  return mesh
}

function limb(length, radius, color) {
  const group = new THREE.Group()
  const mesh = new THREE.Mesh(new THREE.CylinderGeometry(radius * .9, radius, length, 18), material(color))
  mesh.position.y = -length / 2
  group.add(mesh)
  return group
}

function addFace() {
  const skin = material(0xd99584, .62)
  const skinShadow = material(0xb86e67, .7)
  const hairMaterial = material(0x23283f, .42, .02)
  const hairHighlight = material(0x3b4164, .38, .03)
  const face = new THREE.Group()
  faceGroup = face
  const head = new THREE.Mesh(new THREE.SphereGeometry(.58, 40, 28), skin)
  head.scale.set(.91, 1.1, .84)
  head.position.set(0, 2.08, .02)
  face.add(head)
  // 发帽、后发和两侧发束分开，轮廓比单一半球更接近真人发型。
  const hair = new THREE.Mesh(new THREE.SphereGeometry(.62, 40, 22, 0, Math.PI * 2, 0, Math.PI * .4), hairMaterial)
  hair.scale.set(1, 1.08, .9)
  hair.position.set(0, 2.29, .01)
  face.add(hair)
  const backHair = detailMesh(new THREE.SphereGeometry(.58, 32, 20), hairMaterial, [0, 1.95, -.07], [1.02, 1.15, .57])
  face.add(backHair)
  const fringe = detailMesh(new THREE.SphereGeometry(.34, 24, 16), hairHighlight, [-.16, 2.42, .43], [1.72, .48, .58], [0, 0, -.16])
  const fringeRight = detailMesh(new THREE.SphereGeometry(.22, 20, 14), hairMaterial, [.2, 2.39, .43], [1.35, .44, .52], [0, 0, .14])
  const sideHairLeft = detailMesh(new THREE.SphereGeometry(.2, 20, 14), hairMaterial, [-.49, 2.05, .06], [.66, 1.75, .62], [0, 0, -.12])
  const sideHairRight = detailMesh(new THREE.SphereGeometry(.2, 20, 14), hairMaterial, [.49, 2.03, .06], [.66, 1.75, .62], [0, 0, .12])
  face.add(fringe, fringeRight, sideHairLeft, sideHairRight)
  // 耳朵和内耳阴影让侧脸轮廓不会像无五官的球体。
  face.add(detailMesh(new THREE.SphereGeometry(.105, 18, 14), skin, [-.52, 2.07, .02], [.72, 1, .7]))
  face.add(detailMesh(new THREE.SphereGeometry(.105, 18, 14), skin, [.52, 2.07, .02], [.72, 1, .7]))
  face.add(detailMesh(new THREE.SphereGeometry(.045, 14, 10), skinShadow, [-.56, 2.07, .09], [.7, 1, .55]))
  face.add(detailMesh(new THREE.SphereGeometry(.045, 14, 10), skinShadow, [.56, 2.07, .09], [.7, 1, .55]))
  const eyeWhite = material(0xfff7ef, .56)
  leftSclera = new THREE.Mesh(new THREE.SphereGeometry(.115, 22, 16), eyeWhite)
  rightSclera = leftSclera.clone()
  leftSclera.scale.set(1.15, .72, .65)
  rightSclera.scale.copy(leftSclera.scale)
  leftSclera.position.set(-.22, 2.14, .49)
  rightSclera.position.set(.22, 2.14, .49)
  face.add(leftSclera, rightSclera)
  const eyeMaterial = material(0x13254c, .32, .12)
  eyeLeft = new THREE.Mesh(new THREE.SphereGeometry(.056, 20, 16), eyeMaterial)
  eyeRight = eyeLeft.clone()
  eyeLeft.position.set(-.22, 2.14, .57)
  eyeRight.position.set(.22, 2.14, .57)
  face.add(eyeLeft, eyeRight)
  const eyeGlow = material(0x66efe6, .2, .25)
  const glintLeft = new THREE.Mesh(new THREE.SphereGeometry(.022, 8, 8), eyeGlow)
  const glintRight = glintLeft.clone()
  glintLeft.position.set(-.19, 2.17, .59)
  glintRight.position.set(.25, 2.17, .59)
  face.add(glintLeft, glintRight)
  // 眉毛、鼻梁和嘴唇用很轻的几何层次表达表情，保持材质和模型完全本地生成。
  const browMaterial = material(0x3a2b3c, .74)
  face.add(detailMesh(new THREE.SphereGeometry(.1, 16, 10), browMaterial, [-.22, 2.29, .53], [2.1, .22, .28], [0, 0, -.13]))
  face.add(detailMesh(new THREE.SphereGeometry(.1, 16, 10), browMaterial, [.22, 2.29, .53], [2.1, .22, .28], [0, 0, .13]))
  face.add(detailMesh(new THREE.SphereGeometry(.065, 16, 12), skinShadow, [0, 2.02, .55], [.72, 1.28, .85]))
  mouth = new THREE.Mesh(new THREE.CircleGeometry(.125, 28), material(0x7e3c50, .78))
  mouth.position.set(0, 1.92, .54)
  mouth.scale.y = .16
  face.add(mouth)
  const lipMaterial = material(0xb8636d, .66)
  face.add(detailMesh(new THREE.SphereGeometry(.075, 18, 12), lipMaterial, [0, 1.945, .555], [1.35, .22, .32]))
  face.add(detailMesh(new THREE.SphereGeometry(.072, 18, 12), lipMaterial, [0, 1.89, .555], [1.4, .2, .3]))
  human.add(face)
}

function addBody() {
  const jacketMaterial = material(0x1b4d80, .5, .1)
  const shirtMaterial = material(0x0a1935, .42, .16)
  const trimMaterial = material(0x9ce9e4, .32, .16)
  const skin = material(0xd99584, .62)
  const torso = new THREE.Mesh(new THREE.BoxGeometry(1.25, 1.08, .56), jacketMaterial)
  torso.position.y = .89
  torso.scale.set(1, 1, .95)
  human.add(torso)
  const shirt = new THREE.Mesh(new THREE.ConeGeometry(.29, .76, 4), shirtMaterial)
  shirt.position.set(0, 1.04, .33)
  shirt.rotation.y = Math.PI / 4
  human.add(shirt)
  // 领口和外套翻领增加服装层次，形成可辨认的真人风格上半身。
  const collarLeft = detailMesh(new THREE.BoxGeometry(.22, .4, .035), trimMaterial, [-.15, 1.32, .36], [1, 1, 1], [0, 0, -.43])
  const collarRight = detailMesh(new THREE.BoxGeometry(.22, .4, .035), trimMaterial, [.15, 1.32, .36], [1, 1, 1], [0, 0, .43])
  human.add(collarLeft, collarRight)
  const neck = new THREE.Mesh(new THREE.CylinderGeometry(.2, .23, .3, 18), skin)
  neck.position.y = 1.53
  human.add(neck)
  human.add(detailMesh(new THREE.SphereGeometry(.075, 14, 10), trimMaterial, [0, 1.2, .38], [1.1, .65, .35]))

  leftUpperArm = limb(.56, .14, 0x244f84)
  rightUpperArm = limb(.56, .14, 0x244f84)
  leftLowerArm = limb(.5, .115, 0x326b9d)
  rightLowerArm = limb(.5, .115, 0x326b9d)
  leftUpperArm.position.set(-.68, 1.26, 0)
  rightUpperArm.position.set(.68, 1.26, 0)
  leftLowerArm.position.y = -.56
  rightLowerArm.position.y = -.56
  leftUpperArm.add(leftLowerArm)
  rightUpperArm.add(rightLowerArm)
  // 手掌、袖口独立成层，动作时会跟随前臂而不是停留在肩膀。
  const cuffMaterial = material(0x83d8de, .36, .12)
  leftLowerArm.add(detailMesh(new THREE.CylinderGeometry(.12, .11, .055, 14), cuffMaterial, [0, -.46, 0], [1, 1, 1], [0, 0, 0]))
  rightLowerArm.add(detailMesh(new THREE.CylinderGeometry(.12, .11, .055, 14), cuffMaterial, [0, -.46, 0], [1, 1, 1], [0, 0, 0]))
  leftLowerArm.add(detailMesh(new THREE.SphereGeometry(.14, 18, 14), skin, [0, -.53, 0], [.72, 1.0, .72]))
  rightLowerArm.add(detailMesh(new THREE.SphereGeometry(.14, 18, 14), skin, [0, -.53, 0], [.72, 1.0, .72]))
  human.add(leftUpperArm, rightUpperArm)

  const lowerBody = new THREE.Mesh(new THREE.CylinderGeometry(.48, .58, .45, 20), jacketMaterial)
  lowerBody.position.y = .23
  human.add(lowerBody)
  const belt = new THREE.Mesh(new THREE.BoxGeometry(.94, .1, .58), shirtMaterial)
  belt.position.set(0, .42, .02)
  human.add(belt)
  human.add(detailMesh(new THREE.BoxGeometry(.11, .11, .05), trimMaterial, [0, .42, .31]))
  // 腿部拆成大腿、小腿和脚掌三段，才能把抬腿、屈膝和脚尖方向
  // 分别映射出来；原先一根长圆柱会把所有动作压成同一个髋部旋转。
  leftLeg = limb(.44, .18, 0x19345f)
  rightLeg = limb(.44, .18, 0x19345f)
  leftLowerLeg = limb(.47, .145, 0x244d78)
  rightLowerLeg = limb(.47, .145, 0x244d78)
  leftFoot = new THREE.Group()
  rightFoot = new THREE.Group()
  leftLeg.position.set(-.29, .05, 0)
  rightLeg.position.set(.29, .05, 0)
  leftLowerLeg.position.y = -.44
  rightLowerLeg.position.y = -.44
  leftFoot.position.y = -.47
  rightFoot.position.y = -.47
  leftLeg.add(leftLowerLeg)
  rightLeg.add(rightLowerLeg)
  leftLowerLeg.add(leftFoot)
  rightLowerLeg.add(rightFoot)
  leftLeg.rotation.z = -.04
  rightLeg.rotation.z = .04
  const shoeMaterial = material(0x111d35, .34, .22)
  // 鞋面放在脚踝节点下方，脚掌组的旋转会同时改变鞋尖的朝向。
  leftFoot.add(detailMesh(new THREE.SphereGeometry(.2, 20, 12), shoeMaterial, [0, -.1, .11], [1.15, .48, 1.65]))
  rightFoot.add(detailMesh(new THREE.SphereGeometry(.2, 20, 12), shoeMaterial, [0, -.1, .11], [1.15, .48, 1.65]))
  human.add(leftLeg, rightLeg)
}

function captureBaseJointRotations() {
  baseJointRotations.clear()
  ;[
    ['human', human],
    ['face', faceGroup],
    ['leftUpperArm', leftUpperArm],
    ['leftLowerArm', leftLowerArm],
    ['rightUpperArm', rightUpperArm],
    ['rightLowerArm', rightLowerArm],
    ['leftLeg', leftLeg],
    ['rightLeg', rightLeg],
    ['leftLowerLeg', leftLowerLeg],
    ['rightLowerLeg', rightLowerLeg],
    ['leftFoot', leftFoot],
    ['rightFoot', rightFoot]
  ].forEach(([name, object]) => {
    if (object) baseJointRotations.set(name, object.rotation.clone())
  })
}

function dampRotation(object, target, alpha) {
  if (!object) return
  object.rotation.x = THREE.MathUtils.lerp(object.rotation.x, target.x, alpha)
  object.rotation.y = THREE.MathUtils.lerp(object.rotation.y, target.y, alpha)
  object.rotation.z = THREE.MathUtils.lerp(object.rotation.z, target.z, alpha)
}

function baseRotation(name) {
  return baseJointRotations.get(name) || new THREE.Euler()
}

function smoothTeacherPose() {
  const target = props.motionActive && props.pose?.length >= 29 ? props.pose : []
  if (!target.length) {
    // MediaPipe 短时丢帧时继续沿用最后一帧，避免真人数字人突然塌回默认姿态。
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
  // 高置信度关键点跟手，低置信度关键点更稳，避免手腕/脚踝抖动放大到模型。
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
  const item = pose?.[index]
  if (!item || (item.visibility ?? 1) < minVisibility) return null
  // 使用与 VRM 相同的面向用户镜像坐标，保证两个真人数字人左右动作一致。
  return { x: 1 - item.x, y: 1 - item.y, z: Number(item.z) || 0 }
}

function getPoseAngle(start, end, fallback, pose = smoothedPose) {
  const from = posePoint(start, pose)
  const to = posePoint(end, pose)
  if (!from || !to) return fallback
  return Math.atan2(to.y - from.y, to.x - from.x)
}

function getRelativeLimbRotation(start, end, parentStart, parentEnd, fallback, pose) {
  const from = posePoint(start, pose)
  const to = posePoint(end, pose)
  const parentFrom = posePoint(parentStart, pose)
  const parentTo = posePoint(parentEnd, pose)
  if (!from || !to || !parentFrom || !parentTo) return fallback
  const world = Math.atan2(to.y - from.y, to.x - from.x)
  const parentWorld = Math.atan2(parentTo.y - parentFrom.y, parentTo.x - parentFrom.x)
  let delta = world - parentWorld
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

function poseCenter(pose = smoothedPose) {
  const shoulderLeft = posePoint(11, pose)
  const shoulderRight = posePoint(12, pose)
  const hipLeft = posePoint(23, pose)
  const hipRight = posePoint(24, pose)
  if (!shoulderLeft || !shoulderRight || !hipLeft || !hipRight) return null
  return {
    shoulderLeft,
    shoulderRight,
    hipLeft,
    hipRight,
    shoulder: {
      x: (shoulderLeft.x + shoulderRight.x) / 2,
      y: (shoulderLeft.y + shoulderRight.y) / 2,
      z: (shoulderLeft.z + shoulderRight.z) / 2
    },
    hip: {
      x: (hipLeft.x + hipRight.x) / 2,
      y: (hipLeft.y + hipRight.y) / 2,
      z: (hipLeft.z + hipRight.z) / 2
    },
    shoulderWidth: Math.max(Math.hypot(shoulderRight.x - shoulderLeft.x, shoulderRight.y - shoulderLeft.y), .08)
  }
}

function clamp(value, min, max) {
  return Math.min(max, Math.max(min, value))
}

function angleDelta(current, rest) {
  let delta = current - rest
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

/**
 * 判断单侧手臂是否正在胸前收拢。
 *
 * MediaPipe 的腕部在抱胸、交叉或被另一只手遮挡时容易降置信度，
 * 因此腕部不可见时使用肘部作为保守目标，并降低最终权重。z 轴只
 * 作为“手臂向镜头前方伸出”的补充信号，不会单独触发胸前姿态。
 */
function chestGestureFor(side, center, pose = smoothedPose) {
  const isLeft = side === 'left'
  const shoulderIndex = isLeft ? 11 : 12
  const elbowIndex = isLeft ? 13 : 14
  const wristIndex = isLeft ? 15 : 16
  const shoulder = posePoint(shoulderIndex, pose)
  const elbow = posePoint(elbowIndex, pose)
  const wrist = posePoint(wristIndex, pose)
  if (!shoulder || !elbow) {
    chestGestureBlend[side] *= .82
    return { blend: chestGestureBlend[side], forward: 0, cross: 0, relative: 0, upperAngle: 0, elbow: null, target: null, valid: false }
  }

  const width = center.shoulderWidth
  // 坐标已在 posePoint 中翻转为“向上为正”，因此胸口应位于肩髋之间，
  // 不能直接把肩部 y 加大，否则会把目标推到头部上方。
  const chest = {
    x: center.shoulder.x,
    y: THREE.MathUtils.lerp(center.shoulder.y, center.hip.y, .42),
    z: center.shoulder.z
  }
  // 腕部被另一只手挡住时，沿肘部到胸口的方向估算一个临时腕点，
  // 保证前臂仍会收向胸前，而不是因为一个低置信度点瞬间回到下垂姿态。
  const target = wrist || {
    x: elbow.x + (chest.x - elbow.x) * .62,
    y: elbow.y + (chest.y - elbow.y) * .62,
    z: elbow.z + (chest.z - elbow.z) * .62 - .018
  }
  const radial = Math.hypot((target.x - chest.x) / width, (target.y - chest.y) / width)
  const proximity = 1 - clamp((radial - .2) / .86, 0, 1)
  const vertical = 1 - clamp((Math.abs(target.y - chest.y) / width - .9) / .9, 0, 1)
  const elbowRadial = Math.hypot((elbow.x - chest.x) / width, (elbow.y - chest.y) / width)
  const elbowProximity = 1 - clamp((elbowRadial - .42) / .9, 0, 1)
  // MediaPipe z 越小通常代表越靠近摄像头，阈值取宽松值以兼容不同镜头。
  const depthForward = clamp((center.shoulder.z - target.z - .012) / .16, 0, 1)
  const occlusionPenalty = wrist ? 1 : .72
  // 腕部可见时以腕部为主，只有在腕部遮挡时才让肘部接近胸口参与
  // 判定；这样双臂自然下垂不会因为肘部刚好位于胸口高度而误触发。
  const elbowContribution = wrist ? elbowProximity * proximity * .12 : elbowProximity * .24
  const targetBlend = clamp((proximity * .62 + elbowContribution + vertical * .12 + proximity * depthForward * .06) * occlusionPenalty, 0, 1)
  const previous = chestGestureBlend[side]
  const blend = previous + (targetBlend - previous) * (targetBlend > previous ? .25 : .14)
  chestGestureBlend[side] = blend

  const upperAngle = Math.atan2(elbow.y - shoulder.y, elbow.x - shoulder.x)
  const chestAngle = Math.atan2(chest.y - elbow.y, chest.x - elbow.x)
  const handOffset = clamp((target.x - chest.x) / width, -1, 1)
  return {
    blend,
    // 即使 z 信号不稳定，胸前状态也会给一点前伸，让平面骨架不会像贴
    // 在身体上的“纸片手臂”；深度较明确时再额外加强前伸幅度。
    forward: clamp(blend * (.34 + depthForward * .66), 0, 1),
    cross: handOffset,
    relative: angleDelta(chestAngle, upperAngle),
    upperAngle,
    elbow,
    target,
    valid: true
  }
}

function resolveClaspTarget(leftGesture, rightGesture, center) {
  if (!leftGesture?.target || !rightGesture?.target) {
    chestGestureBlend.clasp *= .82
    return null
  }
  const left = leftGesture.target
  const right = rightGesture.target
  const midpoint = {
    x: (left.x + right.x) / 2,
    y: (left.y + right.y) / 2,
    z: Math.min(left.z, right.z) - .035
  }
  const gap = Math.hypot(right.x - left.x, right.y - left.y) / center.shoulderWidth
  const chestY = THREE.MathUtils.lerp(center.shoulder.y, center.hip.y, .42)
  const centerDistance = Math.hypot(
    (midpoint.x - center.shoulder.x) / center.shoulderWidth,
    (midpoint.y - chestY) / center.shoulderWidth
  )
  const gather = clamp(1 - gap / .68, 0, 1)
  const proximity = clamp(1 - centerDistance / .72, 0, 1)
  const vertical = clamp(1 - Math.abs(midpoint.y - chestY) / Math.max(center.shoulderWidth * .72, .08), 0, 1)
  const targetBlend = clamp(gather * (.62 + proximity * .22) * vertical, 0, 1)
  const previous = chestGestureBlend.clasp
  chestGestureBlend.clasp = previous + (targetBlend - previous) * (targetBlend > previous ? .28 : .16)
  if (chestGestureBlend.clasp < .08) return null
  const pull = chestGestureBlend.clasp * .32
  return {
    blend: chestGestureBlend.clasp,
    point: {
      x: THREE.MathUtils.lerp(midpoint.x, center.shoulder.x, pull),
      y: THREE.MathUtils.lerp(midpoint.y, chestY, pull),
      z: midpoint.z
    }
  }
}

function gestureToTarget(gesture, target) {
  if (!gesture?.elbow || !Number.isFinite(gesture.upperAngle) || !target?.point) return gesture
  const relative = angleDelta(
    Math.atan2(target.point.y - gesture.elbow.y, target.point.x - gesture.elbow.x),
    gesture.upperAngle
  )
  return {
    ...gesture,
    relative,
    cross: clamp((target.point.x - gesture.elbow.x) / .25, -1, 1)
  }
}

function restoreBasePose(alpha) {
  baseJointRotations.forEach((rotation, name) => {
    const object = name === 'human' ? human : name === 'face' ? faceGroup : {
      leftUpperArm,
      leftLowerArm,
      rightUpperArm,
      rightLowerArm,
      leftLeg,
      rightLeg,
      leftLowerLeg,
      rightLowerLeg,
      leftFoot,
      rightFoot
    }[name]
    dampRotation(object, rotation, alpha)
  })
}

function applyPoseLimb(object, worldAngle, alpha, localOffset = Math.PI / 2) {
  if (!object) return
  const key = object === leftUpperArm ? 'leftUpperArm' : object === leftLowerArm ? 'leftLowerArm' : object === rightUpperArm ? 'rightUpperArm' : object === rightLowerArm ? 'rightLowerArm' : object === leftLeg ? 'leftLeg' : 'rightLeg'
  const base = baseRotation(key)
  // 圆柱肢体的默认世界方向是 -Y；使用最短角差可以避免抬手经过 -PI/PI
  // 边界时发生 360° 翻转。
  const neutralWorldAngle = -Math.PI / 2 + base.z
  const delta = angleDelta(worldAngle, neutralWorldAngle)
  dampRotation(object, { x: base.x, y: base.y, z: base.z + delta }, alpha)
}

function legObjectKey(side, part) {
  return `${side}${part[0].toUpperCase()}${part.slice(1)}`
}

function smoothAngleTarget(state, key, target, amount = .24) {
  if (!Number.isFinite(target)) return state[key]
  const current = state[key]
  state[key] = current + angleDelta(target, current) * amount
  return state[key]
}

function applyLegSegment(object, side, part, worldAngle, depthDelta, alpha, limit = 1.2) {
  if (!object || !Number.isFinite(worldAngle)) return
  const state = legPoseState[side]
  const key = legObjectKey(side, part)
  const base = baseRotation(key)
  const target = smoothAngleTarget(state, part === 'leg' ? 'upper' : part, worldAngle)
  const neutralWorldAngle = -Math.PI / 2 + base.z
  const zRotation = base.z + clamp(angleDelta(target, neutralWorldAngle), -limit, limit)
  // MediaPipe z 的变化只影响腿段朝镜头的前后倾斜，不参与人体整体平移；
  // 这样迈步和抬腿有纵深感，同时不会把站立中的数字人推离卡片中心。
  const depth = clamp(Number(depthDelta) || 0, -1, 1)
  dampRotation(object, {
    x: base.x - depth * .34,
    y: base.y + depth * .12,
    z: zRotation
  }, alpha)
}

function applyRelativeLegSegment(object, side, part, relativeAngle, depthDelta, alpha, limit = 1.45) {
  if (!object || !Number.isFinite(relativeAngle)) return
  const state = legPoseState[side]
  const key = legObjectKey(side, part)
  const base = baseRotation(key)
  const target = smoothAngleTarget(state, part === 'lowerLeg' ? 'lower' : part, relativeAngle)
  const depth = clamp(Number(depthDelta) || 0, -1, 1)
  dampRotation(object, {
    x: base.x - depth * .42,
    y: base.y + depth * .15,
    z: base.z + clamp(target, -limit, limit)
  }, alpha)
}

function applyFootSegment(object, side, worldAngle, lowerWorldAngle, depthDelta, alpha) {
  if (!object || !Number.isFinite(worldAngle) || !Number.isFinite(lowerWorldAngle)) return
  const state = legPoseState[side]
  const base = baseRotation(legObjectKey(side, 'foot'))
  const localAngle = angleDelta(worldAngle, lowerWorldAngle)
  const target = smoothAngleTarget(state, 'foot', localAngle, .2)
  const depth = clamp(Number(depthDelta) || 0, -1, 1)
  // 脚尖缺失时调用方会传入小腿方向，脚掌保持顺着小腿的自然朝向。
  dampRotation(object, {
    x: base.x - depth * .28,
    y: base.y + depth * .28,
    z: base.z + clamp(target, -.9, .9)
  }, alpha)
}

function legChain(side, pose = smoothedPose) {
  const isLeft = side === 'left'
  const hip = posePoint(isLeft ? 23 : 24, pose, .3)
  const knee = posePoint(isLeft ? 25 : 26, pose, .28)
  // 脚踝和脚尖边缘容易被画面裁切，使用较低阈值配合前面的时间平滑，
  // 让短时遮挡不会让腿脚突然回到默认姿态。
  const ankle = posePoint(isLeft ? 27 : 28, pose, .24)
  const toe = posePoint(isLeft ? 31 : 32, pose, .2)
  const state = legPoseState[side]
  if (!hip || !knee) return { state, valid: false }
  const width = Math.max(poseCenter(pose)?.shoulderWidth || .2, .12)
  const upperWorld = Math.atan2(knee.y - hip.y, knee.x - hip.x)
  const upperDepth = clamp((knee.z - hip.z) / width, -1, 1)
  if (!ankle) {
    // 髋膝仍然可靠时更新大腿，膝踝和脚尖沿用上一帧，优先保持腿型连续。
    return { state, valid: true, upperWorld, upperDepth, lowerWorld: null, lowerDepth: null, footWorld: null, footDepth: null }
  }
  const lowerWorld = Math.atan2(ankle.y - knee.y, ankle.x - knee.x)
  const lowerDepth = clamp((ankle.z - knee.z) / width, -1, 1)
  const footPoint = toe || {
    x: ankle.x + (ankle.x - knee.x) * .32,
    y: ankle.y + (ankle.y - knee.y) * .32,
    z: ankle.z + (ankle.z - knee.z) * .32
  }
  const footWorld = Math.atan2(footPoint.y - ankle.y, footPoint.x - ankle.x)
  const footDepth = clamp((footPoint.z - ankle.z) / width, -1, 1)
  return { state, valid: true, upperWorld, upperDepth, lowerWorld, lowerDepth, footWorld, footDepth }
}

function applyLegChain(side, chain, alpha) {
  const isLeft = side === 'left'
  const upper = isLeft ? leftLeg : rightLeg
  const lower = isLeft ? leftLowerLeg : rightLowerLeg
  const foot = isLeft ? leftFoot : rightFoot
  const state = legPoseState[side]
  if (!chain.valid) {
    // 核心腿点都不可见时，直接使用上一帧平滑目标；恢复后再缓慢追踪新目标。
    const upperBase = baseRotation(legObjectKey(side, 'leg'))
    const lowerBase = baseRotation(legObjectKey(side, 'lowerLeg'))
    const footBase = baseRotation(legObjectKey(side, 'foot'))
    dampRotation(upper, { x: upperBase.x, y: upperBase.y, z: upperBase.z + clamp(angleDelta(state.upper, -Math.PI / 2 + upperBase.z), -1.2, 1.2) }, alpha)
    dampRotation(lower, { x: lowerBase.x, y: lowerBase.y, z: lowerBase.z + clamp(state.lower, -1.45, 1.45) }, alpha)
    dampRotation(foot, { x: footBase.x, y: footBase.y, z: footBase.z + clamp(state.foot, -.9, .9) }, alpha)
    return
  }
  applyLegSegment(upper, side, 'leg', chain.upperWorld, chain.upperDepth, alpha)
  if (chain.lowerWorld !== null) {
    const lowerRelative = angleDelta(chain.lowerWorld, chain.upperWorld)
    applyRelativeLegSegment(lower, side, 'lowerLeg', lowerRelative, chain.lowerDepth, alpha)
    applyFootSegment(foot, side, chain.footWorld, chain.lowerWorld, chain.footDepth, alpha)
  } else {
    // 脚踝暂时遮挡：保持小腿/脚掌上一帧的弯曲和脚尖方向，避免弹回直腿。
    const lowerBase = baseRotation(legObjectKey(side, 'lowerLeg'))
    const footBase = baseRotation(legObjectKey(side, 'foot'))
    dampRotation(lower, { x: lowerBase.x, y: lowerBase.y, z: lowerBase.z + clamp(state.lower, -1.45, 1.45) }, alpha)
    dampRotation(foot, { x: footBase.x, y: footBase.y, z: footBase.z + clamp(state.foot, -.9, .9) }, alpha)
  }
}

function applyRelativePoseLimb(object, relativeAngle, alpha) {
  if (!object) return
  const key = object === leftLowerArm ? 'leftLowerArm' : 'rightLowerArm'
  const base = baseRotation(key)
  dampRotation(object, { x: base.x, y: base.y, z: base.z + angleDelta(relativeAngle, base.z) }, alpha)
}

function applyChestPoseLimb(object, relativeAngle, gesture, alpha) {
  if (!object) return
  const key = object === leftLowerArm ? 'leftLowerArm' : 'rightLowerArm'
  const base = baseRotation(key)
  // 局部 -Y 肢体绕 X 轴负向旋转会朝摄像头前方伸出；Y 轴的小偏移
  // 保留左右交叉信息，避免两只手在胸前完全重叠成一条线。
  const forward = gesture.forward
  const cross = gesture.cross * gesture.blend
  dampRotation(object, {
    x: base.x - forward * .48,
    y: base.y + cross * .16 + forward * .06,
    z: base.z + angleDelta(relativeAngle, base.z)
  }, alpha)
}

// ------------------------- 老师动作重定向 -------------------------
// 真人模式是程序化骨架，直接用“目标关节位置”解算两骨骼链，比把屏幕角度
// 分别写进父子 Euler 更可靠：父骨骼转动后，子骨骼仍然指向同一个目标。
const REAL_SHOULDER_WIDTH = 1.36
const REAL_SHOULDER_Y = 1.26
const REAL_HIP_Y = .05
const REAL_UPPER_ARM = .56
const REAL_LOWER_ARM = .53
const REAL_UPPER_LEG = .44
const REAL_LOWER_LEG = .47
const LIMB_AXIS = new THREE.Vector3(0, -1, 0)

function realSourcePoint(pose, index, minVisibility = .3) {
  return getPosePoint(pose, index, minVisibility)
}

function realCenter(pose) {
  const leftShoulder = realSourcePoint(pose, 11)
  const rightShoulder = realSourcePoint(pose, 12)
  const leftHip = realSourcePoint(pose, 23)
  const rightHip = realSourcePoint(pose, 24)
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

function mapFromAnchor(point, sourceAnchor, modelAnchor, width) {
  const relative = mapRelative(point, sourceAnchor, width, REAL_SHOULDER_WIDTH)
  if (!relative) return null
  return {
    x: modelAnchor.x + relative.x,
    y: modelAnchor.y + relative.y,
    z: modelAnchor.z + relative.z
  }
}

function smoothGroupDirection(group, direction, alpha) {
  if (!group || !direction) return
  const target = new THREE.Quaternion().setFromUnitVectors(LIMB_AXIS, vectorToObject(direction).normalize())
  group.quaternion.slerp(target, alpha)
}

function setRealTwoBone(upper, lower, start, target, elbowHint, upperLength, lowerLength, alpha) {
  if (!upper || !lower || !start || !target) return
  const pole = elbowHint
    ? { x: elbowHint.x - start.x, y: elbowHint.y - start.y, z: elbowHint.z - start.z }
    : { x: 0, y: 0, z: 1 }
  const solved = solveTwoBone(start, target, upperLength, lowerLength, pole)
  if (!solved) return
  smoothGroupDirection(upper, solved.upperDirection, alpha)
  // lower 是 upper 的子节点。转换到 upper 的局部空间后再写入下段，不能把
  // worldAngle 直接当作 child Euler，否则父臂抬起时小臂会重复旋转。
  const upperInverse = upper.quaternion.clone().invert()
  const lowerDirection = vectorToObject(solved.lowerDirection).applyQuaternion(upperInverse)
  smoothGroupDirection(lower, lowerDirection, alpha)
}

function applyRealArm(side, pose, center, sharedTarget, alpha) {
  const isLeft = side === 'left'
  const shoulderIndex = isLeft ? 11 : 12
  const elbowIndex = isLeft ? 13 : 14
  const wristIndex = isLeft ? 15 : 16
  const shoulder = realSourcePoint(pose, shoulderIndex)
  const elbow = realSourcePoint(pose, elbowIndex, .22)
  if (!shoulder || !elbow) return
  const wrist = realSourcePoint(pose, wristIndex, .18)
  const targetSource = sharedTarget?.point || wrist || {
    x: elbow.x + (elbow.x - shoulder.x) * .92,
    y: elbow.y + (elbow.y - shoulder.y) * .92,
    z: elbow.z + (elbow.z - shoulder.z) * .92
  }
  const modelShoulder = { x: isLeft ? -.68 : .68, y: REAL_SHOULDER_Y, z: 0 }
  const modelElbow = mapFromAnchor(elbow, shoulder, modelShoulder, center.width)
  const modelTarget = mapFromAnchor(targetSource, shoulder, modelShoulder, center.width)
  const upper = isLeft ? leftUpperArm : rightUpperArm
  const lower = isLeft ? leftLowerArm : rightLowerArm
  setRealTwoBone(upper, lower, modelShoulder, modelTarget, modelElbow, REAL_UPPER_ARM, REAL_LOWER_ARM, alpha)
}

function applyRealLeg(side, pose, center, alpha) {
  const isLeft = side === 'left'
  const hipIndex = isLeft ? 23 : 24
  const kneeIndex = isLeft ? 25 : 26
  const ankleIndex = isLeft ? 27 : 28
  const toeIndex = isLeft ? 31 : 32
  const hip = realSourcePoint(pose, hipIndex, .28)
  const knee = realSourcePoint(pose, kneeIndex, .24)
  if (!hip || !knee) return
  const ankle = realSourcePoint(pose, ankleIndex, .18)
  const toe = realSourcePoint(pose, toeIndex, .16)
  const modelHip = { x: isLeft ? -.29 : .29, y: REAL_HIP_Y, z: 0 }
  const modelKnee = mapFromAnchor(knee, hip, modelHip, center.width)
  const modelAnkle = mapFromAnchor(ankle || {
    x: knee.x + (knee.x - hip.x) * .75,
    y: knee.y + (knee.y - hip.y) * .75,
    z: knee.z + (knee.z - hip.z) * .25
  }, hip, modelHip, center.width)
  const upper = isLeft ? leftLeg : rightLeg
  const lower = isLeft ? leftLowerLeg : rightLowerLeg
  const foot = isLeft ? leftFoot : rightFoot
  setRealTwoBone(upper, lower, modelHip, modelAnkle, modelKnee, REAL_UPPER_LEG, REAL_LOWER_LEG, alpha)
  if (toe) {
    const modelToe = mapFromAnchor(toe, hip, modelHip, center.width)
    const upperInverse = upper.quaternion.clone().invert()
    const lowerInverse = lower.quaternion.clone().invert()
    // modelToe/modelAnkle 在 human 局部空间，脚掌是 lower 的子节点，
    // 因此要按父链逆序转换到 foot 的父节点空间。
    const footDirection = vectorToObject({ x: modelToe.x - modelAnkle.x, y: modelToe.y - modelAnkle.y, z: modelToe.z - modelAnkle.z })
      .applyQuaternion(upperInverse).applyQuaternion(lowerInverse)
    smoothGroupDirection(foot, footDirection, alpha)
  }
}

function applyRealRetarget(pose, delta = 1 / 60) {
  const center = realCenter(pose)
  if (!center) return false
  const alpha = 1 - Math.exp(-15 * Math.max(delta, .001))
  const leftWrist = realSourcePoint(pose, 15, .18)
  const rightWrist = realSourcePoint(pose, 16, .18)
  const shared = claspTarget(leftWrist, rightWrist, center.shoulder, center.width)
  applyRealArm('left', pose, center, shared, alpha)
  applyRealArm('right', pose, center, shared, alpha)
  applyRealLeg('left', pose, center, alpha)
  applyRealLeg('right', pose, center, alpha)

  const nose = realSourcePoint(pose, 0, .25)
  const faceBase = baseRotation('face')
  const humanBase = baseRotation('human')
  const yaw = nose ? clamp((nose.x - center.shoulder.x) / center.width * .52, -.55, .55) : 0
  const pitch = nose ? clamp((nose.y - center.shoulder.y) / center.width * .34, -.38, .38) : 0
  const tilt = clamp(Math.atan2(center.rightShoulder.y - center.leftShoulder.y, center.rightShoulder.x - center.leftShoulder.x), -.55, .55)
  const lean = clamp((center.shoulder.x - center.hip.x) / center.width * -.22, -.42, .42)
  dampRotation(faceGroup, { x: faceBase.x + pitch, y: faceBase.y + yaw, z: faceBase.z - tilt * .35 }, alpha)
  dampRotation(human, { x: humanBase.x, y: humanBase.y, z: humanBase.z + lean }, alpha)
  return true
}

/**
 * Return a smooth pulse inside a normalized animation interval.  AI mode uses
 * a short gesture vocabulary instead of mirroring both arms every frame: the
 * hands open, one hand explains, and the other hand gives a small welcome
 * cue.  Each cue eases in and out so a mode switch never leaves a hard pose.
 */
function intervalPulse(progress, start, end) {
  if (progress < start || progress > end) return 0
  const local = (progress - start) / Math.max(end - start, .001)
  return Math.sin(local * Math.PI) ** 2
}

function applyBaseAiPose(elapsed, alpha) {
  const leftUpperBase = baseRotation('leftUpperArm')
  const leftLowerBase = baseRotation('leftLowerArm')
  const rightUpperBase = baseRotation('rightUpperArm')
  const rightLowerBase = baseRotation('rightLowerArm')
  const leftLegBase = baseRotation('leftLeg')
  const rightLegBase = baseRotation('rightLeg')
  const faceBase = baseRotation('face')
  const humanBase = baseRotation('human')

  // Weight shifts and breathing are deliberately slow and out of phase.  It
  // gives the generated character a resting balance instead of a mechanical
  // left/right pendulum.
  const breath = Math.sin(elapsed * .82 + .35)
  const weight = Math.sin(elapsed * .43 - .7)
  const sway = Math.sin(elapsed * .27 + 1.15)
  const phase = props.speaking || props.status === 'speaking' ? 'speaking' : props.status
  const listening = phase === 'listening'
  const thinking = phase === 'thinking' || phase === 'preparing' || phase === 'responding'
  const waitingPlay = phase === 'waitingPlay'
  const error = phase === 'error'
  const speakingLevel = phase === 'speaking' ? 1 : thinking ? .68 : listening ? .35 : .26
  const cycle = (elapsed * (phase === 'speaking' ? .38 : .16)) % 1
  const open = intervalPulse(cycle, .06, .23)
  const explain = intervalPulse(cycle, .31, .49)
  const welcome = intervalPulse(cycle, .58, .76)
  const emphasis = Math.sin(elapsed * 1.8 + .9) * .025 * speakingLevel

  // The neutral silhouette is relaxed: elbows stay slightly bent and the
  // shoulders are not locked to the same angle.  Speaking adds three small,
  // asymmetric gestures with a long return to neutral.
  const thinkingPulse = thinking ? Math.max(0, Math.sin(elapsed * 1.32 + .8)) ** 2 : 0
  const leftShoulder = -.035 + breath * .018 + open * -.18 + welcome * .13 + thinkingPulse * .08 + (listening ? .05 : 0)
  const rightShoulder = .028 - breath * .012 + open * .11 + explain * -.23 - thinkingPulse * .05 + (listening ? -.04 : 0)
  const leftElbow = .028 + weight * .018 + open * .12 + welcome * -.18 + thinkingPulse * .1
  const rightElbow = -.018 - weight * .014 + open * -.08 + explain * .19 + thinkingPulse * .06
  dampRotation(leftUpperArm, { x: leftUpperBase.x, y: leftUpperBase.y, z: leftUpperBase.z + leftShoulder }, alpha)
  dampRotation(leftLowerArm, { x: leftLowerBase.x + welcome * .05, y: leftLowerBase.y, z: leftLowerBase.z + leftElbow }, alpha)
  dampRotation(rightUpperArm, { x: rightUpperBase.x, y: rightUpperBase.y, z: rightUpperBase.z + rightShoulder }, alpha)
  dampRotation(rightLowerArm, { x: rightLowerBase.x + explain * -.05, y: rightLowerBase.y, z: rightLowerBase.z + rightElbow }, alpha)

  // Legs absorb the weight transfer instead of swinging in lockstep.  The
  // tiny opposite offsets make the whole body feel alive at rest without
  // suggesting that the character is walking in place.
  dampRotation(leftLeg, { x: leftLegBase.x + weight * .012, y: leftLegBase.y, z: leftLegBase.z + weight * .026 }, alpha)
  dampRotation(rightLeg, { x: rightLegBase.x - weight * .008, y: rightLegBase.y, z: rightLegBase.z - weight * .018 }, alpha)
  dampRotation(faceGroup, {
    x: faceBase.x + breath * .012 + (props.speaking ? Math.sin(elapsed * 1.05) * .018 : 0),
    y: faceBase.y + sway * .045 + explain * .04 + (listening ? .045 : 0),
    z: faceBase.z - weight * .022
  }, alpha)
  dampRotation(human, {
    x: humanBase.x + breath * .008,
    y: humanBase.y + sway * .025,
    z: humanBase.z + weight * .035
  }, alpha)
  human.position.x = THREE.MathUtils.lerp(human.position.x, baseHumanX + sway * .018, alpha)
  human.position.z = THREE.MathUtils.lerp(human.position.z, baseHumanZ + emphasis, alpha)

  // 等待播放/错误时保留安静的可读姿态，不继续执行播报手势。
  if (waitingPlay || error) {
    dampRotation(faceGroup, { x: faceBase.x + (error ? -.03 : .01), y: faceBase.y + (error ? -.05 : 0), z: faceBase.z }, alpha)
    dampRotation(leftUpperArm, { x: leftUpperBase.x, y: leftUpperBase.y, z: leftUpperBase.z + .02 }, alpha)
    dampRotation(rightUpperArm, { x: rightUpperBase.x, y: rightUpperBase.y, z: rightUpperBase.z - .02 }, alpha)
  }
}

function applyMotion(elapsed, delta = 1 / 60) {
  const talking = props.speaking
  const alpha = 1 - Math.exp(-14 * Math.max(delta, 0.001))
  const pose = smoothTeacherPose()
  // 老师介入时直接走统一的目标关节 IK。旧的“先恢复 Euler 再叠加角度”
  // 会把父子链的弯曲抵消，保留为兼容回退但不再参与正常跟踪。
  if (props.motionActive && pose.length >= 29 && applyRealRetarget(pose, delta)) {
    const blink = Math.sin(elapsed * .62) > .996 || Math.sin(elapsed * .62 + 1.7) > .999
    eyeLeft.scale.y = blink ? .08 : 1
    eyeRight.scale.y = blink ? .08 : 1
    const mouthOpen = talking ? .28 + (props.mouthLevel > .02 ? props.mouthLevel * .72 : Math.abs(Math.sin(elapsed * 13)) * .42) : .08
    mouth.scale.y = mouthOpen
    if (leftSclera && rightSclera) {
      leftSclera.scale.y = blink ? .1 : .72
      rightSclera.scale.y = blink ? .1 : .72
    }
    human.position.y = .06 + Math.sin(elapsed * 1.35) * .025
    return
  }
  // 每帧先回归基准，再叠加当前目标；所有角度均使用同一阻尼系数，
  // 不再把 20FPS 姿态采样直接写成 60FPS 的骨骼跳变。
  restoreBasePose(alpha)
  if (props.motionActive && pose.length >= 29) {
    const center = poseCenter(pose)
    const nose = posePoint(0, pose)
    // 鼻尖仅用于头部朝向，面部短时被遮挡时仍继续映射躯干和四肢，
    // 避免整个人体动作因为一个头部关键点丢失而停住。
    if (center) {
      const leftUpperAngle = getPoseAngle(11, 13, -Math.PI / 2, pose)
      const rightUpperAngle = getPoseAngle(12, 14, -Math.PI / 2, pose)
      const leftLowerAngle = getRelativeLimbRotation(13, 15, 11, 13, 0, pose)
      const rightLowerAngle = getRelativeLimbRotation(14, 16, 12, 14, 0, pose)
      const leftChest = chestGestureFor('left', center, pose)
      const rightChest = chestGestureFor('right', center, pose)
      const claspTarget = resolveClaspTarget(leftChest, rightChest, center)
      const leftChestTargeted = gestureToTarget(leftChest, claspTarget)
      const rightChestTargeted = gestureToTarget(rightChest, claspTarget)
      const leftLegChain = legChain('left', pose)
      const rightLegChain = legChain('right', pose)

      // 圆柱肢体默认沿局部 -Y 方向，worldAngle + PI/2 将 MediaPipe
      // 的骨段方向转换为 Three.js 的局部 Z 旋转；前臂使用相对父骨段角度。
      applyPoseLimb(leftUpperArm, leftUpperAngle, alpha)
      applyPoseLimb(rightUpperArm, rightUpperAngle, alpha)
      // 普通抬臂仍使用腕肘的屏幕平面角度；胸前状态会把前臂目标
      // 平滑地拉向胸口，并通过 X/Y 轴补偿 MediaPipe 的前后深度。
      const leftChestAngle = THREE.MathUtils.lerp(leftLowerAngle, leftChestTargeted.relative, leftChestTargeted.blend)
      const rightChestAngle = THREE.MathUtils.lerp(rightLowerAngle, rightChestTargeted.relative, rightChestTargeted.blend)
      if (leftChestTargeted.blend > .02) applyChestPoseLimb(leftLowerArm, THREE.MathUtils.clamp(leftChestAngle, -1.7, 1.7), leftChestTargeted, alpha)
      else applyRelativePoseLimb(leftLowerArm, THREE.MathUtils.clamp(leftLowerAngle, -1.7, 1.7), alpha)
      if (rightChestTargeted.blend > .02) applyChestPoseLimb(rightLowerArm, THREE.MathUtils.clamp(rightChestAngle, -1.7, 1.7), rightChestTargeted, alpha)
      else applyRelativePoseLimb(rightLowerArm, THREE.MathUtils.clamp(rightLowerAngle, -1.7, 1.7), alpha)
      // 腿脚按髋-膝-踝-脚尖链路分段求解：大腿负责抬腿，小腿负责屈膝，
      // 脚掌负责脚尖方向，并把相邻关节的 z 差映射为前后倾斜。
      applyLegChain('left', leftLegChain, alpha)
      applyLegChain('right', rightLegChain, alpha)

      const yaw = nose
        ? THREE.MathUtils.clamp((nose.x - center.shoulder.x) / center.shoulderWidth * .52, -.55, .55)
        : 0
      const pitch = nose
        ? THREE.MathUtils.clamp((nose.y - center.shoulder.y) / center.shoulderWidth * .34, -.38, .38)
        : 0
      const shoulderTilt = THREE.MathUtils.clamp(
        Math.atan2(center.shoulderRight.y - center.shoulderLeft.y, center.shoulderRight.x - center.shoulderLeft.x),
        -.55,
        .55
      )
      const lean = THREE.MathUtils.clamp((center.shoulder.x - center.hip.x) / center.shoulderWidth * -.22, -.42, .42)
      const faceBase = baseRotation('face')
      const humanBase = baseRotation('human')
      dampRotation(faceGroup, { x: faceBase.x + pitch, y: faceBase.y + yaw, z: faceBase.z - shoulderTilt * .35 }, alpha)
      dampRotation(human, { x: humanBase.x, y: humanBase.y, z: humanBase.z + lean }, alpha)

      // 用髋部中心提供轻微横向反馈，限幅保证数字人始终留在卡片内。
      const targetX = baseHumanX + THREE.MathUtils.clamp((center.hip.x - .5) * .34, -.16, .16)
      // 只使用肩髋相对深度做极小的纵深反馈，避免 MediaPipe 的绝对 z
      // 偏移让站立中的数字人整体漂移；腿段自身仍会保留前后动作。
      const targetZ = baseHumanZ + THREE.MathUtils.clamp((center.shoulder.z - center.hip.z) * .08, -.035, .035)
      human.position.x = THREE.MathUtils.lerp(human.position.x, targetX, alpha)
      human.position.z = THREE.MathUtils.lerp(human.position.z, targetZ, alpha)
    }
  } else {
    applyBaseAiPose(elapsed, alpha)
  }
  const blink = Math.sin(elapsed * .62) > .996 || Math.sin(elapsed * .62 + 1.7) > .999
  eyeLeft.scale.y = blink ? .08 : 1
  eyeRight.scale.y = blink ? .08 : 1
  const mouthOpen = talking ? .28 + (props.mouthLevel > .02 ? props.mouthLevel * .72 : Math.abs(Math.sin(elapsed * 13)) * .42) : .08
  mouth.scale.y = mouthOpen
  if (leftSclera && rightSclera) {
    leftSclera.scale.y = blink ? .1 : .72
    rightSclera.scale.y = blink ? .1 : .72
  }
  human.position.y = .06 + Math.sin(elapsed * 1.35) * .025
}

function resize() {
  if (!renderer || !canvasRef.value) return
  const width = canvasRef.value.clientWidth || 232
  const height = canvasRef.value.clientHeight || 250
  renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 2))
  renderer.setSize(width, height, false)
  camera.aspect = width / Math.max(height, 1)
  camera.updateProjectionMatrix()
}

function animate() {
  animationFrame = window.requestAnimationFrame(animate)
  const delta = clock.getDelta()
  const elapsed = clock.elapsedTime
  applyMotion(elapsed, delta)
  renderer.render(scene, camera)
}

onMounted(() => {
  const canvas = canvasRef.value
  renderer = new THREE.WebGLRenderer({ canvas, alpha: true, antialias: true })
  renderer.outputColorSpace = THREE.SRGBColorSpace
  renderer.toneMapping = THREE.ACESFilmicToneMapping
  renderer.toneMappingExposure = 1.15
  scene = new THREE.Scene()
  scene.add(new THREE.HemisphereLight(0xf9d8c9, 0x071426, 1.65))
  const key = new THREE.DirectionalLight(0xffe5d0, 2.2)
  key.position.set(1.7, 3, 3.4)
  scene.add(key)
  const rim = new THREE.DirectionalLight(0x76e9e4, 1.8)
  rim.position.set(-2.4, 1.4, -2)
  scene.add(rim)
  // 35° vertical视场让头顶到鞋面都落在小尺寸路演卡片内；过窄会把
  // 程序化真人的腿脚裁掉，进而削弱姿态映射的可见反馈。
  camera = new THREE.PerspectiveCamera(35, 1, .1, 20)
  camera.position.set(0, 1.2, 5.6)
  camera.lookAt(0, 1.02, 0)
  human = new THREE.Group()
  // 采用全身取景，让真人模式的双腿也能在小尺寸演示卡片里完整露出。
  human.position.y = .06
  human.scale.setScalar(.76)
  addBody()
  addFace()
  captureBaseJointRotations()
  baseHumanX = human.position.x
  baseHumanZ = human.position.z
  scene.add(human)
  clock = new THREE.Clock()
  resizeObserver = new ResizeObserver(resize)
  resizeObserver.observe(canvas)
  resize()
  animate()
})

onBeforeUnmount(() => {
  if (animationFrame) window.cancelAnimationFrame(animationFrame)
  resizeObserver?.disconnect()
  human?.traverse(object => {
    object.geometry?.dispose?.()
    if (Array.isArray(object.material)) object.material.forEach(item => item.dispose())
    else object.material?.dispose?.()
  })
  renderer?.dispose()
})
</script>

<template>
  <div class="real-digital-human" :class="{ 'is-speaking': speaking, 'motion-active': motionActive }">
    <canvas ref="canvasRef" class="real-digital-human-canvas" aria-label="真人风格数字人"></canvas>
    <span class="real-digital-human-label">{{ motionActive ? '老师动作同步' : 'AI 手势' }}</span>
  </div>
</template>
