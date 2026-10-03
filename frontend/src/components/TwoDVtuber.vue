<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { claspTarget, getPosePoint, mapRelative, midpoint3, solveTwoBone } from '../motion/poseRetargeting.js'

const props = defineProps({
  speaking: { type: Boolean, default: false },
  pose: { type: Array, default: () => [] },
  motionActive: { type: Boolean, default: false },
  mouthLevel: { type: Number, default: 0 }
})

const canvasRef = ref(null)
let context
let animationFrame
let startedAt = 0
const smoothedAngles = new Map()

function point(index, width, height, minVisibility = .38) {
  const item = props.pose?.[index]
  if (!item || (item.visibility ?? 1) < minVisibility) return null
  const normalized = getPosePoint(props.pose, index, minVisibility)
  if (!normalized) return null
  return { x: (.5 + normalized.x) * width, y: (.5 - normalized.y * (Number(item.aspect) || 16 / 9)) * height, z: normalized.z }
}

function limbAngle(start, end, width, height, fallback) {
  const from = point(start, width, height)
  const to = point(end, width, height)
  if (!from || !to) return fallback
  return Math.atan2(to.y - from.y, to.x - from.x)
}

function angleDelta(current, previous) {
  let delta = current - previous
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

function smoothAngle(key, target, alpha = .22) {
  const previous = smoothedAngles.get(key)
  if (!Number.isFinite(target)) return previous ?? 0
  if (!Number.isFinite(previous)) {
    smoothedAngles.set(key, target)
    return target
  }
  const next = previous + angleDelta(target, previous) * alpha
  smoothedAngles.set(key, next)
  return next
}

function smoothScalar(key, target, alpha = .22) {
  const previous = smoothedAngles.get(key)
  if (!Number.isFinite(target)) return previous ?? 0
  const next = Number.isFinite(previous) ? previous + (target - previous) * alpha : target
  smoothedAngles.set(key, next)
  return next
}

/**
 * 2D 模式也沿用胸前手势判定：腕部靠近肩髋之间的胸口锚点时，
 * 前臂改为指向胸口，避免仅按屏幕角度把双手画成向外伸直。
 */
function chestGesture(side, width, height) {
  const isLeft = side === 'left'
  const shoulder = point(isLeft ? 11 : 12, width, height)
  const elbow = point(isLeft ? 13 : 14, width, height, .28)
  const wrist = point(isLeft ? 15 : 16, width, height, .16)
  const leftShoulder = point(11, width, height)
  const rightShoulder = point(12, width, height)
  const leftHip = point(23, width, height)
  const rightHip = point(24, width, height)
  if (!shoulder || !elbow || !leftShoulder || !rightShoulder || !leftHip || !rightHip) return { blend: 0 }
  const shoulderWidth = Math.max(Math.hypot(rightShoulder.x - leftShoulder.x, rightShoulder.y - leftShoulder.y), 10)
  const shoulderMid = { x: (leftShoulder.x + rightShoulder.x) / 2, y: (leftShoulder.y + rightShoulder.y) / 2 }
  const hipMid = { x: (leftHip.x + rightHip.x) / 2, y: (leftHip.y + rightHip.y) / 2 }
  const chest = { x: shoulderMid.x, y: shoulderMid.y + (hipMid.y - shoulderMid.y) * .42, z: (leftShoulder.z + rightShoulder.z) / 2 }
  const target = wrist || {
    x: elbow.x + (chest.x - elbow.x) * .62,
    y: elbow.y + (chest.y - elbow.y) * .62,
    z: elbow.z + (chest.z - elbow.z) * .62 - .018
  }
  const radial = Math.hypot((target.x - chest.x) / shoulderWidth, (target.y - chest.y) / shoulderWidth)
  const proximity = Math.max(0, Math.min(1, 1 - (radial - .2) / .86))
  const vertical = Math.max(0, Math.min(1, 1 - Math.abs(target.y - chest.y) / Math.max(shoulderWidth * .62, 12)))
  const elbowDistance = Math.hypot((elbow.x - chest.x) / shoulderWidth, (elbow.y - chest.y) / shoulderWidth)
  const elbowProximity = Math.max(0, Math.min(1, 1 - elbowDistance / 1.08))
  const depthForward = Math.max(0, Math.min(1, (chest.z - target.z - .012) / .16))
  const targetBlend = Math.max(0, Math.min(1, proximity * (.45 + vertical * .3 + elbowProximity * .2) + depthForward * .08))
  const blend = smoothScalar(`chest-${side}`, targetBlend, targetBlend > (smoothedAngles.get(`chest-${side}`) ?? 0) ? .25 : .14)
  const upperAngle = Math.atan2(elbow.y - shoulder.y, elbow.x - shoulder.x)
  const handAngle = Math.atan2(target.y - elbow.y, target.x - elbow.x)
  return { blend: Math.max(0, Math.min(1, blend)), upperAngle, lowerAngle: handAngle }
}

function roundRect(ctx, x, y, width, height, radius) {
  const r = Math.min(radius, width / 2, height / 2)
  ctx.beginPath()
  ctx.roundRect(x, y, width, height, r)
}

function drawLimb(ctx, start, length, angle, width, color, highlight) {
  ctx.save()
  ctx.translate(start.x, start.y)
  ctx.rotate(angle)
  const gradient = ctx.createLinearGradient(0, -width / 2, 0, width / 2)
  gradient.addColorStop(0, highlight)
  gradient.addColorStop(1, color)
  ctx.fillStyle = gradient
  roundRect(ctx, 0, -width / 2, length, width, width / 2)
  ctx.fill()
  ctx.restore()
}

function mapTeacherTarget(sourcePoint, sourceAnchor, modelAnchor, sourceWidth, modelWidth, width, height) {
  if (!sourcePoint || !sourceAnchor) return null
  const relative = mapRelative(sourcePoint, sourceAnchor, sourceWidth, modelWidth)
  if (!relative) return null
  return { x: modelAnchor.x + relative.x, y: modelAnchor.y - relative.y, z: relative.z }
}

function teacherArmChain(side, width, height, leftShoulder, rightShoulder, sharedTarget = null) {
  const isLeft = side === 'left'
  const shoulder = point(isLeft ? 11 : 12, width, height)
  const elbow = point(isLeft ? 13 : 14, width, height, .22)
  const wrist = point(isLeft ? 15 : 16, width, height, .18)
  const left = point(11, width, height)
  const right = point(12, width, height)
  if (!shoulder || !elbow || !left || !right) return null
  const center = midpoint3(left, right)
  const sourceWidth = Math.max(Math.hypot(right.x - left.x, right.y - left.y), 10)
  const modelShoulder = side === 'left' ? leftShoulder : rightShoulder
  const target = sharedTarget || wrist || {
    x: elbow.x + (elbow.x - shoulder.x) * .9,
    y: elbow.y + (elbow.y - shoulder.y) * .9,
    z: elbow.z + (elbow.z - shoulder.z) * .9
  }
  const mappedElbow = mapTeacherTarget(elbow, shoulder, modelShoulder, sourceWidth, 78, width, height)
  const mappedTarget = mapTeacherTarget(target, shoulder, modelShoulder, sourceWidth, 78, width, height)
  if (!mappedElbow || !mappedTarget) return null
  const solved = solveTwoBone(modelShoulder, mappedTarget, 49, 40, {
    x: mappedElbow.x - modelShoulder.x,
    y: mappedElbow.y - modelShoulder.y,
    z: mappedElbow.z - modelShoulder.z
  })
  return solved ? { start: modelShoulder, elbow: solved.elbow, wrist: solved.wrist } : null
}

function teacherLegChain(side, width, height, modelHip) {
  const isLeft = side === 'left'
  const hip = point(isLeft ? 23 : 24, width, height, .28)
  const knee = point(isLeft ? 25 : 26, width, height, .24)
  const ankle = point(isLeft ? 27 : 28, width, height, .18)
  if (!hip || !knee) return null
  const left = point(11, width, height)
  const right = point(12, width, height)
  if (!left || !right) return null
  const sourceWidth = Math.max(Math.hypot(right.x - left.x, right.y - left.y), 10)
  const mappedKnee = mapTeacherTarget(knee, hip, modelHip, sourceWidth, 50, width, height)
  const mappedAnkle = mapTeacherTarget(ankle || {
    x: knee.x + (knee.x - hip.x) * .75,
    y: knee.y + (knee.y - hip.y) * .75,
    z: knee.z
  }, hip, modelHip, sourceWidth, 50, width, height)
  if (!mappedKnee || !mappedAnkle) return null
  const solved = solveTwoBone(modelHip, mappedAnkle, 20, 20, {
    x: mappedKnee.x - modelHip.x,
    y: mappedKnee.y - modelHip.y,
    z: mappedKnee.z - modelHip.z
  })
  return solved ? { hip: modelHip, knee: solved.elbow, ankle: solved.wrist } : null
}

function drawFrame(timestamp) {
  animationFrame = window.requestAnimationFrame(drawFrame)
  if (!context || !canvasRef.value) return
  const elapsed = (timestamp - startedAt) / 1000
  const canvas = canvasRef.value
  const width = canvas.clientWidth || 232
  const height = canvas.clientHeight || 250
  const ratio = Math.min(window.devicePixelRatio || 1, 2)
  if (canvas.width !== Math.round(width * ratio) || canvas.height !== Math.round(height * ratio)) {
    canvas.width = Math.round(width * ratio)
    canvas.height = Math.round(height * ratio)
  }
  context.setTransform(ratio, 0, 0, ratio, 0, 0)
  context.clearRect(0, 0, width, height)

  const cx = width / 2
  const talking = props.speaking
  const breath = Math.sin(elapsed * 1.5) * 2.1
  const blink = Math.sin(elapsed * .62) > .995 || Math.sin(elapsed * .62 + 1.7) > .998
  const headY = 78 + breath
  const headRadius = Math.min(width * .27, 62)

  // 发光圆环和扫描线让平面 Vtuber 保持与其他模式一致的科技舞台语言。
  context.save()
  context.strokeStyle = 'rgba(102,239,230,.27)'
  context.lineWidth = 1
  context.setLineDash([3, 5])
  context.beginPath()
  context.arc(cx, 112, Math.min(width * .42, 96), 0, Math.PI * 2)
  context.stroke()
  context.restore()

  const shoulderY = 158 + breath
  const leftShoulder = { x: cx - 39, y: shoulderY }
  const rightShoulder = { x: cx + 39, y: shoulderY }
  const sourceLeftShoulder = getPosePoint(props.pose, 11, .3)
  const sourceRightShoulder = getPosePoint(props.pose, 12, .3)
  const sourceLeftWrist = getPosePoint(props.pose, 15, .18)
  const sourceRightWrist = getPosePoint(props.pose, 16, .18)
  const sourceShoulderMid = midpoint3(sourceLeftShoulder, sourceRightShoulder)
  const sourceWidth = sourceLeftShoulder && sourceRightShoulder
    ? Math.max(Math.hypot(sourceRightShoulder.x - sourceLeftShoulder.x, sourceRightShoulder.y - sourceLeftShoulder.y), .08)
    : 0
  const clasp = props.motionActive && sourceShoulderMid && sourceWidth
    ? claspTarget(sourceLeftWrist, sourceRightWrist, sourceShoulderMid, sourceWidth)
    : null
  const sharedTarget = clasp?.point
    ? { x: (.5 + clasp.point.x) * width, y: (.5 - clasp.point.y * (Number(props.pose?.[15]?.aspect) || 16 / 9)) * height, z: clasp.point.z }
    : null
  const leftArmChain = props.motionActive ? teacherArmChain('left', width, height, leftShoulder, rightShoulder, sharedTarget) : null
  const rightArmChain = props.motionActive ? teacherArmChain('right', width, height, leftShoulder, rightShoulder, sharedTarget) : null
  const teacherLeftUpper = limbAngle(11, 13, width, height, Math.PI * .65)
  const teacherLeftLower = limbAngle(13, 15, width, height, Math.PI * .45)
  const teacherRightUpper = limbAngle(12, 14, width, height, Math.PI * .35)
  const teacherRightLower = limbAngle(14, 16, width, height, Math.PI * .55)
  const leftChest = props.motionActive ? chestGesture('left', width, height) : { blend: 0 }
  const rightChest = props.motionActive ? chestGesture('right', width, height) : { blend: 0 }
  const leftChestUpper = leftChest.upperAngle ?? teacherLeftUpper
  const rightChestUpper = rightChest.upperAngle ?? teacherRightUpper
  const leftChestLower = leftChest.lowerAngle ?? teacherLeftLower
  const rightChestLower = rightChest.lowerAngle ?? teacherRightLower
  const teacherLeftUpperLeg = limbAngle(23, 25, width, height, Math.PI * .5)
  const teacherLeftLowerLeg = limbAngle(25, 27, width, height, Math.PI * .5)
  const teacherRightUpperLeg = limbAngle(24, 26, width, height, Math.PI * .5)
  const teacherRightLowerLeg = limbAngle(26, 28, width, height, Math.PI * .5)
  const teacherLeftFoot = limbAngle(27, 31, width, height, Math.PI * .18)
  const teacherRightFoot = limbAngle(28, 32, width, height, Math.PI * .82)
  const nose = point(0, width, height)
  const teacherShoulderLeft = point(11, width, height)
  const teacherShoulderRight = point(12, width, height)
  const teacherHeadTilt = props.motionActive && nose && teacherShoulderLeft && teacherShoulderRight
    ? Math.max(-.28, Math.min(.28, (teacherShoulderLeft.y - teacherShoulderRight.y) * .012))
    : Math.sin(elapsed * .8) * .018
  const aiWave = talking ? Math.sin(elapsed * 4.2) * .18 : Math.sin(elapsed * 1.1) * .06
  const leftUpperTarget = props.motionActive ? (leftChest.blend > .12 ? leftChestUpper : teacherLeftUpper) : Math.PI * .66 + aiWave
  const leftLowerTarget = props.motionActive ? (leftChest.blend > .12 ? leftChestLower : teacherLeftLower) : Math.PI * .52 - aiWave * 1.2
  const rightUpperTarget = props.motionActive ? (rightChest.blend > .12 ? rightChestUpper : teacherRightUpper) : Math.PI * .34 - aiWave
  const rightLowerTarget = props.motionActive ? (rightChest.blend > .12 ? rightChestLower : teacherRightLower) : Math.PI * .5 + aiWave * 1.2
  const leftUpper = smoothAngle('leftUpper', leftUpperTarget)
  const leftLower = smoothAngle('leftLower', leftLowerTarget)
  const rightUpper = smoothAngle('rightUpper', rightUpperTarget)
  const rightLower = smoothAngle('rightLower', rightLowerTarget)
  const gait = Math.sin(elapsed * (talking ? 3.8 : 1.5)) * (talking ? .16 : .07)
  const leftUpperLeg = smoothAngle('leftUpperLeg', props.motionActive ? teacherLeftUpperLeg : Math.PI * .5 + gait)
  const leftLowerLeg = smoothAngle('leftLowerLeg', props.motionActive ? teacherLeftLowerLeg : Math.PI * .5 - gait * 1.35)
  const rightUpperLeg = smoothAngle('rightUpperLeg', props.motionActive ? teacherRightUpperLeg : Math.PI * .5 - gait)
  const rightLowerLeg = smoothAngle('rightLowerLeg', props.motionActive ? teacherRightLowerLeg : Math.PI * .5 + gait * 1.35)
  const leftFoot = smoothAngle('leftFoot', props.motionActive ? teacherLeftFoot : Math.PI * .12)
  const rightFoot = smoothAngle('rightFoot', props.motionActive ? teacherRightFoot : Math.PI * .88)

  // 躯干和外套。
  context.save()
  context.translate(0, breath)
  const jacket = context.createLinearGradient(cx - 76, 174, cx + 76, 244)
  jacket.addColorStop(0, '#153b6d')
  jacket.addColorStop(.5, '#397aa6')
  jacket.addColorStop(1, '#152447')
  context.fillStyle = jacket
  roundRect(context, cx - 77, 164, 154, 91, 30)
  context.fill()
  context.strokeStyle = 'rgba(102,239,230,.65)'
  context.lineWidth = 1.5
  context.stroke()
  context.fillStyle = '#0b1a36'
  context.beginPath()
  context.moveTo(cx - 17, 164)
  context.lineTo(cx, 190)
  context.lineTo(cx + 17, 164)
  context.closePath()
  context.fill()
  context.restore()

  // 2D Vtuber 仍以半身构图为主，但在底部保留可见双腿；AI 播报时
  // 交替摆腿，老师介入时使用 MediaPipe 的髋-膝-踝角度覆盖默认步态。
  // 把双腿收进 250px 画布的可视区域，路演时能直接看到步态变化。
  const leftHip = { x: cx - 25, y: 202 }
  const rightHip = { x: cx + 25, y: 202 }
  const leftLegChain = props.motionActive ? teacherLegChain('left', width, height, leftHip) : null
  const rightLegChain = props.motionActive ? teacherLegChain('right', width, height, rightHip) : null
  if (leftLegChain) {
    drawLimb(context, leftLegChain.hip, 20, Math.atan2(leftLegChain.knee.y - leftLegChain.hip.y, leftLegChain.knee.x - leftLegChain.hip.x), 14, '#172f5b', '#5c83c7')
    drawLimb(context, leftLegChain.knee, 20, Math.atan2(leftLegChain.ankle.y - leftLegChain.knee.y, leftLegChain.ankle.x - leftLegChain.knee.x), 12, '#1a396b', '#7a9df0')
    drawLimb(context, leftLegChain.ankle, 12, leftFoot, 10, '#182d55', '#86b4ff')
  } else {
    drawLimb(context, leftHip, 20, leftUpperLeg, 14, '#172f5b', '#5c83c7')
    const leftKnee = { x: leftHip.x + Math.cos(leftUpperLeg) * 19, y: leftHip.y + Math.sin(leftUpperLeg) * 19 }
    const leftAnkle = { x: leftKnee.x + Math.cos(leftLowerLeg) * 19, y: leftKnee.y + Math.sin(leftLowerLeg) * 19 }
    drawLimb(context, leftKnee, 20, leftLowerLeg, 12, '#1a396b', '#7a9df0')
    drawLimb(context, leftAnkle, 12, leftFoot, 10, '#182d55', '#86b4ff')
  }
  if (rightLegChain) {
    drawLimb(context, rightLegChain.hip, 20, Math.atan2(rightLegChain.knee.y - rightLegChain.hip.y, rightLegChain.knee.x - rightLegChain.hip.x), 14, '#172f5b', '#5c83c7')
    drawLimb(context, rightLegChain.knee, 20, Math.atan2(rightLegChain.ankle.y - rightLegChain.knee.y, rightLegChain.ankle.x - rightLegChain.knee.x), 12, '#1a396b', '#7a9df0')
    drawLimb(context, rightLegChain.ankle, 12, rightFoot, 10, '#182d55', '#86b4ff')
  } else {
    drawLimb(context, rightHip, 20, rightUpperLeg, 14, '#172f5b', '#5c83c7')
    const rightKnee = { x: rightHip.x + Math.cos(rightUpperLeg) * 19, y: rightHip.y + Math.sin(rightUpperLeg) * 19 }
    const rightAnkle = { x: rightKnee.x + Math.cos(rightLowerLeg) * 19, y: rightKnee.y + Math.sin(rightLowerLeg) * 19 }
    drawLimb(context, rightKnee, 20, rightLowerLeg, 12, '#1a396b', '#7a9df0')
    drawLimb(context, rightAnkle, 12, rightFoot, 10, '#182d55', '#86b4ff')
  }

  if (leftArmChain) {
    drawLimb(context, leftArmChain.start, Math.hypot(leftArmChain.elbow.x - leftArmChain.start.x, leftArmChain.elbow.y - leftArmChain.start.y), Math.atan2(leftArmChain.elbow.y - leftArmChain.start.y, leftArmChain.elbow.x - leftArmChain.start.x), 20, '#1a4b7e', '#67dce0')
    drawLimb(context, leftArmChain.elbow, Math.hypot(leftArmChain.wrist.x - leftArmChain.elbow.x, leftArmChain.wrist.y - leftArmChain.elbow.y), Math.atan2(leftArmChain.wrist.y - leftArmChain.elbow.y, leftArmChain.wrist.x - leftArmChain.elbow.x), 17, '#234c8a', '#7f9bff')
  } else {
    drawLimb(context, leftShoulder, 49, leftUpper, 20, '#1a4b7e', '#67dce0')
    drawLimb(context, { x: leftShoulder.x + Math.cos(leftUpper) * 45, y: leftShoulder.y + Math.sin(leftUpper) * 45 }, 40, leftLower, 17, '#234c8a', '#7f9bff')
  }
  if (rightArmChain) {
    drawLimb(context, rightArmChain.start, Math.hypot(rightArmChain.elbow.x - rightArmChain.start.x, rightArmChain.elbow.y - rightArmChain.start.y), Math.atan2(rightArmChain.elbow.y - rightArmChain.start.y, rightArmChain.elbow.x - rightArmChain.start.x), 20, '#1a4b7e', '#67dce0')
    drawLimb(context, rightArmChain.elbow, Math.hypot(rightArmChain.wrist.x - rightArmChain.elbow.x, rightArmChain.wrist.y - rightArmChain.elbow.y), Math.atan2(rightArmChain.wrist.y - rightArmChain.elbow.y, rightArmChain.wrist.x - rightArmChain.elbow.x), 17, '#234c8a', '#7f9bff')
  } else {
    drawLimb(context, rightShoulder, 49, rightUpper, 20, '#1a4b7e', '#67dce0')
    drawLimb(context, { x: rightShoulder.x + Math.cos(rightUpper) * 45, y: rightShoulder.y + Math.sin(rightUpper) * 45 }, 40, rightLower, 17, '#234c8a', '#7f9bff')
  }

  // 脖子和脸。老师介入时，头部倾角也跟随关键点轻微变化。
  context.save()
  context.translate(cx, headY)
  context.rotate(teacherHeadTilt)
  context.translate(-cx, -headY)
  context.fillStyle = '#d99487'
  roundRect(context, cx - 17, headY + 42, 34, 38, 12)
  context.fill()
  const skin = context.createRadialGradient(cx - 20, headY - 22, 5, cx, headY, headRadius * 1.15)
  skin.addColorStop(0, '#ffe2cf')
  skin.addColorStop(.66, '#f3b7aa')
  skin.addColorStop(1, '#bd7080')
  context.fillStyle = skin
  context.beginPath()
  context.ellipse(cx, headY, headRadius, headRadius * 1.13, 0, 0, Math.PI * 2)
  context.fill()

  // 头发、耳机和科技高光。
  context.fillStyle = '#182b58'
  context.beginPath()
  context.ellipse(cx - 3, headY - headRadius * .63, headRadius * 1.04, headRadius * .52, -.12, Math.PI, Math.PI * 2)
  context.fill()
  context.fillStyle = '#263f78'
  context.beginPath()
  context.moveTo(cx - headRadius, headY - 4)
  context.quadraticCurveTo(cx - headRadius * .98, headY + 52, cx - headRadius * .7, headY + 56)
  context.lineTo(cx - headRadius * .52, headY + 18)
  context.closePath()
  context.fill()
  context.strokeStyle = '#66efe6'
  context.lineWidth = 2
  context.beginPath()
  context.arc(cx, headY, headRadius * 1.2, Math.PI * 1.12, Math.PI * 1.82)
  context.stroke()

  const eyeY = headY - 2
  const eyeScale = blink ? .08 : 1
  for (const eyeX of [cx - 23, cx + 23]) {
    context.save()
    context.translate(eyeX, eyeY)
    context.scale(1, eyeScale)
    context.fillStyle = '#fff7ef'
    context.beginPath()
    context.ellipse(0, 0, 14, 9, 0, 0, Math.PI * 2)
    context.fill()
    context.fillStyle = '#172e62'
    context.beginPath()
    context.arc(0, 1, 5, 0, Math.PI * 2)
    context.fill()
    context.fillStyle = '#66efe6'
    context.beginPath()
    context.arc(1, 0, 2.1, 0, Math.PI * 2)
    context.fill()
    context.restore()
  }
  context.strokeStyle = 'rgba(158,75,94,.7)'
  context.lineWidth = 2
  context.beginPath()
  context.moveTo(cx, headY + 2)
  context.lineTo(cx - 3, headY + 18)
  context.quadraticCurveTo(cx + 1, headY + 22, cx + 7, headY + 19)
  context.stroke()

  const mouth = talking ? 5 + (props.mouthLevel > .02 ? props.mouthLevel * 8 : Math.abs(Math.sin(elapsed * 13)) * 5) : 1.5
  context.fillStyle = '#8d4058'
  context.beginPath()
  context.ellipse(cx, headY + 31, 15, mouth, 0, 0, Math.PI * 2)
  context.fill()
  context.restore()

  context.fillStyle = '#66efe6'
  for (let index = 0; index < 4; index += 1) {
    const barHeight = 6 + Math.abs(Math.sin(elapsed * 5 + index)) * 12 * (talking ? 1 : .4)
    context.fillRect(width - 38 + index * 7, height - 36 - barHeight, 4, barHeight)
  }
}

onMounted(() => {
  context = canvasRef.value?.getContext('2d')
  startedAt = performance.now()
  animationFrame = window.requestAnimationFrame(drawFrame)
})

onBeforeUnmount(() => {
  if (animationFrame) window.cancelAnimationFrame(animationFrame)
})
</script>

<template>
  <div class="two-d-vtuber" :class="{ 'is-speaking': speaking, 'motion-active': motionActive }">
    <canvas ref="canvasRef" class="two-d-vtuber-canvas" aria-label="2D Vtuber 数字人"></canvas>
    <span class="two-d-vtuber-label">{{ motionActive ? '老师动作同步' : 'AI 动作' }}</span>
  </div>
</template>
