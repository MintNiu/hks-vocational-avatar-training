import * as THREE from 'three'

/**
 * MediaPipe 的 landmark 是相机坐标（x 向右、y 向下）。
 * 所有数字人先使用同一套“面对用户”的坐标，再由各自的骨架求解器
 * 转换到局部骨骼坐标，避免三个模式各自维护一套正负号。
 */
export function screenPoint(point, aspect = 16 / 9) {
  if (!point) return null
  const visibility = Number.isFinite(point.visibility) ? point.visibility : 1
  const x = .5 - Number(point.x)
  const y = (.5 - Number(point.y)) / Math.max(aspect, .1)
  const z = Number.isFinite(point.world?.z) ? -point.world.z : -(Number(point.z) || 0)
  if (![x, y, z].every(Number.isFinite)) return null
  return { x, y, z, visibility }
}

export function getPosePoint(pose, index, minVisibility = .35, aspect = 16 / 9) {
  const point = pose?.[index]
  if (!point || (point.visibility ?? 1) < minVisibility) return null
  return screenPoint(point, Number(point.aspect) || aspect)
}

export function distance3(a, b) {
  return a && b ? Math.hypot(b.x - a.x, b.y - a.y, b.z - a.z) : 0
}

export function midpoint3(a, b) {
  if (!a || !b) return null
  return { x: (a.x + b.x) / 2, y: (a.y + b.y) / 2, z: (a.z + b.z) / 2 }
}

export function clamp(value, min, max) {
  return Math.min(max, Math.max(min, value))
}

export function angleDelta(current, rest) {
  let delta = current - rest
  while (delta > Math.PI) delta -= Math.PI * 2
  while (delta < -Math.PI) delta += Math.PI * 2
  return delta
}

/**
 * 以肩宽作为统一量纲，把来源姿态转换为数字人局部空间。
 * x/y/z 都以肩部中心为原点，x 与 y 使用同一比例，保证抱拳的空间
 * 距离不会被视频的 16:9 比例拉扁。
 */
export function mapRelative(point, center, sourceWidth, targetWidth = 1) {
  if (!point || !center || !sourceWidth) return null
  const scale = targetWidth / Math.max(sourceWidth, .001)
  return {
    x: (point.x - center.x) * scale,
    y: (point.y - center.y) * scale,
    z: (point.z - center.z) * scale
  }
}

/**
 * 3D 两骨骼 IK。pole 来自真实的肘/膝方向，能保留“手在胸前”和
 * “膝盖向前”这类相同屏幕位置但不同深度的姿态。
 */
export function solveTwoBone(start, target, upperLength, lowerLength, pole = { x: 0, y: 0, z: 1 }) {
  if (!start || !target) return null
  const origin = new THREE.Vector3(start.x, start.y, start.z)
  const goal = new THREE.Vector3(target.x, target.y, target.z)
  const toGoal = goal.clone().sub(origin)
  const distance = clamp(toGoal.length(), Math.abs(upperLength - lowerLength) + .0001, upperLength + lowerLength - .0001)
  const direction = toGoal.normalize()
  const poleVector = new THREE.Vector3(pole.x || 0, pole.y || 0, pole.z || 0)
  // pole 与目标方向共线时，用稳定的屏幕前方向作为退化轴。
  poleVector.addScaledVector(direction, -poleVector.dot(direction))
  if (poleVector.lengthSq() < 1e-8) poleVector.set(0, 0, 1).addScaledVector(direction, -direction.z)
  poleVector.normalize()
  const along = clamp((upperLength ** 2 - lowerLength ** 2 + distance ** 2) / (2 * distance), 0, upperLength)
  const height = Math.sqrt(Math.max(0, upperLength ** 2 - along ** 2))
  const elbow = origin.clone().addScaledVector(direction, along).addScaledVector(poleVector, height)
  const wrist = origin.clone().addScaledVector(direction, distance)
  return {
    elbow: { x: elbow.x, y: elbow.y, z: elbow.z },
    wrist: { x: wrist.x, y: wrist.y, z: wrist.z },
    upperDirection: elbow.sub(origin).normalize(),
    lowerDirection: wrist.clone().sub(elbow).normalize()
  }
}

export function vectorToObject(vector) {
  return new THREE.Vector3(vector.x, vector.y, vector.z)
}

export function objectToPoint(vector) {
  return { x: vector.x, y: vector.y, z: vector.z }
}

/** 33 点姿态中最有价值的胸前合拢信号。 */
export function claspTarget(leftWrist, rightWrist, center, width) {
  if (!leftWrist || !rightWrist || !center || !width) return null
  const midpoint = midpoint3(leftWrist, rightWrist)
  const gap = distance3(leftWrist, rightWrist) / width
  const chestY = center.y - width * .08
  const nearChest = clamp(1 - Math.hypot(midpoint.x - center.x, midpoint.y - chestY) / Math.max(width * .9, .001), 0, 1)
  const gather = clamp(1 - gap / .82, 0, 1)
  const blend = clamp(gather * (.7 + nearChest * .3), 0, 1)
  if (blend < .08) return null
  return {
    blend,
    point: {
      x: midpoint.x,
      y: midpoint.y,
      z: Math.min(leftWrist.z, rightWrist.z) - width * .06
    }
  }
}

